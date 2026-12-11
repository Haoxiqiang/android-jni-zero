package dev.chromium.jnizero.codegen;

import dev.chromium.jnizero.codegen.JniMethod.Kind;
import dev.chromium.jnizero.codegen.JniType.Pointer;
import java.util.ArrayList;
import java.util.ListIterator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class CppHeaderEmitter {
    private record CallbackPointer(String variable, Pointer kind) {}

    String emitShared(Binding binding) {
        return StrictTemplate.render(
                "cpp_shared_header.tpl",
                Map.of("guard", binding.guard("SHARED_JNI")));
    }

    String emit(Binding binding) {
        String callbacks = binding.callbacks().stream()
                .map(method -> emitCallback(binding, method))
                .collect(Collectors.joining("\n"));
        if (!callbacks.isEmpty()) callbacks += "\n";
        if (!callbacks.isEmpty() && !binding.namespace().isEmpty()) {
            callbacks = StrictTemplate.render(
                    "cpp_namespace.tpl",
                    Map.of("namespace", binding.namespace(), "body", callbacks)) + "\n";
        }
        String nativeMacro = binding.natives().isEmpty()
                ? "#define DEFINE_JNI_FOR_" + binding.name() + "()\n\n"
                : emitNativeMacro(binding);
        String extraIncludes = Stream.concat(binding.natives().stream(), binding.callbacks().stream())
                .flatMap(method -> Stream.concat(Stream.of(method.returnType()),
                        method.parameters().stream().map(JniParameter::type)))
                .anyMatch(JniType::isConverted)
                ? "#include \"third_party/jni_zero/default_conversions.h\"\n"
                : "";
        if (binding.natives().stream().anyMatch(method -> method.returnType().isPointer())
                || binding.callbacks().stream()
                        .anyMatch(method -> !method.checked() && method.returnType().isConverted())) {
            extraIncludes += "#include <type_traits>\n";
        }
        return StrictTemplate.render(
                "cpp_header.tpl",
                Map.of(
                        "guard", binding.guard("JNI"),
                        "classAccessor", binding.classAccessor(),
                        "javaClassPath", binding.qualifiedName(),
                        "className", binding.name(),
                        "conversionIncludes", extraIncludes,
                        "callbacks", callbacks,
                        "nativeMacro", nativeMacro));
    }

    private String emitCallback(Binding binding, JniMethod method) {
        boolean instance = method.kind() == Kind.INSTANCE;
        boolean constructor = method.kind() == Kind.CONSTRUCTOR;
        JniType resultType = method.returnType();
        String parameters = method.parameters().stream()
                .map(parameter -> ", " + parameter.type().cppParameter() + " " + parameter.cppName())
                .collect(Collectors.joining());
        if (instance) parameters = ", const ::jni_zero::JavaRef<jobject>& obj" + parameters;
        var arguments = new ArrayList<String>();
        arguments.add(instance ? "obj.obj()" : "clazz");
        arguments.add("call_context.method_id()");
        StringBuilder preparation = new StringBuilder();
        if (!method.checked() && resultType.isConverted()) {
            preparation.append("  static_assert(std::is_default_constructible_v<")
                    .append(resultType.cpp())
                    .append(">, \"An unchecked JNI conversion must provide a default exception result\");\n");
        }
        List<CallbackPointer> preparedPointers = new ArrayList<>();
        for (JniParameter parameter : method.parameters()) {
            arguments.add(callbackArgument(parameter, method, preparation, preparedPointers));
        }
        String call = constructor ? "NewObject"
                : "Call" + (instance ? "" : "Static") + resultType.jniCall() + "Method";
        StringBuilder body = new StringBuilder();
        for (JniParameter parameter : method.parameters()) {
            if (parameter.type().pointer() == Pointer.UNIQUE) {
                body.append("  (void)").append(parameter.cppName()).append(".release();\n");
            }
        }
        body.append("  ");
        if (!resultType.isVoid()) body.append("auto result = ");
        body.append("env->").append(call).append("(").append(String.join(", ", arguments)).append(");\n");
        releaseCallbackPointers(body, preparedPointers, "  ", false);
        if (!resultType.isVoid()) appendCallbackReturn(body, method);
        return StrictTemplate.render(
                "cpp_callback.tpl",
                Map.ofEntries(
                        Map.entry("returnType", resultType.cpp()),
                        Map.entry("className", binding.cppName()),
                        Map.entry("methodName", method.callbackName()),
                        Map.entry("javaMethodName", method.name()),
                        Map.entry("parameters", parameters),
                        Map.entry("classAccessor", binding.classAccessor()),
                        Map.entry("checked", Boolean.toString(method.checked())),
                        Map.entry("methodKind", instance || constructor ? "TYPE_INSTANCE" : "TYPE_STATIC"),
                        Map.entry("descriptor", method.descriptor()),
                        Map.entry("preparation", preparation.toString()),
                        Map.entry("callBody", body.toString())));
    }

    private String callbackArgument(JniParameter parameter, JniMethod method,
            StringBuilder preparation, List<CallbackPointer> preparedPointers) {
        JniType type = parameter.type();
        String name = parameter.cppName();
        String converted = name + "_converted";
        if (type.isPointer()) {
            String wrapper = type.pointer() == Pointer.UNIQUE
                    ? "::jni_zero::internal::CreateJavaJniUniquePtr(env, reinterpret_cast<jlong>("
                            + name + ".get()), " + name + ".deleter_address())"
                    : wrapPointer(type, name);
            preparation.append("  auto ").append(converted).append(" = ").append(wrapper).append(";\n");
            preparedPointers.add(new CallbackPointer(converted, type.pointer()));
            exitWithPendingException(preparation, method, preparedPointers);
            return converted + ".obj()";
        }
        if (!type.isConverted()) return type.jniArgument(name);
        preparation.append("  auto ").append(converted).append(" = ")
                .append(type.toJni(name)).append(";\n");
        exitWithPendingException(preparation, method, preparedPointers);
        return type.jniArgument(converted);
    }

    private static void exitWithPendingException(StringBuilder out, JniMethod method,
            List<CallbackPointer> preparedPointers) {
        out.append("  if (env->ExceptionCheck()) {\n");
        releaseCallbackPointers(out, preparedPointers, "    ", true);
        if (method.checked()) {
            out.append("    ::jni_zero::CheckException(env);\n")
                    .append("    JNI_ZERO_IMMEDIATE_CRASH();\n");
        } else if (method.returnType().isVoid()) {
            out.append("    return;\n");
        } else {
            out.append("    return {};\n");
        }
        out.append("  }\n");
    }

    private static void releaseCallbackPointers(StringBuilder out, List<CallbackPointer> pointers,
            String indent, boolean rollback) {
        ListIterator<CallbackPointer> pointer = pointers.listIterator(pointers.size());
        while (pointer.hasPrevious()) {
            CallbackPointer current = pointer.previous();
            String helper = switch (current.kind()) {
                case BORROWED -> "ReleaseJavaJniPtr";
                case RAW -> rollback ? "AbandonJavaJniRawPtr" : null;
                case UNIQUE -> rollback ? "AbandonJavaJniUniquePtr" : null;
                case NONE -> throw new IllegalArgumentException();
            };
            if (helper != null) {
                out.append(indent).append("::jni_zero::internal::").append(helper)
                        .append("(env, ").append(current.variable()).append(");\n");
            }
        }
    }

    private void appendCallbackReturn(StringBuilder body, JniMethod method) {
        JniType type = method.returnType();
        String resultRef = "::jni_zero::ScopedJavaLocalRef<" + type.jniType()
                + ">::Adopt(env, static_cast<" + type.jniType() + ">(result))";
        if (type.pointer() == Pointer.BORROWED) {
            body.append("  if (env->ExceptionCheck()) return nullptr;\n")
                    .append("  return reinterpret_cast<").append(type.cpp())
                    .append(">(::jni_zero::internal::GetJavaJniPtrRawValue(env, ")
                    .append(resultRef).append("));\n");
        } else if (type.isConverted()) {
            exitWithPendingException(body, method, List.of());
            body.append("  return ").append(type.fromJni(type.isReference() ? resultRef : "result"))
                    .append(";\n");
        } else {
            body.append("  ").append(type.callbackReturn()).append("\n");
        }
    }

    private String emitNativeMacro(Binding binding) {
        CppMacroWriter macro = new CppMacroWriter("#define DEFINE_JNI_FOR_" + binding.name() + "()");
        macro.line("namespace {");
        if (!binding.namespace().isEmpty()) {
            macro.line("using namespace " + binding.namespace() + ";");
        }
        for (JniMethod method : binding.natives()) {
            macro.block(emitNativeFunction(binding, method));
        }
        macro.line("}  // namespace");
        return macro.render();
    }

    private String emitNativeFunction(Binding binding, JniMethod method) {
        String parameters = method.parameters().stream()
                .map(parameter -> ", " + parameter.type().jniBoundary() + " " + parameter.cppName())
                .collect(Collectors.joining());
        var arguments = new ArrayList<String>();
        StringBuilder conversions = new StringBuilder();
        for (JniParameter parameter : method.parameters()) {
            String argument = nativeArgument(parameter, conversions, method.returnType());
            arguments.add(argument);
        }
        String implementation = "JNI_" + binding.cppName() + "_" + method.capitalizedName();
        if (method.hasNativeReceiver()) {
            implementation = arguments.remove(0) + "->" + method.capitalizedName();
            conversions.append("JNI_ZERO_CHECK(").append(method.parameters().get(0).cppName())
                    .append("_converted);\n");
        }
        String cppArguments = String.join(", ", arguments);
        String dependentContext = StrictTemplate.render(
                "cpp_dependent_context.tpl",
                Map.of(
                        "implementation", implementation,
                        "argumentsWithEnv", cppArguments.isEmpty() ? "env" : "env, " + cppArguments,
                        "arguments", cppArguments));
        return StrictTemplate.render(
                "cpp_native_function.tpl",
                Map.of(
                        "returnType", method.returnType().jniBoundary(),
                        "jniSymbol", "Java_" + JniNames.mangle(binding.qualifiedName()
                                + "Jni.native" + method.capitalizedName()),
                        "parameters", parameters,
                        "referenceConversions", conversions.toString(),
                        "dependentContext", dependentContext,
                        "returnStatement", nativeReturn(method, implementation)));
    }

    private String nativeArgument(JniParameter parameter, StringBuilder conversions, JniType resultType) {
        JniType type = parameter.type();
        String name = parameter.cppName();
        String value = name;
        if (type.pointer() == Pointer.BORROWED) {
            conversions.append("auto ").append(name).append("_converted = reinterpret_cast<")
                    .append(type.cpp()).append(">(").append(name).append(");\n");
            return name + "_converted";
        }
        if (type.isReference()) {
            conversions.append(StrictTemplate.render(
                    "cpp_reference_conversion.tpl",
                    Map.of("parameterName", name, "jniType", type.jniType())));
            value = name + "_ref";
        }
        if (type.isConverted()) {
            conversions.append("auto ").append(name).append("_converted = ")
                    .append(type.fromJni(value)).append(";\n")
                    .append(resultType.isVoid() ? "if (env->ExceptionCheck()) return;\n"
                            : "if (env->ExceptionCheck()) return {};\n");
            value = "std::move(" + name + "_converted)";
        }
        return value;
    }

    private String nativeReturn(JniMethod method, String implementation) {
        JniType type = method.returnType();
        if (type.isVoid()) return "dependent_context(0);\n";
        if (type.isPointer()) {
            return "static_assert(std::is_same_v<decltype(dependent_context(0)), " + type.cpp()
                    + ">, \"" + implementation + "() has incorrect safe pointer return type\");\n"
                    + type.cpp() + " return_value = dependent_context(0);\n"
                    + "if (env->ExceptionCheck()) return nullptr;\n"
                    + "return " + wrapPointer(type, "return_value") + ".ReleaseLocal();\n";
        }
        if (type.isConverted()) {
            String value = type.toJni("std::move(return_value)");
            return type.cpp() + " return_value = dependent_context(0);\n"
                    + "if (env->ExceptionCheck()) return {};\n"
                    + "return " + value + (type.isReference() ? ".ReleaseLocal()" : "") + ";\n";
        }
        if (type.isReference()) return "return dependent_context(0).ReleaseLocal();\n";
        return "return dependent_context(0);\n";
    }

    private static String wrapPointer(JniType type, String value) {
        String helper = "::jni_zero::internal::";
        return switch (type.pointer()) {
            case BORROWED -> helper + "CreateJavaJniPtr(env, reinterpret_cast<jlong>(" + value + "))";
            case RAW -> helper + "CreateJavaJniRawPtr(env, reinterpret_cast<jlong>(" + value + ".get()))";
            case UNIQUE -> helper + "TransferJavaJniUniquePtr(env, " + value + ")";
            case NONE -> throw new IllegalArgumentException();
        };
    }
}

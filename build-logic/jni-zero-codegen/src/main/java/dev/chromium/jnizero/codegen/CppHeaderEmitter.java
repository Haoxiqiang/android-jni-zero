package dev.chromium.jnizero.codegen;

import java.util.Map;
import java.util.stream.Collectors;

final class CppHeaderEmitter {
    String emitShared(Binding binding) {
        String guard = binding.guard("SHARED_JNI");
        return StrictTemplate.render(
                "cpp_shared_header.tpl",
                Map.of("guard", guard));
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
        return StrictTemplate.render(
                "cpp_header.tpl",
                Map.of(
                        "guard", binding.guard("JNI"),
                        "classAccessor", binding.classAccessor(),
                        "javaClassPath", binding.qualifiedName().replace('.', '/'),
                        "className", binding.name(),
                        "callbacks", callbacks,
                        "nativeMacro", nativeMacro));
    }

    private String emitCallback(Binding binding, JniMethod method) {
        String parameters = method.parameters().stream()
                .map(parameter -> ", " + parameter.type().cppParameter() + " " + parameter.name())
                .collect(Collectors.joining());
        String arguments = method.parameters().stream()
                .map(parameter -> parameter.type().jniArgument(parameter.name()))
                .collect(Collectors.joining(", "));
        String callBody;
        if (method.returnType().isVoid()) {
            callBody = StrictTemplate.render(
                    "cpp_callback_void_body.tpl",
                    Map.of("arguments", prefixedArguments(arguments)));
        } else {
            callBody = StrictTemplate.render(
                    "cpp_callback_return_body.tpl",
                    Map.of(
                            "jniCall", method.returnType().jniCall(),
                            "arguments", prefixedArguments(arguments),
                            "returnStatement", method.returnType().callbackReturn()));
        }
        return StrictTemplate.render(
                "cpp_callback.tpl",
                Map.of(
                        "returnType", method.returnType().cpp(),
                        "className", binding.name(),
                        "methodName", method.name(),
                        "parameters", parameters,
                        "classAccessor", binding.classAccessor(),
                        "descriptor", method.descriptor(),
                        "callBody", callBody));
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
                .map(parameter -> ", " + parameter.type().jniBoundary() + " " + parameter.name())
                .collect(Collectors.joining());
        String referenceConversions = method.parameters().stream()
                .filter(parameter -> parameter.type().isReference())
                .map(parameter -> StrictTemplate.render(
                        "cpp_reference_conversion.tpl",
                        Map.of(
                                "parameterName", parameter.name(),
                                "jniType", parameter.type().jniType())))
                .collect(Collectors.joining());
        String cppArguments = method.parameters().stream()
                .map(parameter -> parameter.type().isReference()
                        ? parameter.name() + "_ref"
                        : parameter.name())
                .collect(Collectors.joining(", "));
        String implementation = "JNI_" + binding.name() + "_" + method.capitalizedName();
        String dependentContext = StrictTemplate.render(
                "cpp_dependent_context.tpl",
                Map.of(
                        "implementation", implementation,
                        "argumentsWithEnv", cppArguments.isEmpty() ? "env" : "env, " + cppArguments,
                        "arguments", cppArguments));
        String returnStatement;
        if (method.returnType().isVoid()) {
            returnStatement = "dependent_context(0);\n";
        } else if (method.returnType().isReference()) {
            returnStatement = "return dependent_context(0).ReleaseLocal();\n";
        } else {
            returnStatement = "return dependent_context(0);\n";
        }
        return StrictTemplate.render(
                "cpp_native_function.tpl",
                Map.of(
                        "returnType", method.returnType().jniBoundary(),
                        "packageName", binding.pkg().replace('.', '_'),
                        "className", binding.name(),
                        "capitalizedMethodName", method.capitalizedName(),
                        "parameters", parameters,
                        "referenceConversions", referenceConversions,
                        "dependentContext", dependentContext,
                        "returnStatement", returnStatement));
    }

    private static String prefixedArguments(String arguments) {
        return arguments.isEmpty() ? "" : ", " + arguments;
    }
}

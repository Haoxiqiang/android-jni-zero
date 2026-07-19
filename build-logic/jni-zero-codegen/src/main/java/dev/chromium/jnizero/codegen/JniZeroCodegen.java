package dev.chromium.jnizero.codegen;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.lang.model.element.Modifier;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/** Small, deliberately bounded JVM implementation of the JNI Zero source generator. */
public final class JniZeroCodegen {
    private JniZeroCodegen() {}

    public record Request(List<Path> javaSources, Path javaOutput, Path headerOutput, Path report) {}

    public static void generate(Request request) throws IOException {
        List<Path> sources = request.javaSources().stream().sorted().toList();
        deleteTree(request.javaOutput());
        deleteTree(request.headerOutput());
        Files.createDirectories(request.javaOutput());
        Files.createDirectories(request.headerOutput());

        List<Binding> bindings = parse(sources);
        for (Binding binding : bindings) {
            emit(binding, request.javaOutput(), request.headerOutput());
        }
        Files.createDirectories(request.report().getParent());
        String entries = bindings.stream()
                .map(b -> "    {\"javaClass\": \"" + b.qualifiedName() + "\", \"header\": \""
                        + b.name() + "_jni.h\", \"nativeMethodCount\": " + b.natives().size()
                        + ", \"calledByNativeCount\": " + b.callbacks().size() + "}")
                .reduce((a, b) -> a + ",\n" + b).orElse("");
        Files.writeString(request.report(), "{\n  \"bindings\": [\n" + entries + "\n  ]\n}\n", StandardCharsets.UTF_8);
    }

    private static List<Binding> parse(List<Path> sources) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("JDK compiler is required for JNI Zero codegen");
        try (StandardJavaFileManager files = compiler.getStandardFileManager(null, Locale.ROOT, StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> units = files.getJavaFileObjectsFromPaths(sources);
            JavacTask task = (JavacTask) compiler.getTask(null, files, diagnostic -> {
                if (diagnostic.getKind() == javax.tools.Diagnostic.Kind.ERROR) {
                    throw new CodegenException(diagnostic.toString());
                }
            }, List.of("-proc:none"), null, units);
            Trees trees = Trees.instance(task);
            List<Binding> result = new ArrayList<>();
            for (CompilationUnitTree unit : task.parse()) {
                String pkg = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
                for (var declaration : unit.getTypeDecls()) {
                    if (!(declaration instanceof ClassTree clazz)) continue;
                    String namespace = annotationValue(clazz.getModifiers(), "JNINamespace");
                    List<Method> callbacks = methodsWithAnnotation(clazz, "CalledByNative", unit, trees);
                    List<Method> natives = new ArrayList<>();
                    int nativeInterfaceCount = 0;
                    for (var member : clazz.getMembers()) {
                        if (member instanceof ClassTree nested && hasAnnotation(nested.getModifiers(), "NativeMethods")) {
                            nativeInterfaceCount++;
                            if (nested.getKind() != Tree.Kind.INTERFACE) {
                                throw new CodegenException(location(unit, nested, trees)
                                        + ": @NativeMethods must annotate a nested interface");
                            }
                            for (var nestedMember : nested.getMembers()) {
                                if (nestedMember instanceof MethodTree method) {
                                    if (method.getBody() != null) {
                                        throw new CodegenException(location(unit, method, trees)
                                                + ": @NativeMethods declarations must not have a method body: "
                                                + method.getName());
                                    }
                                    natives.add(method(method, unit, trees));
                                }
                            }
                        }
                    }
                    if (nativeInterfaceCount > 1) {
                        throw new CodegenException(location(unit, clazz, trees)
                                + ": only one nested @NativeMethods interface is supported per class");
                    }
                    validateUniqueMethodNames(natives, "@NativeMethods", unit, clazz, trees);
                    validateUniqueMethodNames(callbacks, "@CalledByNative", unit, clazz, trees);
                    if (!callbacks.isEmpty() || !natives.isEmpty()) {
                        if (pkg.isEmpty() && !natives.isEmpty()) {
                            throw new CodegenException(location(unit, clazz, trees)
                                    + ": JNI classes that declare @NativeMethods must have a package");
                        }
                        if (namespace == null) namespace = "";
                        result.add(new Binding(pkg, clazz.getSimpleName().toString(), namespace, natives, callbacks));
                    }
                }
            }
            for (int i = 0; i < result.size(); i++) {
                for (int j = i + 1; j < result.size(); j++) {
                    if (result.get(i).name().equals(result.get(j).name())) {
                        throw new CodegenException("Duplicate JNI header basename " + result.get(i).name()
                                + " for " + result.get(i).qualifiedName() + " and " + result.get(j).qualifiedName());
                    }
                }
            }
            return result;
        }
    }

    private static List<Method> methodsWithAnnotation(ClassTree clazz, String annotation, CompilationUnitTree unit, Trees trees) {
        List<Method> result = new ArrayList<>();
        for (var member : clazz.getMembers()) {
            if (member instanceof MethodTree method && hasAnnotation(method.getModifiers(), annotation)) {
                if (!method.getModifiers().getFlags().contains(Modifier.STATIC)) {
                    throw new CodegenException(location(unit, method, trees) + ": only static @CalledByNative is supported: " + method.getName());
                }
                result.add(method(method, unit, trees));
            }
        }
        return result;
    }

    private static void validateUniqueMethodNames(
            List<Method> methods,
            String annotation,
            CompilationUnitTree unit,
            ClassTree clazz,
            Trees trees) {
        for (int i = 0; i < methods.size(); i++) {
            for (int j = i + 1; j < methods.size(); j++) {
                if (methods.get(i).name().equals(methods.get(j).name())) {
                    throw new CodegenException(location(unit, clazz, trees) + ": overloaded or duplicate "
                            + annotation + " method is not supported: " + methods.get(i).name());
                }
            }
        }
    }

    private static Method method(MethodTree tree, CompilationUnitTree unit, Trees trees) {
        if (tree.getReturnType() == null) throw new CodegenException(location(unit, tree, trees) + ": constructors are not JNI methods");
        try {
            List<Parameter> parameters = tree.getParameters().stream()
                    .map(p -> new Parameter(p.getName().toString(), Type.parse(p.getType().toString())))
                    .toList();
            return new Method(tree.getName().toString(), Type.parse(tree.getReturnType().toString()), parameters);
        } catch (CodegenException error) {
            throw new CodegenException(location(unit, tree, trees) + ": " + error.getMessage());
        }
    }

    private static String location(CompilationUnitTree unit, com.sun.source.tree.Tree tree, Trees trees) {
        long position = trees.getSourcePositions().getStartPosition(unit, tree);
        long line = position < 0 ? -1 : unit.getLineMap().getLineNumber(position);
        long column = position < 0 ? -1 : unit.getLineMap().getColumnNumber(position);
        return unit.getSourceFile().toUri().getPath() + ":" + line + ":" + column;
    }

    private static boolean hasAnnotation(ModifiersTree modifiers, String simpleName) {
        return modifiers.getAnnotations().stream().anyMatch(a -> annotationName(a).equals(simpleName));
    }

    private static String annotationValue(ModifiersTree modifiers, String simpleName) {
        for (AnnotationTree annotation : modifiers.getAnnotations()) {
            if (annotationName(annotation).equals(simpleName)) {
                if (annotation.getArguments().size() != 1) throw new CodegenException("@" + simpleName + " requires one value");
                String value = annotation.getArguments().get(0).toString();
                int equals = value.indexOf('=');
                if (equals >= 0) value = value.substring(equals + 1).trim();
                return value.replaceAll("^\"|\"$", "");
            }
        }
        return null;
    }

    private static String annotationName(AnnotationTree annotation) {
        String name = annotation.getAnnotationType().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(dot + 1);
    }

    private static void emit(Binding binding, Path javaOut, Path headerOut) throws IOException {
        if (!binding.natives().isEmpty()) emitJava(binding, javaOut);
        Path directory = binding.name().equals("JniInit")
                ? headerOut.resolve("third_party/jni_zero/generate_jni") : headerOut;
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(binding.name() + "_shared_jni.h"), sharedHeader(binding), StandardCharsets.UTF_8);
        Files.writeString(directory.resolve(binding.name() + "_jni.h"), header(binding), StandardCharsets.UTF_8);
    }

    private static void emitJava(Binding b, Path output) throws IOException {
        Path file = output.resolve(b.pkg().replace('.', '/')).resolve(b.name() + "Jni.java");
        Files.createDirectories(file.getParent());
        StringBuilder out = new StringBuilder("// Generated by dev.chromium.jnizero JVM codegen.\npackage ")
                .append(b.pkg()).append(";\n\nfinal class ").append(b.name()).append("Jni implements ")
                .append(b.name()).append(".Natives {\n  private static final ").append(b.name())
                .append("Jni INSTANCE = new ").append(b.name()).append("Jni();\n\n  static ")
                .append(b.name()).append(".Natives get() { return INSTANCE; }\n\n");
        for (Method m : b.natives()) {
            out.append("  private static native ").append(m.returnType().javaNative()).append(" native")
                    .append(capitalize(m.name())).append('(').append(javaParameters(m.parameters(), true)).append(");\n\n")
                    .append("  @Override\n  public ").append(m.returnType().java()).append(' ').append(m.name())
                    .append('(').append(javaParameters(m.parameters(), false)).append(") {\n    ");
            if (!m.returnType().isVoid()) out.append("return ").append(m.returnType().javaCast());
            out.append("native").append(capitalize(m.name())).append('(')
                    .append(m.parameters().stream().map(Parameter::name).reduce((a, c) -> a + ", " + c).orElse(""))
                    .append(");\n  }\n\n");
        }
        out.append("}\n");
        Files.writeString(file, out, StandardCharsets.UTF_8);
    }

    private static String javaParameters(List<Parameter> parameters, boolean nativeTypes) {
        return parameters.stream().map(p -> (nativeTypes ? p.type().javaNative() : p.type().java()) + " " + p.name())
                .reduce((a, b) -> a + ", " + b).orElse("");
    }

    private static String sharedHeader(Binding b) {
        String guard = guard(b, "SHARED_JNI");
        return "// Generated by dev.chromium.jnizero JVM codegen.\n#ifndef " + guard + "\n#define " + guard
                + "\n#include <jni.h>\n#include \"third_party/jni_zero/jni_zero_internal.h\"\n#endif  // " + guard + "\n";
    }

    private static String header(Binding b) {
        String guard = guard(b, "JNI");
        StringBuilder out = new StringBuilder("// Generated by dev.chromium.jnizero JVM codegen.\n#ifndef ")
                .append(guard).append("\n#define ").append(guard).append("\n\n#include <atomic>\n#include <utility>\n#include <jni.h>\n")
                .append("#include \"third_party/jni_zero/jni_zero_internal.h\"\n#include \"").append(b.name()).append("_shared_jni.h\"\n\n")
                .append("inline jclass ").append(classAccessor(b)).append("(JNIEnv* env) {\n  static std::atomic<jclass> cached_class;\n")
                .append("  return jni_zero::internal::LazyGetClass(env, \"").append(b.qualifiedName().replace('.', '/'))
                .append("\", &cached_class);\n}\n\n");
        if (!b.callbacks().isEmpty()) {
            openNamespace(out, b.namespace());
            for (Method callback : b.callbacks()) out.append(callback(b, callback));
            closeNamespace(out, b.namespace());
        }
        if (!b.natives().isEmpty()) out.append(nativeMacro(b));
        else out.append("#define DEFINE_JNI_FOR_").append(b.name()).append("()\n\n");
        out.append("#endif  // ").append(guard).append('\n');
        return out.toString();
    }

    private static String callback(Binding b, Method m) {
        StringBuilder out = new StringBuilder("static ").append(m.returnType().cpp()).append(" Java_")
                .append(b.name()).append('_').append(m.name()).append("(JNIEnv* env");
        for (Parameter p : m.parameters()) out.append(", ").append(p.type().cppParameter()).append(' ').append(p.name());
        out.append(") {\n  static std::atomic<jmethodID> cached_method_id(nullptr);\n  jclass clazz = ")
                .append(classAccessor(b)).append("(env);\n  ::jni_zero::internal::JniJavaCallContext<true> call_context;\n")
                .append("  call_context.Init<::jni_zero::MethodID::TYPE_STATIC>(env, clazz, \"").append(m.name())
                .append("\", \"").append(m.descriptor()).append("\", &cached_method_id);\n");
        String args = m.parameters().stream().map(p -> p.type().jniArgument(p.name())).reduce((a, c) -> a + ", " + c).orElse("");
        if (m.returnType().isVoid()) {
            out.append("  env->CallStaticVoidMethod(clazz, call_context.method_id()");
            if (!args.isEmpty()) out.append(", ").append(args);
            out.append(");\n}\n\n");
        } else {
            out.append("  auto result = env->CallStatic").append(m.returnType().jniCall()).append("Method(clazz, call_context.method_id()");
            if (!args.isEmpty()) out.append(", ").append(args);
            out.append(");\n  ").append(m.returnType().callbackReturn()).append("\n}\n\n");
        }
        return out.toString();
    }

    private static String nativeMacro(Binding b) {
        StringBuilder body = new StringBuilder("namespace {\\\n");
        if (!b.namespace().isEmpty()) body.append("using namespace ").append(b.namespace()).append(";\\\n");
        for (Method m : b.natives()) body.append(nativeFunction(b, m));
        body.append("}  // namespace\\\n");
        return "#define DEFINE_JNI_FOR_" + b.name() + "() \\\n" + body + "\n";
    }

    private static String nativeFunction(Binding b, Method m) {
        StringBuilder out = new StringBuilder("JNI_ZERO_BOUNDARY_EXPORT ").append(m.returnType().jniBoundary()).append(" Java_")
                .append(b.pkg().replace('.', '_')).append('_').append(b.name()).append("Jni_native").append(capitalize(m.name()))
                .append("(JNIEnv* env, jclass");
        for (Parameter p : m.parameters()) out.append(", ").append(p.type().jniBoundary()).append(' ').append(p.name());
        out.append(") {\\\n");
        for (Parameter p : m.parameters()) if (p.type().isReference()) {
            out.append("auto ").append(p.name()).append("_ref = jni_zero::JavaRef<").append(p.type().jniType())
                    .append(">::CreateLeaky(env, static_cast<").append(p.type().jniType()).append(">(").append(p.name()).append("));\\\n");
        }
        String cppArgs = m.parameters().stream().map(p -> p.type().isReference() ? p.name() + "_ref" : p.name())
                .reduce((a, c) -> a + ", " + c).orElse("");
        String impl = "JNI_" + b.name() + "_" + capitalize(m.name());
        out.append("auto dependent_context = [&](auto) { auto invoke = [&](auto&&... args) -> decltype(").append(impl)
                .append("(std::forward<decltype(args)>(args)...)) { return ").append(impl)
                .append("(std::forward<decltype(args)>(args)...); }; ");
        String withEnv = cppArgs.isEmpty() ? "env" : "env, " + cppArgs;
        out.append("if constexpr (requires { invoke(").append(withEnv).append("); }) return invoke(").append(withEnv)
                .append("); else if constexpr (requires { invoke(").append(cppArgs).append("); }) return invoke(").append(cppArgs)
                .append("); else static_assert(false, \"").append(impl).append("() is missing or has incorrect signature\"); };\\\n");
        if (m.returnType().isVoid()) out.append("dependent_context(0);\\\n");
        else if (m.returnType().isReference()) out.append("return dependent_context(0).ReleaseLocal();\\\n");
        else out.append("return dependent_context(0);\\\n");
        out.append("}\\\n");
        return out.toString();
    }

    private static void openNamespace(StringBuilder out, String namespace) { if (!namespace.isEmpty()) out.append("namespace ").append(namespace).append(" {\n\n"); }
    private static void closeNamespace(StringBuilder out, String namespace) { if (!namespace.isEmpty()) out.append("}  // namespace ").append(namespace).append("\n\n"); }
    private static String classAccessor(Binding b) { return b.qualifiedName().replace('.', '_') + "_clazz"; }
    private static String guard(Binding b, String suffix) { return b.qualifiedName().replace('.', '_') + '_' + suffix; }
    private static String capitalize(String value) { return Character.toUpperCase(value.charAt(0)) + value.substring(1); }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (var stream = Files.walk(path)) {
            for (Path child : stream.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
        }
    }

    private record Binding(String pkg, String name, String namespace, List<Method> natives, List<Method> callbacks) {
        String qualifiedName() { return pkg.isEmpty() ? name : pkg + "." + name; }
    }
    private record Method(String name, Type returnType, List<Parameter> parameters) {
        String descriptor() { return "(" + parameters.stream().map(p -> p.type().descriptor()).reduce("", String::concat) + ")" + returnType.descriptor(); }
    }
    private record Parameter(String name, Type type) {}

    private enum Type {
        VOID("void", "void", "V", "void", "void", false),
        BOOLEAN("boolean", "boolean", "Z", "bool", "jboolean", false),
        BYTE("byte", "byte", "B", "int8_t", "jbyte", false),
        CHAR("char", "char", "C", "uint16_t", "jchar", false),
        SHORT("short", "short", "S", "int16_t", "jshort", false),
        INT("int", "int", "I", "int32_t", "jint", false),
        LONG("long", "long", "J", "int64_t", "jlong", false),
        FLOAT("float", "float", "F", "float", "jfloat", false),
        DOUBLE("double", "double", "D", "double", "jdouble", false),
        STRING("String", "Object", "Ljava/lang/String;", "jstring", "jobject", true),
        OBJECT("Object", "Object", "Ljava/lang/Object;", "jobject", "jobject", true),
        OBJECT_ARRAY("Object[]", "Object", "[Ljava/lang/Object;", "jobjectArray", "jobject", true);

        private final String java, javaNative, descriptor, jniType, boundary;
        private final boolean reference;
        Type(String java, String javaNative, String descriptor, String jniType, String boundary, boolean reference) {
            this.java = java; this.javaNative = javaNative; this.descriptor = descriptor; this.jniType = jniType; this.boundary = boundary; this.reference = reference;
        }
        static Type parse(String value) {
            String simple = value.startsWith("java.lang.") ? value.substring("java.lang.".length()) : value;
            for (Type type : values()) if (type.java.equals(simple)) return type;
            throw new CodegenException("Unsupported JNI Zero type: " + value);
        }
        String java() { return java; }
        String javaNative() { return javaNative; }
        String javaCast() { return reference ? "(" + java + ") " : ""; }
        String descriptor() { return descriptor; }
        String jniType() { return jniType; }
        String jniBoundary() { return boundary; }
        boolean isReference() { return reference; }
        boolean isVoid() { return this == VOID; }
        String cpp() { return reference ? "::jni_zero::ScopedJavaLocalRef<" + jniType + ">" : jniType; }
        String cppParameter() { return reference ? "const ::jni_zero::JavaRef<" + jniType + ">&" : jniType; }
        String jniArgument(String name) { return reference ? name + ".obj()" : name; }
        String jniCall() { if (reference) return "Object"; return switch (this) { case BOOLEAN -> "Boolean"; case BYTE -> "Byte"; case CHAR -> "Char"; case SHORT -> "Short"; case INT -> "Int"; case LONG -> "Long"; case FLOAT -> "Float"; case DOUBLE -> "Double"; default -> throw new CodegenException("No JNI call for " + this); }; }
        String callbackReturn() { return reference ? "return ::jni_zero::ScopedJavaLocalRef<" + jniType + ">::Adopt(env, static_cast<" + jniType + ">(result));" : "return result;"; }
    }

    public static final class CodegenException extends RuntimeException {
        public CodegenException(String message) { super(message); }
    }
}

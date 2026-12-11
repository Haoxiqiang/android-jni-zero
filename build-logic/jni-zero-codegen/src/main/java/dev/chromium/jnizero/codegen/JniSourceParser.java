package dev.chromium.jnizero.codegen;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;
import dev.chromium.jnizero.codegen.JniMethod.Kind;
import dev.chromium.jnizero.codegen.JniType.Pointer;
import dev.chromium.jnizero.codegen.JniTypeResolver.PointerToken;
import dev.chromium.jnizero.codegen.JniZeroCodegen.CodegenException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.lang.model.element.Modifier;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

final class JniSourceParser {
    private JniSourceParser() {}

    private record SourceClass(CompilationUnitTree unit, ClassTree tree, String canonicalName,
            String binaryName, boolean topLevel) {}

    static List<Binding> parse(List<Path> sources, boolean runtime) throws IOException {
        if (sources.isEmpty()) return List.of();
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("JDK compiler is required for JNI Zero codegen");
        }
        try (StandardJavaFileManager files =
                compiler.getStandardFileManager(null, Locale.ROOT, StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> units = files.getJavaFileObjectsFromPaths(sources);
            JavacTask task = (JavacTask) compiler.getTask(
                    null,
                    files,
                    diagnostic -> {
                        if (diagnostic.getKind() == javax.tools.Diagnostic.Kind.ERROR) {
                            throw new CodegenException(diagnostic.toString());
                        }
                    },
                    List.of("-proc:none"),
                    null,
                    units);
            Trees trees = Trees.instance(task);
            List<SourceClass> classes = new ArrayList<>();
            for (CompilationUnitTree unit : task.parse()) {
                for (Tree declaration : unit.getTypeDecls()) {
                    if (declaration instanceof ClassTree clazz) {
                        collectClasses(unit, clazz, packageName(unit), packageName(unit), true, classes);
                    }
                }
            }
            Map<String, String> sourceTypes = new LinkedHashMap<>();
            for (SourceClass source : classes) {
                sourceTypes.put(source.canonicalName(), source.binaryName());
            }
            Map<String, PointerToken> pointerTokens = collectPointerTokens(classes, sourceTypes, trees);
            List<Binding> bindings = new ArrayList<>();
            for (SourceClass source : classes) {
                if (source.topLevel()) {
                    parseBinding(source, new JniTypeResolver(source.unit(), sourceTypes, pointerTokens, runtime),
                            trees, bindings);
                }
            }
            validateUniqueHeaderNames(bindings);
            return bindings;
        }
    }

    private static void collectClasses(CompilationUnitTree unit, ClassTree tree, String prefix,
            String binaryPrefix, boolean topLevel, List<SourceClass> result) {
        String simple = tree.getSimpleName().toString();
        String canonical = JniTypeResolver.qualify(prefix, simple);
        String binary = topLevel ? canonical : binaryPrefix + "$" + simple;
        result.add(new SourceClass(unit, tree, canonical, binary, topLevel));
        for (Tree member : tree.getMembers()) {
            if (member instanceof ClassTree nested) {
                collectClasses(unit, nested, canonical, binary, false, result);
            }
        }
    }

    private static Map<String, PointerToken> collectPointerTokens(List<SourceClass> classes,
            Map<String, String> sourceTypes, Trees trees) {
        Map<String, PointerToken> tokens = new LinkedHashMap<>();
        for (SourceClass source : classes) {
            ClassTree tree = source.tree();
            try {
                String target = annotationValue(tree.getModifiers().getAnnotations(), "JniType");
                if (target == null || tree.getKind() != Tree.Kind.INTERFACE) continue;
                JniTypeResolver resolver = new JniTypeResolver(source.unit(), sourceTypes, Map.of(), false);
                for (Tree parent : tree.getImplementsClause()) {
                    if (resolver.binaryName(parent.toString(), source.canonicalName())
                            .equals("org.jni_zero.JniTypeToken")) {
                        tokens.put(source.binaryName(), new PointerToken(source.canonicalName(), target));
                    }
                }
            } catch (CodegenException error) {
                throw withLocation(source.unit(), tree, trees, error);
            }
        }
        return tokens;
    }

    private static void parseBinding(SourceClass source, JniTypeResolver resolver, Trees trees,
            List<Binding> result) {
        CompilationUnitTree unit = source.unit();
        ClassTree clazz = source.tree();
        if (hasAnnotation(clazz.getModifiers().getAnnotations(), "NativeMethods")) {
            throw new CodegenException(location(unit, clazz, trees)
                    + ": @NativeMethods must annotate a nested interface");
        }
        String namespace;
        try {
            namespace = annotationValue(clazz.getModifiers().getAnnotations(), "JNINamespace");
        } catch (CodegenException error) {
            throw withLocation(unit, clazz, trees, error);
        }
        List<JniMethod> callbacks = new ArrayList<>();
        List<JniMethod> natives = new ArrayList<>();
        String nativeInterface = null;
        for (Tree member : clazz.getMembers()) {
            if (member instanceof MethodTree callback) {
                parseCallback(callback, source, resolver, trees, callbacks);
            }
            if (!(member instanceof ClassTree nested)
                    || !hasAnnotation(nested.getModifiers().getAnnotations(), "NativeMethods")) continue;
            if (nested.getKind() != Tree.Kind.INTERFACE) {
                throw new CodegenException(location(unit, nested, trees)
                        + ": @NativeMethods must annotate a nested interface");
            }
            if (nativeInterface != null) {
                throw new CodegenException(location(unit, nested, trees)
                        + ": only one nested @NativeMethods interface is supported per class");
            }
            nativeInterface = nested.getSimpleName().toString();
            parseNatives(nested, source, resolver, trees, natives);
        }
        validateUniqueMethodNames(natives, "@NativeMethods", unit, clazz, trees);
        validateUniqueMethodNames(callbacks, "@CalledByNative", unit, clazz, trees);
        if (!callbacks.isEmpty() || !natives.isEmpty()) {
            String pkg = packageName(unit);
            if (pkg.isEmpty() && !natives.isEmpty()) {
                throw new CodegenException(location(unit, clazz, trees)
                        + ": JNI classes that declare @NativeMethods must have a package");
            }
            result.add(new Binding(pkg, clazz.getSimpleName().toString(),
                    namespace == null ? "" : namespace, nativeInterface, natives, callbacks));
        }
    }

    private static void parseNatives(ClassTree nested, SourceClass source, JniTypeResolver resolver,
            Trees trees, List<JniMethod> natives) {
        for (Tree nestedMember : nested.getMembers()) {
            if (!(nestedMember instanceof MethodTree method)) continue;
            if (method.getBody() != null) {
                throw new CodegenException(location(source.unit(), method, trees)
                        + ": @NativeMethods declarations must not have a method body: "
                        + method.getName());
            }
            natives.add(method(method, Kind.NATIVE, true, source, resolver, trees));
        }
    }

    private static void parseCallback(MethodTree method, SourceClass source, JniTypeResolver resolver,
            Trees trees, List<JniMethod> callbacks) {
        List<? extends AnnotationTree> annotations = method.getModifiers().getAnnotations();
        boolean checked = hasAnnotation(annotations, "CalledByNative");
        boolean unchecked = hasAnnotation(annotations, "CalledByNativeUnchecked");
        if (!checked && !unchecked) return;
        if (checked && unchecked) {
            throw new CodegenException(location(source.unit(), method, trees)
                    + ": choose one @CalledByNative annotation");
        }
        Kind kind = method.getReturnType() == null ? Kind.CONSTRUCTOR
                : method.getModifiers().getFlags().contains(Modifier.STATIC) ? Kind.STATIC : Kind.INSTANCE;
        callbacks.add(method(method, kind, checked, source, resolver, trees));
    }

    private static JniMethod method(MethodTree tree, Kind kind, boolean checked, SourceClass source,
            JniTypeResolver resolver, Trees trees) {
        try {
            if (!tree.getTypeParameters().isEmpty()) {
                throw new CodegenException("generic JNI method declarations are unsupported");
            }
            List<JniParameter> parameters = new ArrayList<>();
            for (var parameter : tree.getParameters()) {
                JniType type = resolver.type(parameter.getType(), source.canonicalName(),
                        parameter.getModifiers().getAnnotations());
                if (kind == Kind.NATIVE && type.isPointer() && type.pointer() != Pointer.BORROWED) {
                    throw new CodegenException("@NativeMethods safe pointer parameters must use JniPtr");
                }
                parameters.add(new JniParameter(parameter.getName().toString(), type));
            }
            JniType returnType = kind == Kind.CONSTRUCTOR
                    ? JniType.reference(source.canonicalName(), source.binaryName(), Pointer.NONE, null)
                    : resolver.type(tree.getReturnType(), source.canonicalName(),
                            tree.getModifiers().getAnnotations());
            if (returnType.isPointer()
                    && ((kind == Kind.NATIVE) == (returnType.pointer() == Pointer.BORROWED))) {
                throw new CodegenException(kind == Kind.NATIVE
                        ? "@NativeMethods safe pointer returns must use JniRawPtr or JniUniquePtr"
                        : "@CalledByNative safe pointer returns must use JniPtr");
            }
            JniMethod method = new JniMethod(tree.getName().toString(), returnType,
                    List.copyOf(parameters), kind, checked);
            if (kind == Kind.NATIVE && method.hasNativeReceiver()) {
                var receiver = tree.getParameters().get(0);
                if (hasAnnotation(receiver.getModifiers().getAnnotations(), "Nullable")
                        || (receiver.getType() instanceof AnnotatedTypeTree annotated
                                && hasAnnotation(annotated.getAnnotations(), "Nullable"))) {
                    throw new CodegenException("native receiver self cannot be @Nullable");
                }
            }
            return method;
        } catch (CodegenException error) {
            throw withLocation(source.unit(), tree, trees, error);
        }
    }

    private static void validateUniqueMethodNames(List<JniMethod> methods, String annotation,
            CompilationUnitTree unit, ClassTree clazz, Trees trees) {
        Map<String, JniMethod> names = new LinkedHashMap<>();
        for (JniMethod method : methods) {
            String name = method.kind() == Kind.NATIVE ? method.capitalizedName() : method.callbackName();
            if (names.putIfAbsent(name, method) != null) {
                throw new CodegenException(location(unit, clazz, trees)
                        + ": overloaded or duplicate " + annotation + " method is not supported: "
                        + method.name());
            }
        }
    }

    private static void validateUniqueHeaderNames(List<Binding> bindings) {
        Map<String, Binding> byName = new LinkedHashMap<>();
        for (Binding binding : bindings) {
            Binding previous = byName.putIfAbsent(binding.name(), binding);
            if (previous != null) {
                throw new CodegenException("Duplicate JNI header basename " + binding.name()
                        + " for " + previous.qualifiedName() + " and " + binding.qualifiedName());
            }
        }
    }

    static String packageName(CompilationUnitTree unit) {
        return unit.getPackageName() == null ? "" : unit.getPackageName().toString();
    }

    private static String location(CompilationUnitTree unit, Tree tree, Trees trees) {
        long position = trees.getSourcePositions().getStartPosition(unit, tree);
        long line = position < 0 ? -1 : unit.getLineMap().getLineNumber(position);
        long column = position < 0 ? -1 : unit.getLineMap().getColumnNumber(position);
        return unit.getSourceFile().toUri().getPath() + ":" + line + ":" + column;
    }

    private static CodegenException withLocation(CompilationUnitTree unit, Tree tree, Trees trees,
            CodegenException error) {
        return new CodegenException(location(unit, tree, trees) + ": " + error.getMessage(), error);
    }

    private static boolean hasAnnotation(List<? extends AnnotationTree> annotations, String name) {
        return annotations.stream().anyMatch(annotation -> matchesAnnotation(annotation, name));
    }

    static String annotationValue(List<? extends AnnotationTree> annotations, String name) {
        for (AnnotationTree annotation : annotations) {
            if (!matchesAnnotation(annotation, name)) continue;
            if (annotation.getArguments().size() == 1) {
                Tree value = annotation.getArguments().get(0);
                if (value instanceof AssignmentTree assignment) value = assignment.getExpression();
                if (value instanceof LiteralTree literal && literal.getValue() instanceof String text
                        && !text.isBlank()) {
                    return text;
                }
            }
            throw new CodegenException("@" + name + " requires one nonempty string literal");
        }
        return null;
    }

    private static boolean matchesAnnotation(AnnotationTree annotation, String name) {
        String qualifiedName = annotation.getAnnotationType().toString();
        return qualifiedName.equals(name) || qualifiedName.equals("org.jni_zero." + name)
                || (name.equals("Nullable") && qualifiedName.endsWith(".Nullable"));
    }
}

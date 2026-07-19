package dev.chromium.jnizero.codegen;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;
import dev.chromium.jnizero.codegen.JniZeroCodegen.CodegenException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.lang.model.element.Modifier;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

final class JniSourceParser {
    private JniSourceParser() {}

    static List<Binding> parse(List<Path> sources) throws IOException {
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
            List<Binding> result = new ArrayList<>();
            for (CompilationUnitTree unit : task.parse()) {
                parseUnit(unit, trees, result);
            }
            validateUniqueHeaderNames(result);
            return result;
        }
    }

    private static void parseUnit(CompilationUnitTree unit, Trees trees, List<Binding> result) {
        String pkg = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
        for (Tree declaration : unit.getTypeDecls()) {
            if (!(declaration instanceof ClassTree clazz)) continue;
            String namespace = annotationValue(clazz.getModifiers(), "JNINamespace");
            List<JniMethod> callbacks = methodsWithAnnotation(clazz, "CalledByNative", unit, trees);
            List<JniMethod> natives = new ArrayList<>();
            int nativeInterfaceCount = parseNativeInterfaces(clazz, unit, trees, natives);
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
                result.add(new Binding(
                        pkg,
                        clazz.getSimpleName().toString(),
                        namespace == null ? "" : namespace,
                        List.copyOf(natives),
                        callbacks));
            }
        }
    }

    private static int parseNativeInterfaces(
            ClassTree clazz,
            CompilationUnitTree unit,
            Trees trees,
            List<JniMethod> natives) {
        int count = 0;
        for (Tree member : clazz.getMembers()) {
            if (!(member instanceof ClassTree nested)
                    || !hasAnnotation(nested.getModifiers(), "NativeMethods")) {
                continue;
            }
            count++;
            if (nested.getKind() != Tree.Kind.INTERFACE) {
                throw new CodegenException(location(unit, nested, trees)
                        + ": @NativeMethods must annotate a nested interface");
            }
            for (Tree nestedMember : nested.getMembers()) {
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
        return count;
    }

    private static List<JniMethod> methodsWithAnnotation(
            ClassTree clazz,
            String annotation,
            CompilationUnitTree unit,
            Trees trees) {
        List<JniMethod> result = new ArrayList<>();
        for (Tree member : clazz.getMembers()) {
            if (member instanceof MethodTree method
                    && hasAnnotation(method.getModifiers(), annotation)) {
                if (!method.getModifiers().getFlags().contains(Modifier.STATIC)) {
                    throw new CodegenException(location(unit, method, trees)
                            + ": only static @CalledByNative is supported: " + method.getName());
                }
                result.add(method(method, unit, trees));
            }
        }
        return List.copyOf(result);
    }

    private static void validateUniqueMethodNames(
            List<JniMethod> methods,
            String annotation,
            CompilationUnitTree unit,
            ClassTree clazz,
            Trees trees) {
        for (int i = 0; i < methods.size(); i++) {
            for (int j = i + 1; j < methods.size(); j++) {
                if (methods.get(i).name().equals(methods.get(j).name())) {
                    throw new CodegenException(location(unit, clazz, trees)
                            + ": overloaded or duplicate " + annotation
                            + " method is not supported: " + methods.get(i).name());
                }
            }
        }
    }

    private static void validateUniqueHeaderNames(List<Binding> bindings) {
        for (int i = 0; i < bindings.size(); i++) {
            for (int j = i + 1; j < bindings.size(); j++) {
                if (bindings.get(i).name().equals(bindings.get(j).name())) {
                    throw new CodegenException("Duplicate JNI header basename " + bindings.get(i).name()
                            + " for " + bindings.get(i).qualifiedName()
                            + " and " + bindings.get(j).qualifiedName());
                }
            }
        }
    }

    private static JniMethod method(MethodTree tree, CompilationUnitTree unit, Trees trees) {
        if (tree.getReturnType() == null) {
            throw new CodegenException(
                    location(unit, tree, trees) + ": constructors are not JNI methods");
        }
        try {
            List<JniParameter> parameters = tree.getParameters().stream()
                    .map(parameter -> new JniParameter(
                            parameter.getName().toString(),
                            JniType.parse(parameter.getType().toString())))
                    .toList();
            return new JniMethod(
                    tree.getName().toString(),
                    JniType.parse(tree.getReturnType().toString()),
                    parameters);
        } catch (CodegenException error) {
            throw new CodegenException(
                    location(unit, tree, trees) + ": " + error.getMessage(), error);
        }
    }

    private static String location(CompilationUnitTree unit, Tree tree, Trees trees) {
        long position = trees.getSourcePositions().getStartPosition(unit, tree);
        long line = position < 0 ? -1 : unit.getLineMap().getLineNumber(position);
        long column = position < 0 ? -1 : unit.getLineMap().getColumnNumber(position);
        return unit.getSourceFile().toUri().getPath() + ":" + line + ":" + column;
    }

    private static boolean hasAnnotation(ModifiersTree modifiers, String simpleName) {
        return modifiers.getAnnotations().stream()
                .anyMatch(annotation -> annotationName(annotation).equals(simpleName));
    }

    private static String annotationValue(ModifiersTree modifiers, String simpleName) {
        for (AnnotationTree annotation : modifiers.getAnnotations()) {
            if (!annotationName(annotation).equals(simpleName)) continue;
            if (annotation.getArguments().size() != 1) {
                throw new CodegenException("@" + simpleName + " requires one value");
            }
            String value = annotation.getArguments().get(0).toString();
            int equals = value.indexOf('=');
            if (equals >= 0) value = value.substring(equals + 1).trim();
            return value.replaceAll("^\"|\"$", "");
        }
        return null;
    }

    private static String annotationName(AnnotationTree annotation) {
        String name = annotation.getAnnotationType().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(dot + 1);
    }
}

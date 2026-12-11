package dev.chromium.jnizero.codegen;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ArrayTypeTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.WildcardTree;
import dev.chromium.jnizero.codegen.JniType.Pointer;
import dev.chromium.jnizero.codegen.JniZeroCodegen.CodegenException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Resolves source-set declarations and explicit imports without loading the build classpath. */
final class JniTypeResolver {
    record PointerToken(String javaName, String cppType) {}

    private static final Set<String> JAVA_LANG_TYPES = Set.of("ClassLoader", "Object", "String");
    private static final Set<String> POINTER_TYPES = Set.of(
            "org.jni_zero.JniPtr", "org.jni_zero.JniRawPtr", "org.jni_zero.JniUniquePtr",
            "org.jni_zero.JniTypeToken");
    private static final Set<String> RUNTIME_TYPES = Set.of(
            "java.lang.ClassLoader", "java.util.Map", "org.jni_zero.JniPtrInner");

    private final String packageName;
    private final Map<String, String> sourceTypes;
    private final Map<String, PointerToken> pointerTokens;
    private final List<String> imports;
    private final boolean runtime;

    JniTypeResolver(CompilationUnitTree unit, Map<String, String> sourceTypes,
            Map<String, PointerToken> pointerTokens, boolean runtime) {
        packageName = JniSourceParser.packageName(unit);
        this.sourceTypes = sourceTypes;
        this.pointerTokens = pointerTokens;
        this.runtime = runtime;
        imports = unit.getImports().stream()
                .filter(importTree -> !importTree.isStatic())
                .map(importTree -> importTree.getQualifiedIdentifier().toString())
                .toList();
    }

    JniType type(Tree tree, String owner, List<? extends AnnotationTree> modifierAnnotations) {
        String conversion = JniSourceParser.annotationValue(modifierAnnotations, "JniType");
        for (Tree component = tree; ; ) {
            if (component instanceof AnnotatedTypeTree annotated) {
                String value = JniSourceParser.annotationValue(annotated.getAnnotations(), "JniType");
                if (conversion != null && value != null) {
                    throw new CodegenException("duplicate @JniType conversion");
                }
                if (value != null) conversion = value;
                component = annotated.getUnderlyingType();
            } else if (component instanceof ArrayTypeTree array) {
                component = array.getType();
            } else {
                break;
            }
        }
        JniType type = resolveType(tree, owner);
        if (!isSupportedType(type)) {
            throw new CodegenException("Unsupported JNI Zero type: " + tree);
        }
        if (conversion == null) return type;
        if (type.isVoid() || type.isPointer() || (type.isArray() && type.element().isReference())
                || (type.isReference() && !type.isArray() && !isBasicReference(type))) {
            throw new CodegenException("@JniType is unsupported on " + tree);
        }
        return type.withConversion(conversion);
    }

    private boolean isSupportedType(JniType type) {
        if (!type.isReference() || type.isPointer() || isBasicReference(type)) return true;
        if (type.isArray()) {
            return !type.element().isReference()
                    || type.element().descriptor().equals("Ljava/lang/Object;");
        }
        return runtime && RUNTIME_TYPES.contains(type.binaryName());
    }

    private static boolean isBasicReference(JniType type) {
        return type.descriptor().equals("Ljava/lang/Object;")
                || type.descriptor().equals("Ljava/lang/String;");
    }

    private JniType resolveType(Tree tree, String owner) {
        if (tree instanceof AnnotatedTypeTree annotated) {
            return resolveType(annotated.getUnderlyingType(), owner);
        }
        if (tree instanceof ArrayTypeTree array) {
            JniType element = resolveType(array.getType(), owner);
            if (element.isPointer()) {
                throw new CodegenException("arrays of safe pointers are unsupported: " + tree);
            }
            return JniType.array(element);
        }
        if (tree instanceof ParameterizedTypeTree parameters) {
            String binaryName = binaryName(parameters.getType().toString(), owner);
            Pointer pointer = Pointer.forClass(binaryName);
            List<? extends Tree> arguments = parameters.getTypeArguments();
            if (pointer != Pointer.NONE) {
                if (arguments.size() != 1) {
                    throw new CodegenException("safe pointer requires one JniTypeToken: " + tree);
                }
                PointerToken token = pointerTokens.get(binaryName(arguments.get(0).toString(), owner));
                if (token == null) {
                    throw new CodegenException("safe pointer requires an @JniType JniTypeToken "
                            + "declared in this JNI source set: " + tree);
                }
                String java = binaryName + "<" + token.javaName() + ">";
                return JniType.reference(java, binaryName, pointer, token.cppType());
            }
            String java = javaName(binaryName) + arguments.stream()
                    .map(argument -> genericArgument(argument, owner))
                    .collect(Collectors.joining(", ", "<", ">"));
            return JniType.reference(java, binaryName, Pointer.NONE, null);
        }
        String name = tree.toString();
        JniType primitive = JniType.primitive(name);
        if (primitive != null) return primitive;
        String binaryName = binaryName(name, owner);
        if (Pointer.forClass(binaryName) != Pointer.NONE) {
            throw new CodegenException("safe pointer requires one JniTypeToken: " + tree);
        }
        return JniType.reference(javaName(binaryName), binaryName, Pointer.NONE, null);
    }

    private String genericArgument(Tree tree, String owner) {
        if (tree instanceof WildcardTree wildcard) {
            if (wildcard.getBound() == null) return "?";
            String bound = genericArgument(wildcard.getBound(), owner);
            return (tree.getKind() == Tree.Kind.EXTENDS_WILDCARD ? "? extends " : "? super ") + bound;
        }
        if (tree instanceof AnnotatedTypeTree annotated) {
            if (JniSourceParser.annotationValue(annotated.getAnnotations(), "JniType") != null) {
                throw new CodegenException("@JniType is unsupported within generic arguments: " + tree);
            }
            return genericArgument(annotated.getUnderlyingType(), owner);
        }
        if (tree instanceof ArrayTypeTree array) {
            return genericArgument(array.getType(), owner) + "[]";
        }
        return resolveType(tree, owner).java();
    }

    String binaryName(String name, String owner) {
        for (String scope = owner; !scope.isEmpty(); ) {
            String nested = sourceTypes.get(scope + "." + name);
            if (nested != null) return nested;
            int dot = scope.lastIndexOf('.');
            scope = dot < 0 ? "" : scope.substring(0, dot);
        }
        for (String imported : imports) {
            String simpleName = imported.substring(imported.lastIndexOf('.') + 1);
            if (name.equals(simpleName)) return qualifiedBinaryName(imported);
            if (!simpleName.equals("*") && name.startsWith(simpleName + ".")) {
                return qualifiedBinaryName(imported + name.substring(simpleName.length()));
            }
        }
        String samePackage = qualify(packageName, name);
        String local = sourceTypes.get(samePackage);
        if (local != null) return local;
        if (isKnown(samePackage)) return samePackage;
        if (JAVA_LANG_TYPES.contains(name)) return "java.lang." + name;
        if (sourceTypes.containsKey(name) || isKnown(name) || isQualified(name)) {
            return qualifiedBinaryName(name);
        }
        List<String> wildcardMatches = imports.stream()
                .filter(imported -> imported.endsWith(".*"))
                .map(imported -> imported.substring(0, imported.length() - 1) + name)
                .filter(candidate -> sourceTypes.containsKey(candidate) || isKnown(candidate))
                .distinct()
                .toList();
        if (wildcardMatches.size() == 1) return qualifiedBinaryName(wildcardMatches.get(0));
        throw new CodegenException("Unsupported JNI Zero type: " + name
                + " (use an explicit import or a source-set declaration)");
    }

    private static boolean isKnown(String name) {
        return POINTER_TYPES.contains(name) || RUNTIME_TYPES.contains(name)
                || (name.startsWith("java.lang.") && JAVA_LANG_TYPES.contains(name.substring(10)));
    }

    private static boolean isQualified(String name) {
        return name.indexOf('.') > 0 && Character.isLowerCase(name.charAt(0));
    }

    private String qualifiedBinaryName(String canonical) {
        return sourceTypes.getOrDefault(canonical, canonical);
    }

    private static String javaName(String binaryName) {
        if (isKnown(binaryName) && binaryName.startsWith("java.lang.")) {
            return binaryName.substring("java.lang.".length());
        }
        return binaryName.replace('$', '.');
    }

    static String qualify(String prefix, String name) {
        return prefix.isEmpty() ? name : prefix + "." + name;
    }
}

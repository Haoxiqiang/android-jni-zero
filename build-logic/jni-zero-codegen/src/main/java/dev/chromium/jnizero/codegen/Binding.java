package dev.chromium.jnizero.codegen;

import java.util.List;

record Binding(
        String pkg,
        String name,
        String namespace,
        List<JniMethod> natives,
        List<JniMethod> callbacks) {
    String qualifiedName() {
        return pkg.isEmpty() ? name : pkg + "." + name;
    }

    String classAccessor() {
        return qualifiedName().replace('.', '_') + "_clazz";
    }

    String guard(String suffix) {
        return qualifiedName().replace('.', '_') + '_' + suffix;
    }
}

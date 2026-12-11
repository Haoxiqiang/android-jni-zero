package dev.chromium.jnizero.codegen;

import java.util.List;

record Binding(
        String pkg,
        String name,
        String namespace,
        String nativeInterface,
        List<JniMethod> natives,
        List<JniMethod> callbacks) {
    String qualifiedName() {
        return pkg.isEmpty() ? name : pkg + "." + name;
    }

    String cppName() {
        return name.matches("[A-Za-z_][A-Za-z0-9_]*") ? name : JniNames.mangle(name);
    }

    String classAccessor() {
        return JniNames.mangle(qualifiedName()) + "_clazz";
    }

    String guard(String suffix) {
        return JniNames.mangle(qualifiedName()) + '_' + suffix;
    }
}

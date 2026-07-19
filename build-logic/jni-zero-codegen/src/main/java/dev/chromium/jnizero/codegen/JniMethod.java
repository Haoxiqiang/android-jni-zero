package dev.chromium.jnizero.codegen;

import java.util.List;

record JniMethod(String name, JniType returnType, List<JniParameter> parameters) {
    String descriptor() {
        return "(" + parameters.stream()
                .map(parameter -> parameter.type().descriptor())
                .reduce("", String::concat) + ")" + returnType.descriptor();
    }

    String capitalizedName() {
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }
}

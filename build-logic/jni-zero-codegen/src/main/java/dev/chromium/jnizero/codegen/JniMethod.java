package dev.chromium.jnizero.codegen;

import java.util.List;

record JniMethod(String name, JniType returnType, List<JniParameter> parameters, Kind kind,
        boolean checked) {
    enum Kind {
        NATIVE, STATIC, INSTANCE, CONSTRUCTOR
    }

    String descriptor() {
        return "(" + parameters.stream()
                .map(parameter -> parameter.type().descriptor())
                .reduce("", String::concat) + ")" + (kind == Kind.CONSTRUCTOR ? "V" : returnType.descriptor());
    }

    String capitalizedName() {
        int first = name.codePointAt(0);
        return Character.toString(Character.toUpperCase(first)) + name.substring(Character.charCount(first));
    }

    String callbackName() {
        return kind == Kind.CONSTRUCTOR ? "Constructor" : name;
    }

    boolean hasNativeReceiver() {
        return !parameters.isEmpty() && parameters.get(0).name().equals("self")
                && parameters.get(0).type().pointer() == JniType.Pointer.BORROWED;
    }
}

package dev.chromium.jnizero.codegen;

import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;

final class JavaProxyEmitter {
    Path outputPath(Binding binding, Path outputRoot) {
        return outputRoot
                .resolve(binding.pkg().replace('.', '/'))
                .resolve(binding.name() + "Jni.java");
    }

    String emit(Binding binding) {
        String methods = binding.natives().stream()
                .map(this::emitMethod)
                .collect(Collectors.joining("\n")) + "\n";
        return StrictTemplate.render(
                "java_proxy.tpl",
                Map.of(
                        "packageName", binding.pkg(),
                        "className", binding.name(),
                        "methods", methods));
    }

    private String emitMethod(JniMethod method) {
        String arguments = method.parameters().stream()
                .map(JniParameter::name)
                .collect(Collectors.joining(", "));
        return StrictTemplate.render(
                "java_native_method.tpl",
                Map.of(
                        "nativeReturnType", method.returnType().javaNative(),
                        "capitalizedMethodName", method.capitalizedName(),
                        "nativeParameters", parameters(method, true),
                        "returnType", method.returnType().java(),
                        "methodName", method.name(),
                        "parameters", parameters(method, false),
                        "returnStatement", method.returnType().isVoid()
                                ? ""
                                : "return " + method.returnType().javaCast(),
                        "arguments", arguments));
    }

    private static String parameters(JniMethod method, boolean nativeTypes) {
        return method.parameters().stream()
                .map(parameter -> (nativeTypes
                                ? parameter.type().javaNative()
                                : parameter.type().java())
                        + " " + parameter.name())
                .collect(Collectors.joining(", "));
    }
}

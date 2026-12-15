package dev.chromium.jnizero.codegen;

import java.nio.file.Path;
import java.util.ArrayList;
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
                        "nativeInterface", binding.nativeInterface(),
                        "methods", methods));
    }

    private String emitMethod(JniMethod method) {
        var arguments = new ArrayList<String>();
        var nativeParameters = new ArrayList<String>();
        for (JniParameter parameter : method.parameters()) {
            String argument = parameter.name();
            if (arguments.isEmpty() && method.hasNativeReceiver()) {
                argument = "java.util.Objects.requireNonNull(" + argument + ")";
            }
            arguments.add(parameter.type().isPointer()
                    ? "org.jni_zero.JniZeroInternal.getNativePtr(" + argument + ")"
                    : argument);
            nativeParameters.add(parameter.type().javaNative() + " " + parameter.name());
        }
        String parameters = method.parameters().stream()
                .map(parameter -> parameter.type().java() + " " + parameter.name())
                .collect(Collectors.joining(", "));
        return StrictTemplate.render(
                "java_native_method.tpl",
                Map.of(
                        "nativeReturnType", method.returnType().javaNative(),
                        "capitalizedMethodName", method.capitalizedName(),
                        "nativeParameters", String.join(", ", nativeParameters),
                        // The JNI boundary returns Object. The parser validates the token for
                        // JniRawPtr<T> and JniUniquePtr<T>, but javac cannot check T after erasure.
                        "pointerCastAnnotation", method.returnType().isPointer()
                                ? "  @SuppressWarnings(\"unchecked\")\n" : "",
                        "returnType", method.returnType().java(),
                        "methodName", method.name(),
                        "parameters", parameters,
                        "returnStatement", method.returnType().isVoid()
                                ? ""
                                : "return " + method.returnType().javaCast(),
                        "arguments", String.join(", ", arguments)));
    }
}

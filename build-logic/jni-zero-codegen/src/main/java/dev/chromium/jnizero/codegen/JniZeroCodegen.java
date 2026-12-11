package dev.chromium.jnizero.codegen;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Small, deliberately bounded JVM implementation of the JNI Zero source generator. */
public final class JniZeroCodegen {
    private JniZeroCodegen() {}

    public record Request(List<Path> javaSources, Path javaOutput, Path headerOutput, Path report,
            boolean runtime) {
        public Request(List<Path> javaSources, Path javaOutput, Path headerOutput, Path report) {
            this(javaSources, javaOutput, headerOutput, report, false);
        }
    }

    public static void generate(Request request) throws IOException {
        List<Path> sources = request.javaSources().stream().sorted().toList();
        deleteTree(request.javaOutput());
        deleteTree(request.headerOutput());
        Files.createDirectories(request.javaOutput());
        Files.createDirectories(request.headerOutput());

        List<Binding> bindings = JniSourceParser.parse(sources, request.runtime());
        JavaProxyEmitter javaEmitter = new JavaProxyEmitter();
        CppHeaderEmitter headerEmitter = new CppHeaderEmitter();
        for (Binding binding : bindings) {
            if (!binding.natives().isEmpty()) {
                write(javaEmitter.outputPath(binding, request.javaOutput()), javaEmitter.emit(binding));
            }
            Path headerDirectory = request.runtime()
                    ? request.headerOutput().resolve("third_party/jni_zero/generate_jni")
                    : request.headerOutput();
            write(headerDirectory.resolve(binding.name() + "_shared_jni.h"), headerEmitter.emitShared(binding));
            write(headerDirectory.resolve(binding.name() + "_jni.h"), headerEmitter.emit(binding));
        }
        write(request.report(), new BindingReportWriter().emit(bindings));
    }

    private static void write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (var stream = Files.walk(path)) {
            for (Path child : stream.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
        }
    }

    public static final class CodegenException extends RuntimeException {
        public CodegenException(String message) {
            super(message);
        }

        public CodegenException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}

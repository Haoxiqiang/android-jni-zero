package dev.chromium.jnizero.codegen;

import dev.chromium.jnizero.codegen.JniZeroCodegen.CodegenException;
import java.util.ArrayList;
import java.util.List;

/** Owns C/C++ preprocessor continuation characters so emitters only provide logical lines. */
final class CppMacroWriter {
    private final String declaration;
    private final List<String> lines = new ArrayList<>();

    CppMacroWriter(String declaration) {
        if (!declaration.startsWith("#define ")) {
            throw new IllegalArgumentException("Macro declaration must start with #define");
        }
        this.declaration = declaration;
    }

    void line(String line) {
        if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0 || line.endsWith("\\")) {
            throw new CodegenException("C++ macro logical lines must not contain continuations: " + line);
        }
        lines.add(line);
    }

    void block(String block) {
        if (!block.endsWith("\n")) {
            throw new CodegenException("C++ macro block must end with an LF newline");
        }
        String withoutFinalNewline = block.substring(0, block.length() - 1);
        for (String line : withoutFinalNewline.split("\n", -1)) line(line);
    }

    String render() {
        StringBuilder output = new StringBuilder(declaration).append(" \\\n");
        for (String line : lines) output.append(line).append("\\\n");
        return output.append('\n').toString();
    }
}

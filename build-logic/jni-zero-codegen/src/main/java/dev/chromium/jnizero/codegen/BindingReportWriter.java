package dev.chromium.jnizero.codegen;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class BindingReportWriter {
    String emit(List<Binding> bindings) {
        String entries = bindings.stream()
                .map(this::entry)
                .collect(Collectors.joining(",\n"));
        return StrictTemplate.render("binding_report.tpl", Map.of("entries", entries));
    }

    private String entry(Binding binding) {
        return StrictTemplate.render(
                "binding_report_entry.tpl",
                Map.of(
                        "javaClass", escapeJson(binding.qualifiedName()),
                        "header", escapeJson(binding.name() + "_jni.h"),
                        "nativeMethodCount", Integer.toString(binding.natives().size()),
                        "calledByNativeCount", Integer.toString(binding.callbacks().size())));
    }

    private static String escapeJson(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\b' -> escaped.append("\\b");
                case '\f' -> escaped.append("\\f");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (character < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.toString();
    }
}

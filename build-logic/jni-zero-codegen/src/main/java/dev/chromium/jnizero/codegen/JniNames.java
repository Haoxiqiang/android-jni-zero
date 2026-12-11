package dev.chromium.jnizero.codegen;

import java.util.Locale;

final class JniNames {
    private JniNames() {}

    static String mangle(String name) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                out.append(c);
            } else {
                out.append(switch (c) {
                    case '.', '/' -> "_";
                    case '_' -> "_1";
                    case ';' -> "_2";
                    case '[' -> "_3";
                    default -> String.format(Locale.ROOT, "_0%04x", (int) c);
                });
            }
        }
        return out.toString();
    }
}

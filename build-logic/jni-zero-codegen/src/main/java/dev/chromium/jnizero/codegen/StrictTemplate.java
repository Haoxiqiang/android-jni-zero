package dev.chromium.jnizero.codegen;

import dev.chromium.jnizero.codegen.JniZeroCodegen.CodegenException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Renders named placeholders without putting conditionals or iteration into templates. */
final class StrictTemplate {
    private static final String ROOT = "/dev/chromium/jnizero/codegen/templates/";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z][A-Za-z0-9]*)}");

    private StrictTemplate() {}

    static String render(String templateName, Map<String, String> values) {
        return renderText(templateName, load(templateName), values);
    }

    static String renderText(String templateName, String template, Map<String, String> values) {
        if (PLACEHOLDER.matcher(template).replaceAll("").contains("${")) {
            throw new CodegenException(
                    "Template " + templateName + " contains an invalid or unresolved placeholder");
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        Set<String> referenced = new HashSet<>();
        StringBuilder output = new StringBuilder(template.length());
        while (matcher.find()) {
            String name = matcher.group(1);
            String value = values.get(name);
            if (value == null) {
                throw new CodegenException(
                        "Template " + templateName + " requires missing value: " + name);
            }
            referenced.add(name);
            matcher.appendReplacement(output, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(output);
        Set<String> unused = new TreeSet<>(values.keySet());
        unused.removeAll(referenced);
        if (!unused.isEmpty()) {
            throw new CodegenException(
                    "Template " + templateName + " received unused values: " + unused);
        }
        return output.toString();
    }

    private static String load(String templateName) {
        String resource = ROOT + templateName;
        try (InputStream input = StrictTemplate.class.getResourceAsStream(resource)) {
            if (input == null) throw new CodegenException("Missing codegen template: " + resource);
            String template = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            if (template.indexOf('\r') >= 0) {
                throw new CodegenException("Codegen template must use LF newlines: " + resource);
            }
            return template;
        } catch (IOException error) {
            throw new CodegenException("Failed to read codegen template: " + resource, error);
        }
    }
}

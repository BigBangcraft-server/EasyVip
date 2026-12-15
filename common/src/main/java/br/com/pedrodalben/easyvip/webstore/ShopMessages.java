package br.com.pedrodalben.easyvip.webstore;

import br.com.pedrodalben.easyvip.config.TomlParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ShopMessages {
    private static final String FILE = "shop_messages.toml";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z_]+)}");
    private static final String BUNDLED = readBundled();
    private static final Map<String, Object> DEFAULTS = TomlParser.parse(BUNDLED);
    private static volatile Map<String, Object> current = DEFAULTS;

    private ShopMessages() {}

    private static String readBundled() {
        try (var input = Objects.requireNonNull(ShopMessages.class.getResourceAsStream("/" + FILE))) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new IllegalStateException(FILE, error);
        }
    }

    public static void load(Path directory) throws IOException {
        Path file = directory.resolve(FILE);
        if (!Files.exists(file)) Files.writeString(file, BUNDLED);
        current = TomlParser.parseFile(file);
    }

    private static String find(Map<String, Object> config, String key) {
        String[] parts = key.split("\\.", 2);
        Object value = config.get(parts[0]);
        if (parts.length == 2) value = value instanceof Map<?, ?> table ? table.get(parts[1]) : null;
        return value instanceof String text ? text : null;
    }

    public static String message(String key, Object... variables) {
        String template = find(current, key);
        if (template == null) template = find(DEFAULTS, key);
        if (template == null) template = Objects.requireNonNullElse(find(current, "errors.unknown"), find(DEFAULTS, "errors.unknown"));
        if (variables.length == 0) return template;
        var values = new HashMap<String, String>();
        for (int i = 0; i < variables.length; i += 2) {
            values.put((String) variables[i], String.valueOf(variables[i + 1]));
        }
        return PLACEHOLDER.matcher(template).replaceAll(match ->
                Matcher.quoteReplacement(values.getOrDefault(match.group(1), match.group())));
    }
}

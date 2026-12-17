package br.com.pedrodalben.easyvip.webstore;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;

/** A validated, immutable set of presentation snapshots. No commands, target IDs or payment data. */
public final class CentralMenus {
    private static final int MAX_FILE = 65536;
    private static final Set<String> PAGES = Set.of("loading", "home", "compare", "plan", "preview",
            "kits", "claim", "link", "help", "notice", "contact", "review", "history", "order", "activation", "pix");
    private static final Set<String> CARDS = Set.of("welcome", "kits", "history", "compare", "help",
            "refresh", "check_kits", "purchases_help", "link", "overlap", "cancel", "check_payment", "later");
    private static final Set<String> LABELS = Set.of("back", "central", "close", "previous", "next", "zoom", "email");

    public record Card(String name, String icon, List<String> lines) {}
    private final Map<String, Card> cards = new HashMap<>();
    private final Map<String, String> labels = new HashMap<>();
    private final Map<String, String> layouts = new HashMap<>();
    private final Map<String, String> captions = new HashMap<>();
    private final String tab;

    public Card card(String key) { return Objects.requireNonNull(cards.get(key)); }
    public String label(String key) { return Objects.requireNonNull(labels.get(key)); }
    public String layout(String page) { return Objects.requireNonNull(layouts.get(page)); }
    public String caption(String page, String dynamic) { return captions.getOrDefault(page, dynamic); }
    public String tab() { return tab; }

    public static CentralMenus load(Path file, Predicate<String> itemExists) throws IOException {
        return load(Files.newInputStream(file), itemExists);
    }

    public static CentralMenus load(InputStream input, Predicate<String> itemExists) throws IOException {
        try (var in = Objects.requireNonNull(input)) {
            byte[] bytes = in.readNBytes(MAX_FILE + 1);
            check(bytes.length <= MAX_FILE, "64 KiB");
            var text = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes));
            try (var reader = new JsonReader(new StringReader(text.toString()))) {
                JsonElement root = read(reader, 0);
                check(reader.peek() == JsonToken.END_DOCUMENT && root.isJsonObject(), "JSON");
                return new CentralMenus(root.getAsJsonObject(), itemExists);
            }
        }
    }

    // Reject duplicate names before Gson can replace them. Bound nesting even for a malformed file.
    private static JsonElement read(JsonReader reader, int depth) throws IOException {
        check(depth <= 8, "profundidade");
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    check(key.matches("[a-z_]{1,32}") && !object.has(key), "campo inválido ou duplicado");
                    object.add(key, read(reader, depth + 1));
                }
                reader.endObject();
                yield object;
            }
            case BEGIN_ARRAY -> {
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) {
                    check(array.size() < 54, "lista");
                    array.add(read(reader, depth + 1));
                }
                reader.endArray();
                yield array;
            }
            case STRING -> new JsonPrimitive(reader.nextString());
            case BOOLEAN -> new JsonPrimitive(reader.nextBoolean());
            case NUMBER -> {
                String value = reader.nextString();
                check(value.matches("0|[1-9][0-9]?"), "inteiro");
                yield new JsonPrimitive(Integer.parseInt(value));
            }
            default -> throw new IllegalArgumentException("tipo JSON");
        };
    }

    private CentralMenus(JsonObject root, Predicate<String> itemExists) {
        only(root, "schema", "tab", "title", "icon", "theme", "accent", "labels", "pages", "cards");
        number(root.get("schema"), 1, 1, "schema");
        JsonObject entry = object(root, "tab");
        only(entry, "label", "icon", "index");
        text(entry, "label", 16);
        icon(entry, itemExists);
        number(entry.get("index"), 0, 31, "tab.index");
        tab = entry.toString();
        check(bytes(tab) <= 384, "tab");
        text(root, "title", 72);
        style(root, itemExists);
        JsonObject ui = object(root, "labels");
        check(ui.keySet().equals(LABELS), "labels");
        for (String key : LABELS) labels.put(key, text(ui, key, key.equals("email") ? 64 : 16));

        JsonObject templates = object(root, "cards");
        check(templates.keySet().equals(CARDS), "cards");
        for (String key : CARDS) {
            JsonObject card = object(templates, key);
            only(card, "name", "icon", "lines");
            JsonArray lines = array(card, "lines");
            check(lines.size() <= 3, key + ".lines");
            List<String> lore = new ArrayList<>();
            for (var line : lines) lore.add(literal(line, 110, key));
            cards.put(key, new Card(text(card, "name", 54), icon(card, itemExists), List.copyOf(lore)));
        }

        JsonObject pages = object(root, "pages");
        check(pages.keySet().equals(PAGES), "pages");
        for (String id : PAGES) {
            JsonObject page = object(pages, id);
            only(page, "caption", "icon", "theme", "accent", "columns", "lines", "groups");
            if (Set.of("plan", "preview").contains(id)) check(!page.has("caption"), id + ".caption");
            else captions.put(id, text(page, "caption", 64));
            grid(page);
            Set<Integer> seen = new HashSet<>();
            if (page.has("groups")) for (JsonElement element : array(page, "groups")) {
                check(element.isJsonObject(), id + ".groups");
                JsonObject group = element.getAsJsonObject();
                only(group, "heading", "slots", "columns", "lines", "highlight");
                grid(group);
                if (group.has("heading")) text(group, "heading", 64);
                if (group.has("highlight")) check(group.get("highlight").isJsonPrimitive()
                        && group.getAsJsonPrimitive("highlight").isBoolean(), id + ".highlight");
                JsonArray slots = array(group, "slots");
                check(!slots.isEmpty(), id + ".slots");
                for (var slot : slots) check(seen.add(number(slot, 0, 53, id + ".slots")), id + ".slot repetido");
            }

            // Explicit projection. The client never receives the configuration or any other page.
            JsonObject layout = new JsonObject();
            for (String field : List.of("schema", "title", "icon", "theme", "accent"))
                layout.add(field, page.has(field) ? page.get(field) : root.get(field));
            style(layout, itemExists);
            for (String field : List.of("groups", "columns", "lines"))
                if (page.has(field)) layout.add(field, page.get(field));
            JsonObject controls = new JsonObject();
            for (String key : List.of("back", "central", "close")) controls.add(key, ui.get(key));
            if (id.equals("contact")) controls.add("email", ui.get("email"));
            if (id.equals("pix")) controls.add("zoom", ui.get("zoom"));
            layout.add("labels", controls);
            String wire = layout.toString();
            check(bytes(wire) <= 8192, id + " > 8 KiB");
            layouts.put(id, wire);
        }
    }

    private static int bytes(String value) { return value.getBytes(StandardCharsets.UTF_8).length; }
    private static void grid(JsonObject value) {
        if (value.has("columns")) number(value.get("columns"), 1, 4, "columns");
        if (value.has("lines")) number(value.get("lines"), 0, 6, "lines");
    }
    private static void style(JsonObject value, Predicate<String> exists) {
        icon(value, exists);
        check(Set.of("classic", "christmas", "trainer").contains(text(value, "theme", 9)), "theme");
        check(text(value, "accent", 7).matches("#[a-fA-F0-9]{6}"), "accent");
    }
    private static String icon(JsonObject object, Predicate<String> exists) {
        String id = text(object, "icon", 96);
        check(id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") && !id.contains("..") && !id.contains(":/")
                && !id.equals("minecraft:air") && exists.test(id), "icon");
        return id;
    }
    private static int number(JsonElement value, int min, int max, String key) {
        check(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                && value.getAsInt() >= min && value.getAsInt() <= max, key);
        return value.getAsInt();
    }
    private static JsonObject object(JsonObject parent, String key) {
        check(parent.has(key) && parent.get(key).isJsonObject(), key);
        return parent.getAsJsonObject(key);
    }
    private static JsonArray array(JsonObject parent, String key) {
        check(parent.has(key) && parent.get(key).isJsonArray(), key);
        return parent.getAsJsonArray(key);
    }
    private static String text(JsonObject object, String key, int max) { return literal(object.get(key), max, key); }
    private static String literal(JsonElement element, int max, String key) {
        check(element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString(), key);
        String value = element.getAsString();
        check(!value.isBlank() && value.length() <= max && !value.contains("§")
                && value.codePoints().noneMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                || Character.getType(c) == Character.SURROGATE), key);
        return value;
    }
    private static void only(JsonObject value, String... fields) {
        for (String key : value.keySet()) check(Set.of(fields).contains(key), "campo desconhecido " + key);
    }
    private static void check(boolean valid, String field) {
        if (!valid) throw new IllegalArgumentException(field);
    }
}

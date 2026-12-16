package br.com.pedrodalben.easyvip.webstore;

import com.google.gson.*;
import java.nio.file.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class CentralMenusTest {
    @TempDir Path dir;
    private final Path defaults = Path.of("../docs/vip-menus.json");

    private JsonObject sample() throws Exception {
        return JsonParser.parseString(Files.readString(defaults)).getAsJsonObject();
    }

    private CentralMenus load(String data) throws Exception {
        return CentralMenus.load(Files.writeString(dir.resolve("test.json"), data), id -> id.startsWith("minecraft:"));
    }

    private void reject(Consumer<JsonObject> edit) throws Exception {
        var json = sample();
        edit.accept(json);
        assertThrows(IllegalArgumentException.class, () -> load(json.toString()));
    }

    @Test void clientSeesOnlyOnePageAndItsControls() throws Exception {
        var menus = load(Files.readString(defaults));
        assertEquals(16, sample().getAsJsonObject("pages").size());
        for (String page : sample().getAsJsonObject("pages").keySet()) {
            var data = JsonParser.parseString(menus.layout(page)).getAsJsonObject();
            assertEquals(1, data.get("schema").getAsInt());
            assertFalse(data.has("pages") || data.has("cards") || data.has("tab"));
            assertEquals(page.equals("contact"),data.getAsJsonObject("labels").has("email"));
            assertEquals(page.equals("pix"),data.getAsJsonObject("labels").has("zoom"));
        }
        assertEquals("Maré / Brisa", menus.caption("preview","Maré / Brisa"));
        assertFalse(menus.tab().contains("pages"));
    }

    @Test void reloadBuildsIndependentSnapshot() throws Exception {
        var before = load(Files.readString(defaults));
        var changed = sample();
        changed.getAsJsonObject("pages").getAsJsonObject("home").addProperty("accent", "#006688");
        changed.getAsJsonObject("cards").getAsJsonObject("kits").addProperty("name", "Retiradas");
        var after = load(changed.toString());
        assertTrue(after.layout("home").contains("#006688"));
        assertEquals(before.layout("kits"), after.layout("kits"));
        assertNotEquals(before.layout("home"), after.layout("home"));
        assertEquals("Meus kits", before.card("kits").name());
        assertEquals("Retiradas", after.card("kits").name());
    }

    @Test void rejectsUnknownActionsTargetsAndFormatting() throws Exception {
        reject(root -> root.getAsJsonObject("tab").addProperty("command","example"));
        reject(root -> root.getAsJsonObject("cards").getAsJsonObject("history").addProperty("url","example"));
        reject(root -> root.getAsJsonObject("pages").getAsJsonObject("review").addProperty("price_cents",1));
        reject(root -> root.addProperty("title","invisível\u202e"));
        reject(root -> root.addProperty("title","§aVIP"));
        reject(root -> root.addProperty("icon","unknown:absent"));
        reject(root -> root.addProperty("schema",2));
        reject(root -> root.getAsJsonObject("pages").remove("activation"));
    }

    @Test void rejectsDuplicateKeysSlotsAndOutOfBoundsValues() throws Exception {
        var text = Files.readString(defaults);
        assertThrows(IllegalArgumentException.class, () -> load("{\"schema\":1," + text.substring(1)));
        for (int slot : new int[]{0, 54}) {
            reject(root -> root.getAsJsonObject("pages").getAsJsonObject("home")
                    .getAsJsonArray("groups").get(1).getAsJsonObject().getAsJsonArray("slots").add(slot));
        }
        reject(root -> root.getAsJsonObject("pages").getAsJsonObject("history").addProperty("columns",5));
        reject(root -> root.getAsJsonObject("labels").addProperty("email","x".repeat(65)));
        assertThrows(IllegalArgumentException.class, () -> load(" ".repeat(65537)));
        assertThrows(IllegalArgumentException.class, () -> load("[".repeat(512)));
    }
}

package br.com.pedrodalben.easyvip.fabric;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.ItemLore;

/** Non-confidential views only; sealed commerce pages keep their existing protocol. */
final class PhoneBridge {
    private static final String MENUS = "com.pedrodalben.bigminecraftaddons.phone.PhoneMenus";
    private static final Map<ServerPlayer, Display> DISPLAYS = new IdentityHashMap<>();
    private record Display(VipPage page, String id) {}
    private record Api(Method open, Method current, Method matches, Method dismiss) {}
    private PhoneBridge() {}

    /** Short cards use the phone's existing Previous/Next navigation without clipping lore. */
    static List<String> splitDescription(List<String> lines) {
        var result = new ArrayList<String>();
        var current = new StringBuilder();
        for (String line : lines) {
            if (line.length() > 240) throw new IllegalArgumentException("Phone description line is too long");
            int extra = line.length() + (current.isEmpty() ? 0 : 3);
            if (!current.isEmpty() && current.length() + extra > 110) {
                result.add(current.toString());
                current.setLength(0);
            }
            if (!current.isEmpty()) current.append(" • ");
            current.append(line);
        }
        if (!current.isEmpty() || result.isEmpty()) result.add(current.toString());
        return result;
    }

    private static String continuationLabel(String label) {
        int end = Math.min(label.length(), 75);
        if (end > 0 && Character.isHighSurrogate(label.charAt(end - 1))) end--;
        return label.substring(0, end) + " · continuação";
    }

    private static Api api() {
        if (!FabricLoader.getInstance().isModLoaded("bigminecraftaddons")) return null;
        try {
            var type = Class.forName(MENUS);
            return new Api(type.getMethod("openCards", ServerPlayer.class, String.class, List.class,
                    Map.class, BooleanSupplier.class), type.getMethod("currentSessionId", ServerPlayer.class),
                    type.getMethod("isCurrentSession", ServerPlayer.class, String.class),
                    type.getMethod("dismiss", ServerPlayer.class));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    static boolean open(VipPage page) {
        if (page.confidential || page.previews != 0 || page.timed) return false;
        var api = api();
        if (api == null) return false;
        var cards = new ArrayList<Map<String, String>>();
        var actions = new LinkedHashMap<String, Runnable>();
        for (int slot = 0; slot < page.items.getContainerSize(); slot++) {
            var stack = page.items.getItem(slot);
            if (stack.isEmpty()) continue;
            String id = "slot_" + slot;
            String label = ((page.highlights & (1L << slot)) == 0 ? "" : "★ ") + stack.getHoverName().getString();
            List<String> descriptions;
            try {
                descriptions = splitDescription(stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY)
                        .lines().stream().map(Component::getString).toList());
            } catch (IllegalArgumentException tooLong) {
                return false;
            }
            String icon = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            cards.add(Map.of("id", id, "label", label, "description", descriptions.getFirst(), "icon", icon));
            for (int part = 1; part < descriptions.size(); part++) {
                cards.add(Map.of("id", id + "_part_" + part, "label", continuationLabel(label),
                        "description", descriptions.get(part), "icon", icon));
            }
            String token = page.metadata.getString("vip_button_" + slot);
            if (!token.isEmpty()) actions.put(id, () -> page.acceptPhone(token));
        }
        try {
            var available = (BooleanSupplier) () -> page.session.valid() && !page.actions.expired();
            if (!Boolean.TRUE.equals(api.open().invoke(null, page.session.player, page.title, cards, actions, available))) {
                return false;
            }
            String id = (String) api.current().invoke(null, page.session.player);
            if (id != null) DISPLAYS.put(page.session.player, new Display(page, id));
            return true;
        } catch (IllegalAccessException | InvocationTargetException | LinkageError error) {
            // The addon may already have opened a page; never open another one over it.
            page.session.player.sendSystemMessage(Component.literal("Não foi possível abrir a Central VIP."));
            return true;
        }
    }

    static String current(ServerPlayer player) {
        var api = api();
        if (api == null) return null;
        try {
            return (String) api.current().invoke(null, player);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    static boolean same(ServerPlayer player, String expected) {
        return java.util.Objects.equals(expected, current(player));
    }

    static VipPage page(ServerPlayer player) {
        var display = DISPLAYS.get(player);
        if (display != null && same(player, display.id())) return display.page();
        DISPLAYS.remove(player);
        return null;
    }

    static void dismiss(ServerPlayer player) {
        var display = DISPLAYS.remove(player);
        var api = api();
        if (display == null || api == null || !same(player, display.id())) return;
        try {
            api.dismiss().invoke(null, player);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // A stale display is already unavailable.
        }
    }

    static void forget(ServerPlayer player) { DISPLAYS.remove(player); }
    static void clear() { DISPLAYS.clear(); }
}

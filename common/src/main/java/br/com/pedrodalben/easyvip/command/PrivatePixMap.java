package br.com.pedrodalben.easyvip.command;

import br.com.pedrodalben.easyvip.webstore.PixBitmap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import java.util.*;

final class PrivatePixMap {
    private record View(ServerPlayer player, int slot, String order, long until) {}
    private static final Map<UUID, View> OPEN = new HashMap<>();
    private static final MapId ID = new MapId(PixBitmap.MAP_ID);

    private PrivatePixMap() {}

    static boolean open(ServerPlayer player, String order, byte[] colors, long expires) {
        close(player, null);
        if (player.isCreative() || player.isSpectator() || !player.isAlive() || expires <= System.currentTimeMillis()
                || player.containerMenu != player.inventoryMenu) return false;
        int slot = player.getInventory().selected;
        ItemStack map = new ItemStack(Items.FILLED_MAP);
        map.set(DataComponents.MAP_ID, ID);
        OPEN.put(player.getUUID(), new View(player, slot, order, expires));
        // Only this connection receives the image and the two temporary slot views.
        render(player, colors);
        slot(player, slot, map);
        slot(player, 40, ItemStack.EMPTY);
        return true;
    }

    private static void slot(ServerPlayer player, int index, ItemStack stack) {
        player.connection.send(new ClientboundContainerSetSlotPacket(-2, 0, index, stack));
    }

    private static void render(ServerPlayer player, byte[] colors) {
        player.connection.send(new ClientboundMapItemDataPacket(ID, (byte) 0, true, List.of(),
            new MapItemSavedData.MapPatch(0, 0, 128, 128, colors)));
    }

    static void close(ServerPlayer player, String order) {
        View view = OPEN.get(player.getUUID());
        if (view == null || view.player != player || order != null && !order.equals(view.order)) return;
        OPEN.remove(player.getUUID());
        if (player.connection == null || player.hasDisconnected()) return;
        render(player, new byte[16384]);
        slot(player, view.slot, player.getInventory().getItem(view.slot));
        slot(player, 40, player.getOffhandItem());
    }

    static void tick() {
        if (OPEN.isEmpty()) return;
        for (var view : List.copyOf(OPEN.values())) {
            var p = view.player;
            if (p.hasDisconnected() || !p.isAlive() || p.isRemoved() || p.isCreative() || p.isSpectator()
                    || p.getInventory().selected != view.slot || p.containerMenu != p.inventoryMenu
                    || System.currentTimeMillis() >= view.until || p.isShiftKeyDown()) close(p, null);
        }
    }

    static void clear() {
        for (var view : List.copyOf(OPEN.values())) close(view.player, null);
    }
}

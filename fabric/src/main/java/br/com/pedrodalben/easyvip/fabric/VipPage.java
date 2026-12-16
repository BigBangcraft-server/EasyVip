package br.com.pedrodalben.easyvip.fabric;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;

/** Each view owns its action table. Private pages have only blank slots on the wire. */
final class VipPage implements ExtendedScreenHandlerFactory<CompoundTag> {
    final VipCentral session;
    final String page, title;
    final SimpleContainer items = new SimpleContainer(54);
    final Map<Integer,Runnable> actions = new HashMap<>();
    final CompoundTag metadata = new CompoundTag();
    final JsonObject view = new JsonObject();
    final JsonObject cards = new JsonObject();
    final String action = UUID.randomUUID().toString();
    final boolean confidential;
    String contact = "";
    long highlights, previews, refreshAt;
    Runnable refresh;
    int back = -1;
    boolean pagination;

    VipPage(VipCentral session, String page, String title, Runnable previous, boolean confidential) {
        this.session = session;
        this.page = page;
        this.title = title;
        this.confidential = confidential;
        view.addProperty("action",action);
        view.add("cards", cards);
        if (previous != null) {
            back = 53;
            add(back, Items.ARROW, "Voltar", previous);
        }
    }

    void add(int slot, Item icon, String name, Runnable run, String... lore) {
        if (run != null) actions.put(slot, run);
        if (confidential) {
            JsonObject card = new JsonObject();
            card.addProperty("name", name);
            card.addProperty("icon", BuiltInRegistries.ITEM.getKey(icon).toString());
            JsonArray lines = new JsonArray();
            for (String line : lore) lines.add(line);
            card.add("lines", lines);
            cards.add(String.valueOf(slot),card);
            return;
        }
        ItemStack stack = new ItemStack(icon);
        stack.set(DataComponents.CUSTOM_NAME,Component.literal(name));
        stack.set(DataComponents.LORE,new ItemLore(Arrays.stream(lore).map(s -> (Component)Component.literal(s)).toList()));
        items.setItem(slot,stack);
    }

    void highlight(int slot) { highlights |= 1L << slot; }
    void preview(int slot, ItemStack stack) {
        previews |= 1L << slot;
        items.setItem(slot,stack.copy());
    }
    void decorate(int slot,int color,long deadline) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("bma_accent", color);
        if (deadline > 0) tag.putLong("bma_deadline_ms",deadline);
        items.getItem(slot).set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
    }
    void paginate(int number, Runnable prev, Runnable next) {
        pagination = true;
        add(47,Items.ARROW,"Anterior",prev);
        add(49,Items.PAPER,"Página "+number,null);
        add(51,Items.ARROW,"Próximo",next);
    }

    void open() {
        if (confidential) {
            session.work(() -> session.shop.protect(session.challenge,view), ticket -> {
                metadata.putString("vip_ticket",ticket);
                show();
            });
        } else show();
    }

    private void show() {
        if (session.valid()) session.player.openMenu(this);
    }

    @Override public Component getDisplayName() { return Component.literal(title); }
    @Override public CompoundTag getScreenOpeningData(ServerPlayer player) {
        metadata.putString("page","easyvip:"+page);
        metadata.putInt("back",back);
        metadata.putInt("close",-1);
        metadata.putInt("rows",6);
        metadata.putBoolean("pagination",pagination);
        metadata.putLong("server_time",System.currentTimeMillis());
        metadata.putLong("highlighted",highlights);
        metadata.putLong("vip_items",previews);
        long mask=0;
        for (int slot : actions.keySet()) mask |= 1L<<slot;
        metadata.putLong("primary",mask);
        return metadata;
    }
    @Override public AbstractContainerMenu createMenu(int id,Inventory inventory,Player owner) {
        return new Panel(id, inventory, this);
    }
    static MenuType<?> type() {
        return BuiltInRegistries.MENU.getOptional(ResourceLocation.fromNamespaceAndPath("bigminecraftaddons","service_v1")).orElse(null);
    }
    static final class Panel extends ChestMenu {
        final VipPage page;
        final long opened = System.currentTimeMillis();
        boolean consumed;
        Panel(int id,Inventory inventory,VipPage page) {
            super(Objects.requireNonNull(type()), id, inventory, page.items, 6);
            this.page = page;
        }
        @Override public boolean stillValid(Player player) { return player == page.session.player && page.session.valid(); }
        @Override public ItemStack quickMoveStack(Player player,int index) { return ItemStack.EMPTY; }
        @Override public void clicked(int slot,int button,ClickType type,Player player) {
            if (!page.confidential && type == ClickType.PICKUP && button == 0 && player == page.session.player)
                run(slot);
        }
        void run(int slot) {
            var s = page.session;
            if (consumed || s.player.containerMenu != this || !stillValid(s.player) || !page.actions.containsKey(slot)) return;
            consumed = true;
            if (System.currentTimeMillis() - opened > (page.confidential ? 180_000L : 600_000L)) {
                s.error("Tela expirada. Consulte os dados novamente.");
                return;
            }
            try {
                page.actions.get(slot).run();
            } catch (RuntimeException | LinkageError error) {
                s.error("Ação indisponível. Confira o estado antes de repetir.");
            }
        }
    }
}

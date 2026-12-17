package br.com.pedrodalben.easyvip.fabric;

import br.com.pedrodalben.easyvip.webstore.CentralActions;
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
    final CentralActions<ServerPlayer> actions;
    final CompoundTag metadata = new CompoundTag();
    final JsonObject view = new JsonObject();
    final JsonObject cards = new JsonObject();
    final String action = UUID.randomUUID().toString();
    final boolean confidential;
    long primary, highlights, previews, refreshAt;
    Runnable refresh;
    int back = -1;
    boolean pagination;
    boolean timed;

    VipPage(VipCentral session, String page, String title, Runnable previous, boolean confidential) {
        this.session = session;
        this.page = page;
        this.title = session.menus.caption(page, title);
        String layout = session.menus.layout(page);
        metadata.putString("vip_layout", layout);
        if (confidential) {
            // The store seals this binding together with the cards, buttons and payment data.
            String source = "easyvip:" + page + "\n" + this.title + "\n" + layout;
            view.addProperty("layout_sha256", com.google.common.hash.Hashing.sha256()
                    .hashString(source, java.nio.charset.StandardCharsets.UTF_8).toString());
        }
        this.confidential = confidential;
        this.actions = new CentralActions<>(session.player, confidential);
        view.addProperty("action",action);
        view.add("cards", cards);
        if (previous != null) {
            back = 53;
            add(back, Items.ARROW, session.menus.label("back"), previous);
        }
    }

    void configured(int slot, String key, Runnable run) {
        var card = session.menus.card(key);
        add(slot, BuiltInRegistries.ITEM.get(ResourceLocation.parse(card.icon())), card.name(), run,
                card.lines().toArray(String[]::new));
    }

    void add(int slot, Item icon, String name, Runnable run, String... lore) {
        if (slot < 0 || slot >= 54 || (primary & (1L << slot)) != 0) throw new IllegalArgumentException();
        String token = run == null ? null : actions.bind(false, ignored -> run.run());
        if (token != null) primary |= 1L << slot;
        if (confidential) {
            JsonObject card = new JsonObject();
            if (token != null) card.addProperty("button", token);
            card.addProperty("name", name);
            card.addProperty("icon", BuiltInRegistries.ITEM.getKey(icon).toString());
            JsonArray lines = new JsonArray();
            for (String line : lore) lines.add(line);
            card.add("lines", lines);
            cards.add(String.valueOf(slot),card);
            return;
        }
        if (token != null) metadata.putString("vip_button_" + slot, token);
        ItemStack stack = new ItemStack(icon);
        stack.set(DataComponents.CUSTOM_NAME,Component.literal(name));
        stack.set(DataComponents.LORE,new ItemLore(Arrays.stream(lore).map(s -> (Component)Component.literal(s)).toList()));
        items.setItem(slot,stack);
    }

    void contactButton(int slot, String label, java.util.function.Consumer<String> receive) {
        if (!confidential || view.has("input")) throw new IllegalStateException();
        add(slot, Items.ARROW, label, null);
        view.addProperty("input", true);
        view.addProperty("input_slot", slot);
        cards.getAsJsonObject(String.valueOf(slot)).addProperty("button", actions.bind(true, receive));
        primary |= 1L << slot;
    }

    void highlight(int slot) { highlights |= 1L << slot; }
    void preview(int slot, ItemStack stack) {
        previews |= 1L << slot;
        items.setItem(slot,stack.copy());
    }
    void decorate(int slot,int color,long deadline) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("bma_accent", color);
        if (deadline > 0) { tag.putLong("bma_deadline_ms",deadline); timed = true; }
        items.getItem(slot).set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
    }
    void paginate(int number, Runnable prev, Runnable next) {
        pagination = true;
        add(47,Items.ARROW,session.menus.label("previous"),prev);
        add(49,Items.PAPER,"Página "+number,null);
        add(51,Items.ARROW,session.menus.label("next"),next);
    }

    void open() {
        if (confidential) {
            // Seal the navigation targets too. Back/Esc and pagination must never select another card.
            view.addProperty("back", back);
            view.addProperty("pagination", pagination);
            session.work(() -> session.shop.protect(session.challenge,view), ticket -> {
                metadata.putString("vip_ticket",ticket);
                show();
            });
        } else show();
    }

    private void show() {
        if (!session.valid()) return;
        if (PhoneBridge.open(this)) return;
        PhoneBridge.forget(session.player);
        session.player.openMenu(this);
    }

    void acceptPhone(String token) {
        if (!session.valid()) return;
        Runnable task = actions.take(session.player, token);
        if (task == null) return;
        try { task.run(); }
        catch (RuntimeException | LinkageError error) {
            session.error("Ação indisponível. Confira o estado antes de repetir.");
        }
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
        if (!confidential) metadata.putLong("primary",primary);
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
        Panel(int id,Inventory inventory,VipPage page) {
            super(Objects.requireNonNull(type()), id, inventory, page.items, 6);
            this.page = page;
        }
        @Override public boolean stillValid(Player player) {
            return player == page.session.player && !page.actions.expired() && page.session.valid();
        }
        @Override public ItemStack quickMoveStack(Player player,int index) { return ItemStack.EMPTY; }
        @Override public void clicked(int slot,int button,ClickType type,Player player) {
            // Display only. Vanilla inventory clicks never trigger a VIP action.
        }

        void accept(ServerPlayer sender, String message) {
            if (sender.containerMenu != this || !stillValid(sender)) return;
            Runnable action = page.actions.take(sender, message);
            if (action == null) return;
            try {
                action.run();
            } catch (RuntimeException | LinkageError error) {
                page.session.error("Ação indisponível. Confira o estado antes de repetir.");
            }
        }
    }
}

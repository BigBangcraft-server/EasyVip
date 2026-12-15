package br.com.pedrodalben.easyvip.command;

import br.com.pedrodalben.easyvip.platform.PermissionBridge;
import br.com.pedrodalben.easyvip.action.ActionExecutor;
import br.com.pedrodalben.easyvip.util.CommandAllowlist;
import br.com.pedrodalben.easyvip.webstore.PaidVipActivation;
import br.com.pedrodalben.easyvip.webstore.ShopService;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;

import static br.com.pedrodalben.easyvip.webstore.ShopMessages.message;
import br.com.pedrodalben.easyvip.service.KeyService;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

public final class ShopCommands {
    private ShopCommands() {}

    public static void clearMaps() { PrivatePixMap.clear(); }
    public static void tickMaps() { PrivatePixMap.tick(); }
    public static void hideMap(ServerPlayer player) { PrivatePixMap.close(player, null); }


    public static String authentication(ServerPlayer player) {
        if (player == null || player.connection == null || player.getServer() == null) return null;
        try {
            Class<?> manager = Class.forName("com.easylogin.auth.AuthManager");
            Object instance = manager.getField("INSTANCE").get(null);
            return instance != null && Boolean.TRUE.equals(manager.getMethod("isAuthenticated", ServerPlayer.class).invoke(instance, player)) ? "easylogin" : null;
        } catch (ClassNotFoundException absent) {
            return player.getServer().usesAuthentication() ? "official" : null;
        } catch (ReflectiveOperationException error) { return null; }
    }

    public static int execute(ServerPlayer player, String... args) {
        return ShopService.command(audience(player), args) ? 1 : 0;
    }

    public static void observe(ServerPlayer player) {
        if (authentication(player) == null) return;
        ShopService.observe(audience(player));
        PaidVipActivation.deliver(player);
    }

    public static boolean captureChat(ServerPlayer player, String input) {
        Runnable reply = ShopService.chatEmail(player.getUUID(), input);
        if (reply == null) return false;
        var server = player.getServer();
        if (server != null) server.execute(() -> {
            if (server.getPlayerList().getPlayer(player.getUUID()) == player && authentication(player) != null) reply.run();
        });
        return true;
    }

    private static Component text(String value) {
        return Component.literal(value.replaceAll("(?i)&([0-9a-fk-or])", "§$1"));
    }

    private static ShopService.Audience audience(ServerPlayer player) {
        String auth = authentication(player);
        UUID uuid = player.getUUID(); String name = player.getGameProfile().getName();
        return new ShopService.Audience() {
            public UUID uuid() { return uuid; }
            public String name() { return name; }
            public String authMethod() { return auth; }
            private void onPlayer(Runnable task) {
                var server = player.getServer();
                if (server == null) return;
                server.execute(() -> {
                    if (server.getPlayerList().getPlayer(uuid) != player || auth != null && authentication(player) == null) return;
                    task.run();
                });
            }
            public void closeMap(String order) { onPlayer(() -> PrivatePixMap.close(player, order)); }
            public void map(String order, byte[] colors, long expires, String info) {
                onPlayer(() -> {
                    if (PrivatePixMap.open(player, order, colors, expires)) {
                        send(info, "run", br.com.pedrodalben.easyvip.config.EasyVipConfig.webstore.shopCommand("fecharpix"));
                    } else {
                        send(message("pix_display_failed"), "run", br.com.pedrodalben.easyvip.config.EasyVipConfig.webstore.shopCommand("compras"));
                    }
                });
            }
            public void send(String text, String action, String value) {
                onPlayer(() -> {
                    var message = text(message("prefix") + text).copy();
                    if (action != null) {
                        ClickEvent.Action click = switch (action) {
                            case "open" -> ClickEvent.Action.OPEN_URL;
                            case "copy" -> ClickEvent.Action.COPY_TO_CLIPBOARD;
                            case "suggest" -> ClickEvent.Action.SUGGEST_COMMAND;
                            default -> ClickEvent.Action.RUN_COMMAND;
                        };
                        message.withStyle(style -> style.withClickEvent(new ClickEvent(click, value)).withUnderlined(true));
                    }
                    player.sendSystemMessage(message);
                });
            }
            public void openMenu(String command, Runnable fallback) {
                onPlayer(() -> {
                    var server = player.getServer();
                    String normalized = CommandAllowlist.normalize(command.replace("%player%", name));
                    if (normalized == null || !ActionExecutor.isCommandAllowed(normalized)) {
                        fallback.run();
                        return;
                    }
                    try {
                        int result = server.getCommands().getDispatcher().execute(normalized,
                                server.createCommandSourceStack().withSuppressedOutput());
                        if (result <= 0) fallback.run();
                    } catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) {
                        fallback.run();
                    }
                });
            }
            public boolean showMenu(String title, List<ShopService.MenuButton> buttons) {
                onPlayer(() -> {
                    SimpleContainer display = new SimpleContainer(27);
                    for (var button : buttons) {
                        ResourceLocation icon = ResourceLocation.tryParse(button.icon());
                        var item = icon != null && BuiltInRegistries.ITEM.containsKey(icon)
                                ? BuiltInRegistries.ITEM.get(icon) : Items.PAPER;
                        ItemStack stack = new ItemStack(item == Items.AIR ? Items.PAPER : item);
                        stack.set(DataComponents.CUSTOM_NAME, text(button.label()));
                        stack.set(DataComponents.LORE, new ItemLore(button.lore().stream().map(ShopCommands::text).toList()));
                        display.setItem(button.slot(), stack);
                    }
                    player.openMenu(new SimpleMenuProvider((id, inventory, who) ->
                            new ChestMenu(MenuType.GENERIC_9x3, id, inventory, display, 3) {
                                @Override public boolean stillValid(Player viewer) { return viewer == player; }
                                @Override public ItemStack quickMoveStack(Player viewer, int slot) { return ItemStack.EMPTY; }
                                @Override public void clicked(int slot, int button, ClickType type, Player viewer) {
                                    if (viewer != player || type != ClickType.PICKUP || button != 0
                                            || !PermissionBridge.hasPermission(player, "easyvip.use")) return;
                                    for (var entry : buttons) {
                                        if (entry.slot() == slot && entry.arguments().length > 0) {
                                            player.closeContainer();
                                            ShopCommands.execute(player, entry.arguments());
                                            return;
                                        }
                                    }
                                }
                            }, text(title)));
                });
                return true;
            }
            public void activate(String code) {
                onPlayer(() -> {
                    if (authentication(player) == null) return;
                    KeyService.redeemKeyAsync(player, code, false).whenComplete((value, error) -> onPlayer(() -> {
                        var result = error == null ? value : KeyService.RedeemResult.ERROR;
                        String feedback = switch (result) {
                            case CONFIRMATION_REQUIRED -> message("activation_confirm", "command", "/easyvip confirm");
                            case SUCCESS -> message("activation_success");
                            default -> message("activation_failed", "result", message("activation." + result.name().toLowerCase(java.util.Locale.ROOT)));
                        };
                        player.sendSystemMessage(text(message("prefix") + feedback));
                    }));
                });
            }
        };
    }
}

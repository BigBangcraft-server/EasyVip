package br.com.pedrodalben.easyvip.fabric;

import br.com.pedrodalben.easyvip.EasyVipModLifecycle;
import br.com.pedrodalben.easyvip.action.ActionExecutor;
import br.com.pedrodalben.easyvip.command.EasyVipCommands;
import br.com.pedrodalben.easyvip.command.ShopCommands;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResultHolder;

public final class EasyVipFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        ActionExecutor.setPlatform(new FabricPlatformBridge());
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                { EasyVipCommands.register(dispatcher); VipCentral.commands(dispatcher); });

        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> ShopCommands.tickMaps());
        ServerLifecycleEvents.SERVER_STARTED.register(VipCentral::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> VipCentral.stop());
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> VipCentral.quit(handler.getPlayer()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 10 != 0) return;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.containerMenu instanceof VipPage.Panel panel && !panel.page.actions.consumed() &&
                        panel.page.refresh != null && panel.page.refreshAt <= System.currentTimeMillis() && panel.stillValid(p)) {
                    panel.page.refreshAt = Long.MAX_VALUE;
                    try { panel.page.refresh.run(); }
                    catch (RuntimeException | LinkageError ignored) { p.closeContainer(); }
                }
            }
        });
        ServerLifecycleEvents.SERVER_STARTING.register(EasyVipModLifecycle::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> EasyVipModLifecycle.stop());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> EasyVipModLifecycle.join(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> EasyVipModLifecycle.quit(handler.getPlayer()));

        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) ->
                !ShopCommands.captureChat(sender, message.signedContent()));

        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer serverPlayer && EasyVipModLifecycle.usePhysicalKey(serverPlayer, stack)) {
                return InteractionResultHolder.success(stack);
            }
            return InteractionResultHolder.pass(stack);
        });
    }
}

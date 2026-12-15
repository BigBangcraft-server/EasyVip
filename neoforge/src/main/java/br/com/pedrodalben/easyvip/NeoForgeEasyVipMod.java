package br.com.pedrodalben.easyvip;

import br.com.pedrodalben.easyvip.action.ActionExecutor;
import br.com.pedrodalben.easyvip.command.EasyVipCommands;
import br.com.pedrodalben.easyvip.command.ShopCommands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

@Mod("easyvip")
public final class NeoForgeEasyVipMod {
    public NeoForgeEasyVipMod() {
        ActionExecutor.setPlatform(new NeoForgePlatformBridge());
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void pixTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) { ShopCommands.tickMaps(); }

    @SubscribeEvent
    public void registerCommands(RegisterCommandsEvent event) {
        EasyVipCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void start(ServerStartingEvent event) {
        EasyVipModLifecycle.start(event.getServer());
    }

    @SubscribeEvent
    public void stop(ServerStoppingEvent event) {
        EasyVipModLifecycle.stop();
    }

    @SubscribeEvent
    public void join(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) EasyVipModLifecycle.join(player);
    }

    @SubscribeEvent
    public void quit(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) EasyVipModLifecycle.quit(player);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void chat(ServerChatEvent event) {
        if (ShopCommands.captureChat(event.getPlayer(), event.getRawText())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void useKey(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer player && EasyVipModLifecycle.usePhysicalKey(player, event.getItemStack())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }
}

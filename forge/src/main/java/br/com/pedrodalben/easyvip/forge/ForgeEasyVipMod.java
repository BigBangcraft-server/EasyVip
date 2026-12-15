package br.com.pedrodalben.easyvip.forge;

import br.com.pedrodalben.easyvip.EasyVipModLifecycle;
import br.com.pedrodalben.easyvip.platform.PlatformBridge;
import br.com.pedrodalben.easyvip.platform.PermissionBridge;
import br.com.pedrodalben.easyvip.action.ActionExecutor;
import br.com.pedrodalben.easyvip.command.EasyVipCommands;
import br.com.pedrodalben.easyvip.command.ShopCommands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;

@Mod("easyvip")
public final class ForgeEasyVipMod {
    public ForgeEasyVipMod() {
        ActionExecutor.setPlatform(new PlatformBridge() {
            public boolean hasPermission(ServerPlayer player, String permission) {
                return PermissionBridge.hasPermission(player, permission);
            }
            public void setPermissionFlagInternal(ServerPlayer player, String permission, boolean active) {
                PermissionBridge.setPermission(player, permission, active);
            }
            public void fireCustomEventHook(ServerPlayer player, String hook, java.util.Map<String, String> context) {}
        });
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void pixTick(net.minecraftforge.event.TickEvent.ServerTickEvent.Post event) { ShopCommands.tickMaps(); }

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

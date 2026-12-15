package br.com.pedrodalben.easyvip;

import br.com.pedrodalben.easyvip.action.ActionExecutor;
import br.com.pedrodalben.easyvip.command.ShopCommands;
import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import br.com.pedrodalben.easyvip.model.KeyRecord;
import br.com.pedrodalben.easyvip.persistence.PersistenceManager;
import br.com.pedrodalben.easyvip.service.ExpirationService;
import br.com.pedrodalben.easyvip.service.KeyService;
import br.com.pedrodalben.easyvip.service.PackageService;
import br.com.pedrodalben.easyvip.service.VipService;
import br.com.pedrodalben.easyvip.webstore.ShopService;
import br.com.pedrodalben.easyvip.webstore.WebStoreFulfillmentService;
import br.com.pedrodalben.easyvip.webstore.WebStoreSyncService;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public final class EasyVipModLifecycle {
    private EasyVipModLifecycle() {}

    public static void start(MinecraftServer server) {
        Path configDir = server.getServerDirectory().resolve("config").resolve("easyvip");
        try {
            EasyVipConfig.initialize(configDir);
            EasyVipConfig.loadAll();
            PersistenceManager.initialize(configDir);
            WebStoreSyncService.init(configDir);
            ShopService.recoverRewards();
            ExpirationService.start(server);
            WebStoreFulfillmentService.start(configDir);
            ShopService.start(() -> server.execute(() ->
                    server.getPlayerList().getPlayers().forEach(ShopCommands::observe)));
        } catch (IOException error) {
            throw new IllegalStateException("Failed to initialize EasyVip configuration", error);
        }
    }

    public static void stop() {
        ShopCommands.clearMaps();
        ShopService.stop();
        WebStoreFulfillmentService.stop();
        ExpirationService.stop();
        PersistenceManager.shutdown();
    }

    public static void join(ServerPlayer player) {
        PackageService.cleanupExpiredPendingVariants(player.getUUID());
        PackageService.notifyPendingVariantsOnLogin(player);
        VipService.handlePlayerJoin(player);

        if (EasyVipConfig.webstore.syncOnLogin || EasyVipConfig.webstore.syncOnJoin) {
            WebStoreSyncService.syncPlayer(player.getUUID(), player.getGameProfile().getName(), player.getIpAddress());
        }
    }

    public static void quit(ServerPlayer player) {
        ShopCommands.hideMap(player);
        ShopService.forget(player.getUUID());
    }

    public static boolean usePhysicalKey(ServerPlayer player, ItemStack stack) {
        if (!KeyService.isPhysicalKeyItem(stack)) return false;
        String code = stack.get(DataComponents.CUSTOM_DATA).copyTag().getString("easyvip_key").trim();
        if (code.isEmpty()) return false;
        var result = KeyService.redeemPhysicalKey(player, code, KeyService.getPhysicalKeyInstanceId(stack));
        if (result == KeyService.RedeemResult.SUCCESS) {
            stack.shrink(1);
            player.sendSystemMessage(Component.literal("§7[§eEasyVip§7] §aChave usada com sucesso."));
        } else {
            sendRedeemFeedback(player, result, code);
        }
        return true;
    }

    private static void sendRedeemFeedback(ServerPlayer player, KeyService.RedeemResult result, String key) {
        String msg;
        switch (result) {
            case INVALID_KEY:
                msg = EasyVipConfig.messages.prefix + EasyVipConfig.messages.invalidKey;
                break;
            case EXPIRED:
                msg = EasyVipConfig.messages.prefix + EasyVipConfig.messages.keyExpired;
                break;
            case NO_USES_LEFT:
                msg = EasyVipConfig.messages.prefix + EasyVipConfig.messages.keyNoUsesLeft;
                break;
            case ON_COOLDOWN:
                msg = EasyVipConfig.messages.prefix + "&cAguarde um momento antes de usar outra chave.";
                break;
            case ALREADY_USED:
                msg = EasyVipConfig.messages.prefix + EasyVipConfig.messages.keyAlreadyUsed;
                break;
            case BOUND_TO_OTHER:
                msg = EasyVipConfig.messages.prefix + EasyVipConfig.messages.keyBoundToOtherPlayer;
                break;
            case CONFIRMATION_REQUIRED: {
                KeyRecord rec = PersistenceManager.getKey(key.trim().toUpperCase());
                if (rec == null) rec = PersistenceManager.getKey(key.trim());

                String tierDisplay = "";
                String duration = "";
                if (rec != null) {
                    if (rec.getType().equalsIgnoreCase("vip")) {
                        var tierDef = EasyVipConfig.tiers.list.get(rec.getTierId());
                        tierDisplay = tierDef != null ? tierDef.displayName : rec.getTierId();
                        duration = rec.getDuration();
                    } else {
                        var rkDef = EasyVipConfig.rewardKeys.list.get(rec.getRewardKeyId());
                        tierDisplay = rkDef != null ? rkDef.displayName : rec.getRewardKeyId();
                        duration = "recompensa";
                    }
                }

                Map<String, String> context = new HashMap<>();
                context.put("tier_display", tierDisplay);
                context.put("duration", duration);
                msg = ActionExecutor.resolvePlaceholders(EasyVipConfig.messages.prefix + EasyVipConfig.messages.keyConfirmRequired, context);
                player.sendSystemMessage(Component.literal(msg));
                return;
            }
            default:
                msg = EasyVipConfig.messages.prefix + "&cErro ao processar chave.";
                break;
        }

        player.sendSystemMessage(Component.literal(ActionExecutor.resolvePlaceholders(msg, new HashMap<>())));
    }
}

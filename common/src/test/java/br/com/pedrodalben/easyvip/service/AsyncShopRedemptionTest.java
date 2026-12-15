package br.com.pedrodalben.easyvip.service;

import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import br.com.pedrodalben.easyvip.model.KeyRecord;
import br.com.pedrodalben.easyvip.persistence.*;
import br.com.pedrodalben.easyvip.webstore.ShopLedger;
import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AsyncShopRedemptionTest {
    @BeforeAll static void bootstrapMinecraft() {
        net.minecraft.SharedConstants.tryDetectVersion();
        try (var flags = mockStatic(net.neoforged.neoforge.common.util.flag.FeatureFlagLoader.class)) {
            net.minecraft.server.Bootstrap.bootStrap();
        }
    }

    @Test void commitsPaidVipOffThreadAndAppliesNativeEffectsOnTheServerThread() throws Exception {
        verifyRedemption(true);
    }

    @Test void refusesUnverifiedOfflineSessionWithoutConsumingThePaidCode() throws Exception {
        verifyRedemption(false);
    }

    private void verifyRedemption(boolean authenticated) throws Exception {
        var sqlMode = PersistenceManager.class.getDeclaredField("sqlMode"); sqlMode.setAccessible(true);
        boolean originalSql = sqlMode.getBoolean(null), originalConfirm = EasyVipConfig.common.confirmBeforeUse;
        String tierId = "async-shop-test";
        var previousTier = EasyVipConfig.tiers.list.get(tierId);
        SqlDatabaseManager.initialize("jdbc:h2:mem:async_shop_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "", "");
        try {
            sqlMode.setBoolean(null, true); EasyVipConfig.common.confirmBeforeUse = false;
            var tier = new EasyVipConfig.VipTierDefinition(); tier.id = tierId; tier.priority = 10; EasyVipConfig.tiers.list.put(tierId, tier);
            UUID uuid = UUID.randomUUID(); String code = "ASYNC-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
            String line = UUID.randomUUID().toString();
            var record = new KeyRecord(); record.setCode(code); record.setType("vip"); record.setTierId(tierId); record.setDuration("30d"); record.setMaxUses(1); record.setBoundPlayerUuid(uuid);
            SqlDatabaseManager.withConnection(conn -> { SqlDatabaseManager.insertKeyRecord(conn, record); ShopLedger.register(conn, line, code, uuid.toString(), "BBS-ASYNC"); return null; });
            JsonObject item = new JsonObject(); item.addProperty("line_item_id", line); item.addProperty("code_ready", true); item.addProperty("status", "ready");
            JsonArray items = new JsonArray(); items.add(item); JsonObject purchase = new JsonObject(); purchase.add("items", items); purchase.addProperty("minecraft_uuid", uuid.toString()); purchase.addProperty("status", "paid"); purchase.addProperty("email_sent", true); purchase.addProperty("request_id", UUID.randomUUID().toString()); ShopLedger.update(purchase);
            var player = mock(ServerPlayer.class); var server = mock(MinecraftServer.class); var level = mock(ServerLevel.class); var players = mock(PlayerList.class);
            player.connection = mock(ServerGamePacketListenerImpl.class);
            when(player.getUUID()).thenReturn(uuid); when(player.getGameProfile()).thenReturn(new GameProfile(uuid, "SyntheticPlayer")); when(player.getServer()).thenReturn(server); when(player.level()).thenReturn(level); when(level.dimension()).thenReturn(Level.OVERWORLD);
            when(server.usesAuthentication()).thenReturn(authenticated); when(server.getPlayerList()).thenReturn(players); when(players.getPlayer(uuid)).thenReturn(player);
            var callbacks = new LinkedBlockingQueue<Runnable>();
            doAnswer(invocation -> { callbacks.add(invocation.getArgument(0, Runnable.class)); return null; }).when(server).execute(any(Runnable.class));
            try (var nativeEffects = mockStatic(VipService.class)) {
                var result = KeyService.redeemKeyAsync(player, code, true).toCompletableFuture();
                Runnable callback = callbacks.poll(5, TimeUnit.SECONDS); assertNotNull(callback); callback.run();
                assertEquals(authenticated ? KeyService.RedeemResult.SUCCESS : KeyService.RedeemResult.ERROR, result.get(5, TimeUnit.SECONDS));
                assertEquals(authenticated ? 1 : 0, SqlDatabaseManager.getKey(code).getUsedCount());
                if (authenticated) nativeEffects.verify(() -> VipService.handlePlayerJoin(player));
                else nativeEffects.verifyNoInteractions();
            }
        } finally {
            sqlMode.setBoolean(null, originalSql); EasyVipConfig.common.confirmBeforeUse = originalConfirm;
            if (previousTier == null) EasyVipConfig.tiers.list.remove(tierId); else EasyVipConfig.tiers.list.put(tierId, previousTier);
            SqlDatabaseManager.shutdown();
        }
    }
}

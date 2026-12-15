package br.com.pedrodalben.easyvip.webstore;

import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import br.com.pedrodalben.easyvip.model.PlayerVipRecord;
import br.com.pedrodalben.easyvip.persistence.PersistenceManager;
import br.com.pedrodalben.easyvip.persistence.SqlDatabaseManager;
import br.com.pedrodalben.easyvip.service.VipService;
import br.com.pedrodalben.easyvip.command.ShopCommands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;

import static br.com.pedrodalben.easyvip.webstore.ShopMessages.message;

/** A paid activation has one dispatch attempt, even across reconnects or restarts. */
public final class PaidVipActivation {
    private record Delivery(String id, String tier, long duration, long activatedAt, long expiresAt) {}
    private enum Result { DEFERRED, SENT, REVIEW, NOT_CLAIMED }
    private static final Set<UUID> ACTIVE = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> NOTIFIED = ConcurrentHashMap.newKeySet();

    private PaidVipActivation() {}

    static void createTable(Connection conn) throws SQLException {
        try (var statement = conn.createStatement()) {
            statement.execute("""
                CREATE TABLE IF NOT EXISTS easyvip_paid_vip_activations (
                    line_item_id VARCHAR(36) PRIMARY KEY,
                    server_id VARCHAR(255) NOT NULL,
                    player_uuid VARCHAR(36) NOT NULL,
                    tier_id VARCHAR(64) NOT NULL,
                    duration_ms BIGINT NOT NULL,
                    activated_at BIGINT NOT NULL,
                    expires_at BIGINT NOT NULL,
                    state VARCHAR(16) NOT NULL DEFAULT 'pending'
                )
                """);
        }
    }

    static void enqueue(Connection conn, String lineId, UUID player, PlayerVipRecord vip, long duration, long now)
            throws SQLException {
        try (var insert = conn.prepareStatement("""
                INSERT INTO easyvip_paid_vip_activations
                    (line_item_id, server_id, player_uuid, tier_id, duration_ms, activated_at, expires_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            insert.setString(1, lineId);
            insert.setString(2, EasyVipConfig.fulfillment.serverId);
            insert.setString(3, player.toString());
            insert.setString(4, vip.getTierId());
            insert.setLong(5, duration);
            insert.setLong(6, now);
            insert.setLong(7, vip.getExpiryTime());
            insert.executeUpdate();
        }
    }

    private static Delivery next(UUID uuid) {
        return SqlDatabaseManager.withConnection(conn -> {
            try (var select = conn.prepareStatement("""
                    SELECT line_item_id, tier_id, duration_ms, activated_at, expires_at
                    FROM easyvip_paid_vip_activations
                    WHERE player_uuid=? AND server_id=? AND state='pending'
                    ORDER BY activated_at, line_item_id LIMIT 1
                    """)) {
                select.setString(1, uuid.toString());
                select.setString(2, EasyVipConfig.fulfillment.serverId);
                try (var row = select.executeQuery()) {
                    return row.next() ? new Delivery(row.getString(1), row.getString(2), row.getLong(3), row.getLong(4), row.getLong(5)) : null;
                }
            }
        });
    }

    static boolean transition(String lineId, String previous, String state) {
        return SqlDatabaseManager.withConnection(conn -> transition(conn, lineId, previous, state));
    }

    static boolean transition(Connection conn, String lineId, String previous, String state) throws SQLException {
        try (var change = conn.prepareStatement("""
                UPDATE easyvip_paid_vip_activations SET state=? WHERE line_item_id=? AND server_id=? AND state=?
                """)) {
            change.setString(1, state);
            change.setString(2, lineId);
            change.setString(3, EasyVipConfig.fulfillment.serverId);
            change.setString(4, previous);
            return change.executeUpdate() == 1;
        }
    }

    static int recoverUncertain() {
        return SqlDatabaseManager.withConnection(conn -> {
            try (var update = conn.prepareStatement(
                    "UPDATE easyvip_paid_vip_activations SET state='review' WHERE server_id=? AND state='dispatching'")) {
                update.setString(1, EasyVipConfig.fulfillment.serverId);
                return update.executeUpdate();
            }
        });
    }

    static boolean exists(String lineId) {
        return SqlDatabaseManager.withConnection(conn -> {
            try (var select = conn.prepareStatement(
                    "SELECT 1 FROM easyvip_paid_vip_activations WHERE line_item_id=? AND server_id=?")) {
                select.setString(1, lineId);
                select.setString(2, EasyVipConfig.fulfillment.serverId);
                try (var row = select.executeQuery()) { return row.next(); }
            }
        });
    }

    public static void forget(UUID uuid) { NOTIFIED.remove(uuid); }

    public static void deliver(ServerPlayer player) {
        var server = player.getServer();
        if (server == null || !PersistenceManager.isSqlMode()) return;
        UUID uuid = player.getUUID();
        if (!ACTIVE.add(uuid)) return;
        PersistenceManager.executeAsync(() -> next(uuid)).thenCompose(delivery -> {
            if (delivery == null) return CompletableFuture.completedFuture(null);
            return PersistenceManager.executeAsync(() -> transition(delivery.id(), "pending", "dispatching"))
                    .thenCompose(claimed -> {
                        if (!claimed) return CompletableFuture.completedFuture(Result.NOT_CLAIMED);
                        var result = new CompletableFuture<Result>();
                        server.execute(() -> {
                            try {
                                if (server.getPlayerList().getPlayer(uuid) != player || ShopCommands.authentication(player) == null) {
                                    result.complete(Result.DEFERRED);
                                    return;
                                }
                                var tier = EasyVipConfig.tiers.list.get(delivery.tier());
                                if (tier == null) {
                                    result.complete(Result.REVIEW);
                                    return;
                                }
                                VipService.handlePlayerJoin(player);
                                long slots = player.getInventory().items.stream().filter(stack -> stack.isEmpty()).count();
                                if (slots < tier.activationMinFreeSlots) {
                                    if (NOTIFIED.add(uuid)) player.sendSystemMessage(Component.literal(
                                            message("reward_inventory", "slots", tier.activationMinFreeSlots)));
                                    result.complete(Result.DEFERRED);
                                    return;
                                }
                                boolean delivered = VipService.runPaidActivation(player, tier, delivery.duration(),
                                        delivery.activatedAt(), delivery.expiresAt());
                                result.complete(delivered ? Result.SENT : Result.REVIEW);
                            } catch (RuntimeException error) {
                                result.complete(Result.REVIEW);
                            }
                        });
                        return result.thenCompose(outcome -> PersistenceManager.executeAsync(() -> {
                            String state = switch (outcome) {
                                case DEFERRED -> "pending";
                                case SENT -> "dispatched";
                                default -> "review";
                            };
                            transition(delivery.id(), "dispatching", state);
                            if (outcome != Result.DEFERRED) {
                                NOTIFIED.remove(uuid);
                                System.out.println("[EasyVip] Paid VIP activation " + delivery.id() + ": " + state);
                            }
                            return outcome;
                        }));
                    });
        }).whenComplete((result, error) -> {
            ACTIVE.remove(uuid);
            if (error != null) System.err.println("[EasyVip] Paid VIP activation queue: " + error.getClass().getSimpleName());
            if (result == Result.REVIEW) server.execute(() -> {
                if (server.getPlayerList().getPlayer(uuid) == player) {
                    player.sendSystemMessage(Component.literal(message("reward_review")));
                }
            });
        });
    }
}

package br.com.pedrodalben.easyvip.service;

import br.com.pedrodalben.easyvip.action.ActionExecutor;
import br.com.pedrodalben.easyvip.action.ActionContext;
import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import br.com.pedrodalben.easyvip.model.KeyRecord;
import br.com.pedrodalben.easyvip.persistence.PersistenceManager;
import br.com.pedrodalben.easyvip.util.UniqueCodeGenerator;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public final class KeyService {

    private static final ConcurrentHashMap<UUID, PendingConfirmation> confirmations = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Map<CommandThrottleType, Long>> commandCooldowns = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Object> KEY_LOCKS = new ConcurrentHashMap<>();

    private static final int MAX_GENERATION_ATTEMPTS = 1000;

    private enum CommandThrottleType {
        USE,
        CONFIRM
    }

    private KeyService() {
    }

    public static class PendingConfirmation {
        public final String code;
        public final long timestamp;

        public PendingConfirmation(String code) {
            this.code = code;
            this.timestamp = System.currentTimeMillis();
        }

        public boolean isExpired() {
            return System.currentTimeMillis() - timestamp > (EasyVipConfig.common.confirmTimeoutSeconds * 1000L);
        }
    }

    public enum RedeemResult {
        SUCCESS,
        INVALID_KEY,
        EXPIRED,
        NO_USES_LEFT,
        ON_COOLDOWN,
        ALREADY_USED,
        BOUND_TO_OTHER,
        CONFIRMATION_REQUIRED,
        ERROR
    }

    public static String generateRandomCode() {
        return UniqueCodeGenerator.generateCandidate(
                EasyVipConfig.common.keyCharset,
                EasyVipConfig.common.keyLength,
                EasyVipConfig.common.keyPrefix
        );
    }

    public static KeyRecord generateVipKey(String tierId, String durationStr, int maxUses, UUID boundPlayer, long expiryTime, List<Map<String, Object>> actions) {
        KeyRecord record = createVipKeyRecord(tierId, durationStr, maxUses, boundPlayer, expiryTime, actions);
        insertUnique(record);
        PersistenceManager.log("System", "generate_vip_key", "Generated VIP key "
                + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(record.getCode()) + " for tier " + tierId);
        return record;
    }

    public static KeyRecord generateRewardKey(String rewardKeyId, int maxUses, UUID boundPlayer, long expiryTime, List<Map<String, Object>> actions) {
        KeyRecord record = createRewardKeyRecord(rewardKeyId, maxUses, boundPlayer, expiryTime, actions);
        insertUnique(record);
        PersistenceManager.log("System", "generate_reward_key", "Generated Reward key "
                + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(record.getCode()) + " of definition " + rewardKeyId);
        return record;
    }

    public static KeyRecord generateCustomKey(List<Map<String, Object>> actions, int maxUses, UUID boundPlayer, long expiryTime) {
        KeyRecord record = createCustomKeyRecord(actions, maxUses, boundPlayer, expiryTime);
        insertUnique(record);
        PersistenceManager.log("System", "generate_custom_key", "Generated Custom key "
                + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(record.getCode()) + " with " + actions.size() + " actions");
        return record;
    }

    public static KeyRecord createVipKeyRecord(String tierId, String durationStr, int maxUses, UUID boundPlayer, long expiryTime, List<Map<String, Object>> actions) {
        if (maxUses <= 0) {
            throw new IllegalArgumentException("maxUses must be greater than 0");
        }
        if (tierId == null || tierId.isBlank()) {
            throw new IllegalArgumentException("tierId cannot be empty");
        }
        if (!EasyVipConfig.tiers.list.containsKey(tierId)) {
            throw new IllegalArgumentException("Unknown VIP tier: " + tierId);
        }
        long duration = br.com.pedrodalben.easyvip.util.DurationParser.parseDurationMillis(durationStr);
        if (duration == 0 || (duration < 0 && duration != -1)) {
            throw new IllegalArgumentException("Invalid VIP duration: " + durationStr);
        }
        if (expiryTime < -1) {
            throw new IllegalArgumentException("Invalid key expiry time");
        }

        KeyRecord record = new KeyRecord();
        record.setType("vip");
        record.setTierId(tierId);
        record.setDuration(durationStr);
        record.setMaxUses(maxUses);
        record.setBoundPlayerUuid(boundPlayer);
        record.setCreatedTime(System.currentTimeMillis());
        record.setExpiryTime(expiryTime);
        if (actions != null) {
            record.setActions(actions);
        }
        return record;
    }

    public static KeyRecord createRewardKeyRecord(String rewardKeyId, int maxUses, UUID boundPlayer, long expiryTime, List<Map<String, Object>> actions) {
        if (maxUses <= 0) {
            throw new IllegalArgumentException("maxUses must be greater than 0");
        }
        if (rewardKeyId == null || rewardKeyId.isBlank()) {
            throw new IllegalArgumentException("rewardKeyId cannot be empty");
        }
        if (!EasyVipConfig.rewardKeys.list.containsKey(rewardKeyId)) {
            throw new IllegalArgumentException("Unknown reward key: " + rewardKeyId);
        }
        if (expiryTime < -1) {
            throw new IllegalArgumentException("Invalid key expiry time");
        }

        KeyRecord record = new KeyRecord();
        record.setType("reward");
        record.setRewardKeyId(rewardKeyId);
        record.setMaxUses(maxUses);
        record.setBoundPlayerUuid(boundPlayer);
        record.setCreatedTime(System.currentTimeMillis());
        record.setExpiryTime(expiryTime);
        if (actions != null) {
            record.setActions(actions);
        }
        return record;
    }

    public static KeyRecord createCustomKeyRecord(List<Map<String, Object>> actions, int maxUses, UUID boundPlayer, long expiryTime) {
        if (maxUses <= 0) {
            throw new IllegalArgumentException("maxUses must be greater than 0");
        }
        if (actions == null || actions.isEmpty()) {
            throw new IllegalArgumentException("custom key actions cannot be empty");
        }
        if (expiryTime < -1) {
            throw new IllegalArgumentException("Invalid key expiry time");
        }

        KeyRecord record = new KeyRecord();
        record.setType("custom");
        record.setMaxUses(maxUses);
        record.setBoundPlayerUuid(boundPlayer);
        record.setCreatedTime(System.currentTimeMillis());
        record.setExpiryTime(expiryTime);
        record.setActions(actions);
        return record;
    }

    private static void insertUnique(KeyRecord record) {
        for (int attempt = 0; attempt < MAX_GENERATION_ATTEMPTS; attempt++) {
            record.setCode(UniqueCodeGenerator.generateCandidate(
                    EasyVipConfig.common.keyCharset,
                    EasyVipConfig.common.keyLength,
                    EasyVipConfig.common.keyPrefix
            ));
            KeyRecord existing = PersistenceManager.putKeyIfAbsent(record);
            if (existing == null) {
                return;
            }
        }
        throw new IllegalStateException("Could not generate a unique key code after " + MAX_GENERATION_ATTEMPTS + " attempts");
    }

    public static RedeemResult redeemKey(ServerPlayer player, String rawCode, boolean bypassConfirm) {
        return redeemKey(player, rawCode, bypassConfirm, CommandThrottleType.USE, true, null);
    }

    public static RedeemResult redeemKey(ServerPlayer player, String rawCode, boolean bypassConfirm, CommandThrottleType throttleType) {
        return redeemKey(player, rawCode, bypassConfirm, throttleType, true, null);
    }

    public static RedeemResult redeemPhysicalKey(ServerPlayer player, String rawCode, String instanceId) {
        return redeemKey(player, rawCode, false, CommandThrottleType.USE, true, instanceId);
    }

    public static java.util.concurrent.CompletionStage<RedeemResult> redeemKeyAsync(ServerPlayer player, String rawCode, boolean bypassConfirm) {
        return redeemKeyAsync(player, rawCode, bypassConfirm, CommandThrottleType.USE);
    }

    public static java.util.concurrent.CompletionStage<RedeemResult> confirmPendingAsync(ServerPlayer player) {
        PendingConfirmation pending = confirmations.get(player.getUUID());
        if (pending == null || pending.isExpired()) {
            confirmations.remove(player.getUUID());
            return java.util.concurrent.CompletableFuture.completedFuture(RedeemResult.INVALID_KEY);
        }
        return redeemKeyAsync(player, pending.code, true, CommandThrottleType.CONFIRM);
    }

    private static java.util.concurrent.CompletionStage<RedeemResult> redeemKeyAsync(ServerPlayer player, String rawCode, boolean bypassConfirm, CommandThrottleType throttle) {
        var server = player.getServer();
        if (!PersistenceManager.isSqlMode() || server == null) return java.util.concurrent.CompletableFuture.completedFuture(redeemKey(player, rawCode, bypassConfirm, throttle));
        UUID uuid = player.getUUID(); String code = normalizeCode(rawCode); String name = player.getGameProfile().getName();
        boolean authenticated = br.com.pedrodalben.easyvip.command.ShopCommands.authentication(player) != null;
        String dimension = player.level().dimension().location().toString();
        boolean allowed = isDimensionAllowed(dimension, EasyVipConfig.common.allowedDimensions, EasyVipConfig.common.denyDimensions);
        if (isOnCooldown(uuid, throttle)) return java.util.concurrent.CompletableFuture.completedFuture(RedeemResult.ON_COOLDOWN);
        if (EasyVipConfig.common.confirmBeforeUse && !bypassConfirm) {
            confirmations.put(uuid, new PendingConfirmation(code));
            return java.util.concurrent.CompletableFuture.completedFuture(RedeemResult.CONFIRMATION_REQUIRED);
        }
        return PersistenceManager.executeAsync(() -> {
            try {
                if (!br.com.pedrodalben.easyvip.webstore.ShopLedger.isShopKey(code)) return "legacy";
                KeyRecord record = PersistenceManager.getKey(code);
                if (!authenticated || !allowed || preflightCheck(record, uuid, null) != null) return "blocked";
                if ("vip".equalsIgnoreCase(record.getType())) return br.com.pedrodalben.easyvip.webstore.ShopLedger.activateVip(code, uuid, name) ? "vip" : "blocked";
                if (!paidRewardEligible(record, uuid, dimension)) return "blocked";
                return br.com.pedrodalben.easyvip.webstore.ShopLedger.begin(code, uuid);
            } catch (java.sql.SQLException | RuntimeException error) { return "blocked"; }
        }).thenCompose(state -> {
            var applied = new java.util.concurrent.CompletableFuture<RedeemResult>();
            server.execute(() -> {
                try {
                    if (state.equals("legacy")) { applied.complete(redeemKeyUnchecked(player, code, true, throttle, true, null)); return; }
                    if (state.equals("vip")) {
                        confirmations.remove(uuid); markCooldown(uuid, throttle);
                        if (server.getPlayerList().getPlayer(uuid) == player) VipService.handlePlayerJoin(player);
                        applied.complete(RedeemResult.SUCCESS); return;
                    }
                    if (!state.equals("acquired")) { applied.complete(RedeemResult.ERROR); return; }
                    boolean present = server.getPlayerList().getPlayer(uuid) == player && br.com.pedrodalben.easyvip.command.ShopCommands.authentication(player) != null;
                    PersistenceManager.executeAsync(() -> PersistenceManager.getKey(code)).thenAccept(record -> server.execute(() -> {
                        boolean success = false;
                        try { success = present && server.getPlayerList().getPlayer(uuid) == player && executeKeyReward(player, record, new HashMap<>(Map.of("player", name, "player_uuid", uuid.toString()))); }
                        catch (RuntimeException error) { /* An uncertain reward remains blocked for review. */ }
                        boolean delivered = success;
                        PersistenceManager.executeAsync(() -> {
                            try {
                                if (delivered) { consumeRecord(record, uuid, null); PersistenceManager.putKey(record); }
                                br.com.pedrodalben.easyvip.webstore.ShopLedger.finish(code, delivered);
                                return delivered ? RedeemResult.SUCCESS : RedeemResult.ERROR;
                            } catch (java.sql.SQLException | RuntimeException error) { return RedeemResult.ERROR; }
                        }).whenComplete((result, error) -> {
                            if (error == null && result == RedeemResult.SUCCESS) { confirmations.remove(uuid); markCooldown(uuid, throttle); }
                            applied.complete(error == null ? result : RedeemResult.ERROR);
                        });
                    })).exceptionally(error -> { applied.complete(RedeemResult.ERROR); return null; });
                } catch (RuntimeException error) { applied.complete(RedeemResult.ERROR); }
            });
            return applied;
        });
    }

    private static RedeemResult redeemKey(ServerPlayer player, String rawCode, boolean bypassConfirm, CommandThrottleType throttleType, boolean applyCooldown, String physicalInstanceId) {
        String code = normalizeCode(rawCode);
        if (!PersistenceManager.isSqlMode()) return redeemKeyUnchecked(player, rawCode, bypassConfirm, throttleType, applyCooldown, physicalInstanceId);
        try {
            if (!br.com.pedrodalben.easyvip.webstore.ShopLedger.isShopKey(code)) return redeemKeyUnchecked(player, rawCode, bypassConfirm, throttleType, applyCooldown, physicalInstanceId);
            UUID uuid = player.getUUID();
            if (br.com.pedrodalben.easyvip.command.ShopCommands.authentication(player) == null) return RedeemResult.ERROR;
            if (applyCooldown && isOnCooldown(uuid, throttleType)) return RedeemResult.ON_COOLDOWN;
            if (EasyVipConfig.common.confirmBeforeUse && !bypassConfirm) { confirmations.put(uuid, new PendingConfirmation(code)); return RedeemResult.CONFIRMATION_REQUIRED; }
            KeyRecord record = PersistenceManager.getKey(code);
            RedeemResult failure = preflightCheck(record, uuid, physicalInstanceId);
            if (failure != null) return failure;
            if ("vip".equalsIgnoreCase(record.getType())) {
                if (!isDimensionAllowed(player.level().dimension().location().toString(), EasyVipConfig.common.allowedDimensions, EasyVipConfig.common.denyDimensions)) return RedeemResult.ERROR;
                if (!br.com.pedrodalben.easyvip.webstore.ShopLedger.activateVip(code, uuid, player.getGameProfile().getName())) return RedeemResult.ERROR;
                confirmations.remove(uuid);
                if (applyCooldown) markCooldown(uuid, throttleType);
                player.getServer().execute(() -> VipService.handlePlayerJoin(player));
                return RedeemResult.SUCCESS;
            }
            if (!paidRewardEligible(record, uuid, player.level().dimension().location().toString())) return RedeemResult.ERROR;
            if (!"acquired".equals(br.com.pedrodalben.easyvip.webstore.ShopLedger.begin(code, uuid))) return RedeemResult.ERROR;
            RedeemResult result = RedeemResult.ERROR;
            try {
                result = redeemKeyUnchecked(player, code, true, throttleType, applyCooldown, physicalInstanceId);
                return result;
            } finally { br.com.pedrodalben.easyvip.webstore.ShopLedger.finish(code, result == RedeemResult.SUCCESS); }
        } catch (java.sql.SQLException | RuntimeException error) { return RedeemResult.ERROR; }
    }

    static boolean paidRewardEligible(KeyRecord record, UUID uuid, String dimension) {
        var reward = EasyVipConfig.rewardKeys.list.get(record.getRewardKeyId());
        if (reward == null || !reward.consumeOnUse || !isDimensionAllowed(dimension, EasyVipConfig.common.allowedDimensions, EasyVipConfig.common.denyDimensions)) return false;
        if (!reward.allowedDimensions.isEmpty() && !isDimensionAllowed(dimension, reward.allowedDimensions, Collections.emptyList())) return false;
        var actions = record.getActions();
        if ((actions == null || actions.isEmpty()) && reward.actions.isEmpty()) return false;
        Long lastUse = record.getLastUsedAtBy().get(uuid);
        return reward.cooldownSeconds <= 0 || lastUse == null || System.currentTimeMillis() - lastUse >= reward.cooldownSeconds * 1000L;
    }

    private static RedeemResult redeemKeyUnchecked(ServerPlayer player, String rawCode, boolean bypassConfirm, CommandThrottleType throttleType, boolean applyCooldown, String physicalInstanceId) {
        String code = normalizeCode(rawCode);
        UUID uuid = player.getUUID();
        String playerName = resolvePlayerName(player.getServer(), uuid);

        if (applyCooldown && isOnCooldown(uuid, throttleType)) {
            return RedeemResult.ON_COOLDOWN;
        }

        if (EasyVipConfig.common.confirmBeforeUse && !bypassConfirm) {
            confirmations.put(uuid, new PendingConfirmation(code));
            return RedeemResult.CONFIRMATION_REQUIRED;
        }

        Object lock = KEY_LOCKS.computeIfAbsent(code, k -> new Object());
        synchronized (lock) {
            KeyRecord record = PersistenceManager.getKey(code);
            RedeemResult preflight = preflightCheck(record, uuid, physicalInstanceId);
            if (preflight != null) {
                return preflight;
            }

            Map<String, String> ctx = new HashMap<>();
            ctx.put("player", playerName);
            ctx.put("player_uuid", uuid.toString());

            boolean success = executeKeyReward(player, record, ctx);
            if (!success) {
                return RedeemResult.ERROR;
            }

            consumeRecord(record, uuid, physicalInstanceId);
            PersistenceManager.putKey(record);
            if (applyCooldown) {
                markCooldown(uuid, throttleType);
            }
            confirmations.remove(uuid);
            PersistenceManager.log(playerName, "redeem_key", "Redeemed key "
                    + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
            return RedeemResult.SUCCESS;
        }
    }

    private static String normalizeCode(String rawCode) {
        if (rawCode == null) {
            return "";
        }
        if (EasyVipConfig.common.caseSensitiveKeys) {
            return rawCode.trim();
        }
        return rawCode.trim().toUpperCase(Locale.ROOT);
    }

    private static RedeemResult preflightCheck(KeyRecord record, UUID uuid, String physicalInstanceId) {
        if (record == null) {
            return RedeemResult.INVALID_KEY;
        }
        if (record.isExpired()) {
            return RedeemResult.EXPIRED;
        }
        if (record.isFullyUsed()) {
            return RedeemResult.NO_USES_LEFT;
        }
        if (record.getBoundPlayerUuid() != null && !record.getBoundPlayerUuid().equals(uuid)) {
            return RedeemResult.BOUND_TO_OTHER;
        }

        boolean isRewardNoConsume = "reward".equalsIgnoreCase(record.getType())
                && !isRewardConsumeOnUse(record);
        if (!isRewardNoConsume && record.getUsedBy().contains(uuid)) {
            return RedeemResult.ALREADY_USED;
        }
        if (physicalInstanceId != null && record.isInstanceConsumed(physicalInstanceId)) {
            return RedeemResult.ALREADY_USED;
        }
        return null;
    }

    private static boolean isRewardConsumeOnUse(KeyRecord record) {
        EasyVipConfig.RewardKeyDefinition rkDef = EasyVipConfig.rewardKeys.list.get(record.getRewardKeyId());
        return rkDef == null || rkDef.consumeOnUse;
    }

    private static boolean executeKeyReward(ServerPlayer player, KeyRecord record, Map<String, String> ctx) {
        UUID uuid = player.getUUID();
        String dimensionId = player.level().dimension().location().toString();
        String code = record.getCode();
        String playerName = ctx.getOrDefault("player", uuid.toString());

        if (record.getType().equalsIgnoreCase("vip")) {
            EasyVipConfig.VipTierDefinition tierDef = EasyVipConfig.tiers.list.get(record.getTierId());
            String tierDisplay = (tierDef != null) ? tierDef.displayName : record.getTierId();
            ctx.put("tier_id", record.getTierId());
            ctx.put("tier_display", tierDisplay);
            ctx.put("duration", record.getDuration());

            if (!isDimensionAllowed(dimensionId, EasyVipConfig.common.allowedDimensions, EasyVipConfig.common.denyDimensions)) {
                PersistenceManager.log(playerName, "redeem_key_failed", "VIP dimension blocked for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }
            return VipService.addVip(player.getServer(), uuid, record.getTierId(), record.getDuration(), playerName);
        }

        if (record.getType().equalsIgnoreCase("reward")) {
            ctx.put("reward_key_id", record.getRewardKeyId());
            EasyVipConfig.RewardKeyDefinition rkDef = EasyVipConfig.rewardKeys.list.get(record.getRewardKeyId());
            if (rkDef == null) {
                sendNotConsumedMessage(player, "&cReward not found or invalid. The key was not consumed.",
                        "&cRecompensa não encontrada ou inválida. A chave não foi consumida.", ctx);
                PersistenceManager.log(playerName, "redeem_key_failed", "Reward definition missing for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }
            if (!isDimensionAllowed(dimensionId, EasyVipConfig.common.allowedDimensions, EasyVipConfig.common.denyDimensions)) {
                PersistenceManager.log(playerName, "redeem_key_failed", "Dimension blocked for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }
            if (!rkDef.allowedDimensions.isEmpty() && !isDimensionAllowed(dimensionId, rkDef.allowedDimensions, Collections.emptyList())) {
                PersistenceManager.log(playerName, "redeem_key_failed", "Reward dimension blocked for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }

            List<Map<String, Object>> actions = record.getActions();
            if (actions == null || actions.isEmpty()) {
                actions = rkDef.actions;
                ctx.put("key_display", rkDef.displayName);
            }
            if (actions == null || actions.isEmpty()) {
                sendNotConsumedMessage(player, "&cReward not found or invalid. The key was not consumed.",
                        "&cRecompensa não encontrada ou inválida. A chave não foi consumida.", ctx);
                PersistenceManager.log(playerName, "redeem_key_failed", "Reward actions missing for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }

            Long lastUsed = record.getLastUsedAtBy().get(uuid);
            long cooldownMs = rkDef.cooldownSeconds > 0 ? rkDef.cooldownSeconds * 1000L : 0L;
            if (cooldownMs > 0 && lastUsed != null && System.currentTimeMillis() - lastUsed < cooldownMs) {
                PersistenceManager.log(playerName, "redeem_key_failed", "Reward cooldown active for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }

            boolean actionsOk = ActionExecutor.execute(player, actions, ctx);
            if (!actionsOk) {
                sendNotConsumedMessage(player, "&cReward not found or invalid. The key was not consumed.",
                        "&cRecompensa não encontrada ou inválida. A chave não foi consumida.", ctx);
                PersistenceManager.log(playerName, "redeem_key_failed", "Reward actions failed for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }
            return true;
        }

        if (record.getType().equalsIgnoreCase("custom")) {
            if (!isDimensionAllowed(dimensionId, EasyVipConfig.common.allowedDimensions, EasyVipConfig.common.denyDimensions)) {
                PersistenceManager.log(playerName, "redeem_key_failed", "Dimension blocked for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }

            List<Map<String, Object>> actions = record.getActions();
            if (actions == null || actions.isEmpty()) {
                sendNotConsumedMessage(player, "&cCustom actions not found or invalid. The key was not consumed.",
                        "&cAções customizadas não encontradas ou inválidas. A chave não foi consumida.", ctx);
                PersistenceManager.log(playerName, "redeem_key_failed", "Custom actions missing for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }

            boolean actionsOk = ActionExecutor.execute(player, actions, ctx);
            if (!actionsOk) {
                sendNotConsumedMessage(player, "&cError executing custom actions. The key was not consumed.",
                        "&cErro ao executar ações customizadas. A chave não foi consumida.", ctx);
                PersistenceManager.log(playerName, "redeem_key_failed", "Custom actions failed for "
                        + br.com.pedrodalben.easyvip.util.KeySecurity.describeKeyForLog(code));
                return false;
            }
            return true;
        }

        return false;
    }

    private static void sendNotConsumedMessage(ServerPlayer player, String en, String pt, Map<String, String> ctx) {
        player.sendSystemMessage(Component.literal(
                ActionExecutor.resolvePlaceholders(EasyVipConfig.messages.prefix + EasyVipConfig.localized(en, pt), ctx)
        ));
    }

    private static void consumeRecord(KeyRecord record, UUID uuid, String physicalInstanceId) {
        if ("reward".equalsIgnoreCase(record.getType()) && !isRewardConsumeOnUse(record)) {
            record.getLastUsedAtBy().put(uuid, System.currentTimeMillis());
        } else {
            record.setUsedCount(record.getUsedCount() + 1);
            record.getUsedBy().add(uuid);
            record.getLastUsedAtBy().put(uuid, System.currentTimeMillis());
        }
        if (physicalInstanceId != null) {
            record.markInstanceConsumed(physicalInstanceId);
        }
    }

    private static boolean isOnCooldown(UUID uuid, CommandThrottleType throttleType) {
        long cooldownMs = EasyVipConfig.common.commandCooldownTicks * 50L;
        if (cooldownMs <= 0) {
            return false;
        }

        long now = System.currentTimeMillis();
        Map<CommandThrottleType, Long> byType = commandCooldowns.computeIfAbsent(uuid, k -> new EnumMap<>(CommandThrottleType.class));
        Long lastUsed = byType.get(throttleType);
        return lastUsed != null && now - lastUsed < cooldownMs;
    }

    private static void markCooldown(UUID uuid, CommandThrottleType throttleType) {
        long cooldownMs = EasyVipConfig.common.commandCooldownTicks * 50L;
        if (cooldownMs <= 0) {
            return;
        }
        Map<CommandThrottleType, Long> byType = commandCooldowns.computeIfAbsent(uuid, k -> new EnumMap<>(CommandThrottleType.class));
        byType.put(throttleType, System.currentTimeMillis());
    }

    private static boolean isDimensionAllowed(String dimensionId, List<String> allowedList, List<String> denyList) {
        String normalized = dimensionId == null ? "" : dimensionId.toLowerCase();
        for (String entry : denyList) {
            if (normalized.equals(entry.toLowerCase())) {
                return false;
            }
        }
        if (allowedList == null || allowedList.isEmpty()) {
            return true;
        }
        for (String entry : allowedList) {
            if (normalized.equals(entry.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    private static String resolvePlayerName(MinecraftServer server, UUID uuid) {
        if (server != null) {
            try {
                Optional<com.mojang.authlib.GameProfile> profile = server.getProfileCache().get(uuid);
                if (profile.isPresent() && profile.get().getName() != null) {
                    return profile.get().getName();
                }
            } catch (Exception ignored) {
            }
        }
        return uuid.toString();
    }

    public static RedeemResult confirmPending(ServerPlayer player) {
        UUID uuid = player.getUUID();
        PendingConfirmation pc = confirmations.get(uuid);
        if (pc == null || pc.isExpired()) {
            confirmations.remove(uuid);
            return RedeemResult.INVALID_KEY;
        }
        return redeemKey(player, pc.code, true, CommandThrottleType.CONFIRM, true, null);
    }

    public static ItemStack createPhysicalKeyItem(String keyCode) {
        ResourceLocation itemId = ResourceLocation.tryParse(EasyVipConfig.common.itemKeyItemId);
        if (itemId == null) {
            throw new IllegalArgumentException("Invalid item key item id: " + EasyVipConfig.common.itemKeyItemId);
        }

        net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(itemId);
        if (item == null) {
            throw new IllegalArgumentException("Configured item key item does not exist: " + EasyVipConfig.common.itemKeyItemId);
        }

        ItemStack stack = new ItemStack(item, 1);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(EasyVipConfig.common.itemKeyMarker, true);
        tag.putString("easyvip_key", keyCode);
        tag.putString("easyvip_key_instance", UUID.randomUUID().toString());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    public static String getPhysicalKeyInstanceId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null || customData.isEmpty()) {
            return null;
        }
        CompoundTag tag = customData.copyTag();
        if (!tag.contains("easyvip_key_instance")) {
            return null;
        }
        return tag.getString("easyvip_key_instance");
    }

    public static boolean isPhysicalKeyItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }

        ResourceLocation itemId = ResourceLocation.tryParse(EasyVipConfig.common.itemKeyItemId);
        if (itemId == null) {
            return false;
        }

        net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(itemId);
        if (item == null || !stack.is(item)) {
            return false;
        }

        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null || customData.isEmpty()) {
            return false;
        }

        CompoundTag tag = customData.copyTag();
        String markerTag = EasyVipConfig.common.itemKeyMarker;
        return tag.contains(markerTag) && tag.getBoolean(markerTag) && tag.contains("easyvip_key");
    }

    static RedeemResult redeemRewardKeyForTest(KeyRecord record, UUID uuid, String playerName, String dimensionId, boolean applyCooldown, Function<List<Map<String, Object>>, Boolean> actionRunner) {
        if (record == null || uuid == null) {
            return RedeemResult.ERROR;
        }

        String code = record.getCode();
        Object lock = KEY_LOCKS.computeIfAbsent(code, k -> new Object());
        synchronized (lock) {
            KeyRecord current = PersistenceManager.getKey(code);
            if (current == null) {
                return RedeemResult.INVALID_KEY;
            }

            if (current.isExpired()) {
                return RedeemResult.EXPIRED;
            }

            if (current.isFullyUsed()) {
                return RedeemResult.NO_USES_LEFT;
            }

            if (current.getBoundPlayerUuid() != null && !current.getBoundPlayerUuid().equals(uuid)) {
                return RedeemResult.BOUND_TO_OTHER;
            }

            boolean rewardNoConsume = "reward".equalsIgnoreCase(current.getType())
                    && !isRewardConsumeOnUse(current);
            if (!rewardNoConsume && current.getUsedBy().contains(uuid)) {
                return RedeemResult.ALREADY_USED;
            }

            if (applyCooldown) {
                if (isOnCooldown(uuid, CommandThrottleType.USE)) {
                    return RedeemResult.ON_COOLDOWN;
                }
                EasyVipConfig.RewardKeyDefinition rkDefCooldown = EasyVipConfig.rewardKeys.list.get(current.getRewardKeyId());
                if (rkDefCooldown != null) {
                    Long lastUsed = current.getLastUsedAtBy().get(uuid);
                    long cooldownMs = rkDefCooldown.cooldownSeconds > 0 ? rkDefCooldown.cooldownSeconds * 1000L : 0L;
                    if (cooldownMs > 0 && lastUsed != null && System.currentTimeMillis() - lastUsed < cooldownMs) {
                        return RedeemResult.ON_COOLDOWN;
                    }
                }
            }

            List<Map<String, Object>> actions = current.getActions();
            if ("reward".equalsIgnoreCase(current.getType())) {
                EasyVipConfig.RewardKeyDefinition rkDef = EasyVipConfig.rewardKeys.list.get(current.getRewardKeyId());
                if (rkDef == null) {
                    return RedeemResult.ERROR;
                }

                if (!isDimensionAllowed(dimensionId, EasyVipConfig.common.allowedDimensions, EasyVipConfig.common.denyDimensions)) {
                    return RedeemResult.ERROR;
                }
                if (!rkDef.allowedDimensions.isEmpty() && !isDimensionAllowed(dimensionId, rkDef.allowedDimensions, Collections.emptyList())) {
                    return RedeemResult.ERROR;
                }

                if (actions == null || actions.isEmpty()) {
                    actions = rkDef.actions;
                }
                if (actions == null || actions.isEmpty()) {
                    return RedeemResult.ERROR;
                }

                if (actionRunner == null || !Boolean.TRUE.equals(actionRunner.apply(actions))) {
                    return RedeemResult.ERROR;
                }

                if (rkDef.consumeOnUse) {
                    current.setUsedCount(current.getUsedCount() + 1);
                    current.getUsedBy().add(uuid);
                }
                current.getLastUsedAtBy().put(uuid, System.currentTimeMillis());
                PersistenceManager.putKey(current);
                if (applyCooldown) {
                    markCooldown(uuid, CommandThrottleType.USE);
                }
                return RedeemResult.SUCCESS;
            } else if ("custom".equalsIgnoreCase(current.getType())) {
                if (!isDimensionAllowed(dimensionId, EasyVipConfig.common.allowedDimensions, EasyVipConfig.common.denyDimensions)) {
                    return RedeemResult.ERROR;
                }

                if (actions == null || actions.isEmpty()) {
                    return RedeemResult.ERROR;
                }

                if (actionRunner == null || !Boolean.TRUE.equals(actionRunner.apply(actions))) {
                    return RedeemResult.ERROR;
                }

                current.setUsedCount(current.getUsedCount() + 1);
                current.getUsedBy().add(uuid);
                current.getLastUsedAtBy().put(uuid, System.currentTimeMillis());
                PersistenceManager.putKey(current);
                if (applyCooldown) {
                    markCooldown(uuid, CommandThrottleType.USE);
                }
                return RedeemResult.SUCCESS;
            }

            return RedeemResult.ERROR;
        }
    }

    static boolean isPhysicalKeyPayloadValid(String configuredItemId, String actualItemId, boolean markerPresent, boolean hasKeyValue) {
        if (configuredItemId == null || actualItemId == null) {
            return false;
        }
        if (!configuredItemId.equalsIgnoreCase(actualItemId)) {
            return false;
        }
        return markerPresent && hasKeyValue;
    }
}

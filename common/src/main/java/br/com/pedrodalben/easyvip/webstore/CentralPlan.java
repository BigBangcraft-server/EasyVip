package br.com.pedrodalben.easyvip.webstore;

import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import com.google.gson.*;
import java.util.*;
import static br.com.pedrodalben.easyvip.webstore.CentralShop.text;

public record CentralPlan(String sku, String tier, String icon, int color, List<String> kits) {
    public static List<CentralPlan> parse(JsonArray entries) {
        List<CentralPlan> plans = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (var entry : entries) {
            JsonObject p = entry.getAsJsonObject();
            for (String field : List.of("sku","tier","daily","weekly")) {
                String id = text(p, field);
                if (!id.matches("[a-z0-9_-]{1,80}") || !ids.add(id)) throw new IllegalArgumentException();
            }
            if (!text(p,"icon").matches("[a-z0-9_.-]+:[a-z0-9_./-]+") ||
                    !text(p,"color").matches("[a-fA-F0-9]{6}")) throw new IllegalArgumentException();
            plans.add(new CentralPlan(text(p,"sku"), text(p,"tier"), text(p,"icon"),
                    Integer.parseInt(text(p,"color"), 16), List.of(text(p,"daily"), text(p,"weekly"))));
        }
        if (plans.isEmpty() || plans.size() > 3) throw new IllegalArgumentException();
        return List.copyOf(plans);
    }

    public boolean active(Map<String,Long> expires, long now) {
        long end = expires.getOrDefault(tier, 0L);
        return end == -1 || end > now;
    }

    public String name() {
        var entry = EasyVipConfig.tiers.list.get(tier);
        return entry == null ? tier : entry.displayName;
    }
    public int priority() {
        var entry = EasyVipConfig.tiers.list.get(tier);
        return entry == null ? Integer.MIN_VALUE : entry.priority;
    }
    public JsonObject offer(JsonObject catalog) {
        if (catalog == null || !catalog.has("products")) return null;
        var product = EasyVipConfig.fulfillment.products.get(sku);
        if (product == null || !tier.equals(product.tierId) || !"vip".equals(product.normalizedType())
                || !ShopService.validProduct(product) || product.autoActivate) return null;
        for (var entry : catalog.getAsJsonArray("products")) {
            var row = entry.getAsJsonObject();
            if (!sku.equals(text(row,"sku"))) continue;
            if (!row.has("duration_days") || row.get("duration_days").isJsonNull() || !"BRL".equals(text(row,"currency")) || row.get("price_cents").getAsLong() <= 0 ||
                    row.get("permanent").getAsBoolean() || !row.has("benefits")
                    || br.com.pedrodalben.easyvip.util.DurationParser.parseDurationMillis(product.duration)
                    != java.util.concurrent.TimeUnit.DAYS.toMillis(row.get("duration_days").getAsLong())) return null;
            return row;
        }
        return null;
    }

    public static boolean matches(JsonObject benefits, String id, long millis, Map<String,Integer> items) {
        if (items.isEmpty()) return false;
        for (var k : benefits.getAsJsonArray("kits")) {
            var kit = k.getAsJsonObject();
            if (!id.equals(text(kit, "comando"))) continue;
            Map<String,Integer> advertised = new HashMap<>();
            for (var value : kit.getAsJsonArray("itens")) {
                var stack = value.getAsJsonObject();
                advertised.merge(text(stack,"item"), stack.get("quantidade").getAsInt(), Math::addExact);
            }
            return (id.endsWith("_ativacao") ? millis == 0 : millis > 0) && Math.multiplyExact(kit.get("horas").getAsLong(), 3600000L) == millis && items.equals(advertised);
        }
        return false;
    }
}

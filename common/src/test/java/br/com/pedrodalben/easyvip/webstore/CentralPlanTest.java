package br.com.pedrodalben.easyvip.webstore;

import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import br.com.pedrodalben.easyvip.model.PlayerVipRegistry;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CentralPlanTest {
    private static JsonArray plans() throws Exception {
        return JsonParser.parseString(Files.readString(Path.of("../docs/vip-central.json")))
                .getAsJsonObject().getAsJsonArray("plans");
    }

    @Test void combinesRightsIndependentlyOfPrimaryAndRenewal() throws Exception {
        var plans = CentralPlan.parse(plans());
        var before = new HashMap<>(EasyVipConfig.tiers.list);
        try {
            int priority = 0;
            for (var p : plans) {
                var tier = new EasyVipConfig.VipTierDefinition();
                tier.id = p.tier();
                tier.priority = ++priority;
                EasyVipConfig.tiers.list.put(tier.id, tier);
            }
            var registry = new PlayerVipRegistry(UUID.randomUUID());
            var expiry = new HashMap<String, Long>();
            var low = plans.getFirst();
            var high = plans.getLast();
            VipPurchaseRules.apply(registry, low.tier(), 30L, 100L);
            VipPurchaseRules.apply(registry, high.tier(), 30L, 100L);
            VipPurchaseRules.apply(registry, low.tier(), 30L, 105L);
            registry.getVips().forEach((id,v) -> expiry.put(id,v.getExpiryTime()));
            assertTrue(registry.getVips().get(high.tier()).isActive());
            assertEquals(160L, expiry.get(low.tier()));
            assertEquals(130L, expiry.get(high.tier()));
            assertEquals(Set.of("mare_diario","mare","aurora_diario","aurora"), plans.stream()
                    .filter(p -> p.active(expiry, 129L)).flatMap(p -> p.kits().stream()).collect(java.util.stream.Collectors.toSet()));
            assertFalse(high.active(expiry,130L));
            assertTrue(low.active(expiry,130L));
            assertFalse(low.active(expiry,160L));
            expiry.put(plans.get(1).tier(), -1L);
            assertEquals(6, plans.stream().filter(p -> p.active(expiry,129L)).flatMap(p -> p.kits().stream()).distinct().count());
        } finally {
            EasyVipConfig.tiers.list.clear();
            EasyVipConfig.tiers.list.putAll(before);
        }
    }

    @Test void rejectsDuplicateKitAndMismatchedItems() throws Exception {
        var config = plans();
        config.get(2).getAsJsonObject().addProperty("weekly","mare");
        assertThrows(IllegalArgumentException.class, () -> CentralPlan.parse(config));
        var benefits = JsonParser.parseString("""
            {"kits":[{"comando":"mare_diario","horas":24,"itens":[{"item":"minecraft:cyan_carpet","quantidade":4}]}]}
            """).getAsJsonObject();
        var items = Map.of("minecraft:cyan_carpet",4);
        assertTrue(CentralPlan.matches(benefits,"mare_diario",86400000L,items));
        assertFalse(CentralPlan.matches(benefits,"mare",86400000L,items));
        assertFalse(CentralPlan.matches(benefits,"mare_diario",86400L,items));
        assertFalse(CentralPlan.matches(benefits,"mare_diario",86400000L,Map.of("minecraft:cyan_carpet",3)));
    }

    @Test void simultaneousConfirmationConsumesOneReview() {
        var review = new CentralShop.Review("test@example.invalid","sku",new JsonObject());
        assertEquals(1,IntStream.range(0,100).parallel().filter(i -> review.consume()).count());
        assertFalse(review.consume());
    }

    @Test void activationRequiresExactContentsAndZeroInterval() {
        var benefits = JsonParser.parseString("""
            {"kits":[{"comando":"mare_ativacao","horas":0,"itens":[{"item":"minecraft:diamond","quantidade":8}]}]}
            """).getAsJsonObject();
        var items = Map.of("minecraft:diamond",8);
        assertTrue(CentralPlan.matches(benefits,"mare_ativacao",0L,items));
        assertFalse(CentralPlan.matches(benefits,"mare_ativacao",86400000L,items));
        assertFalse(CentralPlan.matches(benefits,"mare_ativacao",0L,Map.of("minecraft:diamond",7)));
        benefits.getAsJsonArray("kits").get(0).getAsJsonObject().addProperty("comando","mare_diario");
        assertFalse(CentralPlan.matches(benefits,"mare_diario",0L,items));
    }
}

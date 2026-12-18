package br.com.pedrodalben.easyvip.fabric;

import br.com.pedrodalben.easyvip.webstore.CentralPlan;
import java.util.List;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VipBenefitPresentationTest {
    private CentralPlan plan(String tier) {
        return new CentralPlan("sku", "bmc_vip_" + tier + "_v1", "minecraft:paper", 0, List.of("daily", "weekly"));
    }

    @Test void comparisonShowsTheCorrectUtilityAndTerritoryForEachPlan() {
        String mare = String.join(" | ", VipCentral.benefitLines(plan("mare")));
        String farol = String.join(" | ", VipCentral.benefitLines(plan("farol")));
        String aurora = String.join(" | ", VipCentral.benefitLines(plan("aurora")));
        assertTrue(mare.contains("+20 chunks") && mare.contains("30 min") && mare.contains("+2 anúncios"));
        assertFalse(mare.contains("/fly"));
        assertTrue(farol.contains("+40 chunks") && farol.contains("15 min") && farol.contains("2 reparos/dia"));
        assertTrue(aurora.contains("+100 chunks") && aurora.contains("5 min") && aurora.contains("/fly") && aurora.contains("5 reparos/dia"));
    }

    @Test void longAuroraBenefitsAreSplitForThePhoneWithoutLosingAnyLine() {
        var lines = Arrays.asList(VipCentral.benefitLines(plan("aurora"),
                "R$ 69,90 / 30 dias · 1000 homes", "[Aurora] no chat"));
        var parts = PhoneBridge.splitDescription(lines);
        assertTrue(parts.size() > 1);
        assertTrue(parts.stream().allMatch(part -> part.length() <= 110));
        assertEquals(String.join(" • ", lines), String.join(" • ", parts));
        assertEquals("primeira •  • última", String.join(" • ", PhoneBridge.splitDescription(List.of("primeira", "", "última"))));
        assertThrows(IllegalArgumentException.class, () -> PhoneBridge.splitDescription(List.of("x".repeat(241))));
    }
}

package br.com.pedrodalben.easyvip.fabric;

import br.com.pedrodalben.easyvip.webstore.CentralPlan;
import com.google.gson.JsonObject;
import java.lang.reflect.Method;
import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import br.com.pedrodalben.easyvip.service.VipService;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

final class VipKits {
    private static Method inspect, claim;
    static void bind(List<CentralPlan> plans) {
        inspect = claim = null;
        try {
            Class<?> type = Class.forName("com.pedrodalben.bigbangessentials.kits.KitManager");
            var ids = new HashSet<String>();
            for (var plan : plans) {
                ids.addAll(plan.kits());
                if (!activation(plan).isBlank()) ids.add(activation(plan));
            }
            VipService.activationDelivery = VipKits::deliver;
            type.getMethod("requireInventoryOnly", Set.class).invoke(null, ids);
            claim = type.getMethod("claimKit", ServerPlayer.class, String.class);
            inspect = type.getMethod("inspectKit", ServerPlayer.class, String.class);
        } catch (ReflectiveOperationException | LinkageError missing) {
            System.err.println("[EasyVip] Ponte de kits indisponível. Confira a versão do Essentials.");
        }
    }
    static String activation(CentralPlan plan) {
        var tier = EasyVipConfig.tiers.list.get(plan.tier());
        return tier == null ? "" : tier.activationKit;
    }

    static ItemStack prepared(ServerPlayer player, String id, ItemStack original) {
        var copy = original.copy();
        if ("aurora_ativacao".equals(id) && copy.is(Items.DIAMOND_PICKAXE)) {
            copy.enchant(player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                    .getHolderOrThrow(Enchantments.EFFICIENCY), 4);
        }
        return copy;
    }

    // PaidVipActivation owns the durable dispatch marker. Never claim a periodic kit here.
    private static boolean deliver(ServerPlayer player, EasyVipConfig.VipTierDefinition tier) {
        var kit = get(player, tier.activationKit);
        if (!kit.id().endsWith("_ativacao") || kit.interval() != 0 || kit.items().isEmpty()
                || kit.items().size() != tier.activationStacks || !player.isAlive()
                || player.isSpectator() || !player.serverLevel().getServer().isSameThread()) return false;
        var stacks = kit.items().stream().map(stack -> prepared(player, kit.id(), stack)).toList();
        if (stacks.stream().anyMatch(ItemStack::isEmpty)) return false;
        boolean overflow = false;
        for (var stack : stacks) {
            while (!stack.isEmpty()) {
                var part = stack.split(stack.getMaxStackSize());
                player.getInventory().add(part);
                if (!part.isEmpty()) {
                    overflow = true;
                    if (player.drop(part, false, true) == null) return false;
                }
            }
        }
        player.containerMenu.broadcastChanges();
        player.sendSystemMessage(Component.literal(overflow
                ? "Kit de ativação entregue. Recolha agora os itens que caíram no chão!"
                : "Kit de ativação entregue no inventário."));
        return true;
    }

    record Kit(String id,List<ItemStack> items,long interval,long remaining,String state) {
        boolean matches(JsonObject offer) {
            if (offer == null || items.isEmpty()) return false;
            Map<String,Integer> counts = new HashMap<>();
            for (ItemStack stack : items) {
                if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) return false;
                counts.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Math::addExact);
            }
            return CentralPlan.matches(offer.getAsJsonObject("benefits"), id, interval, counts);
        }
        boolean ready() { return state.equals("ready"); }
    }
    @SuppressWarnings("unchecked")
    static Kit get(ServerPlayer player,String id) {
        try {
            if (inspect != null) {
                var data = (Map<String,Object>)inspect.invoke(null,player,id);
                if (("bigbangessentials.kits."+id).equals(data.get("permission")))
                    return new Kit(id,(List<ItemStack>)data.get("items"),(long)data.get("interval"),
                            (long)data.get("remaining"),(String)data.get("state"));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {}
        return new Kit(id,List.of(),0,0,"Serviço indisponível");
    }
    static String give(ServerPlayer p,String id) {
        try { return (String)claim.invoke(null,p,id); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e) { return "Confira a retirada antes de repetir."; }
    }
}

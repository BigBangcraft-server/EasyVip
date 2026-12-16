package br.com.pedrodalben.easyvip.fabric;

import br.com.pedrodalben.easyvip.webstore.CentralPlan;
import com.google.gson.JsonObject;
import java.lang.reflect.Method;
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
            for (var plan : plans) ids.addAll(plan.kits());
            type.getMethod("requireInventoryOnly", Set.class).invoke(null, ids);
            claim = type.getMethod("claimKit", ServerPlayer.class, String.class);
            inspect = type.getMethod("inspectKit", ServerPlayer.class, String.class);
        } catch (ReflectiveOperationException | LinkageError missing) {
            System.err.println("[EasyVip] Ponte de kits indisponível. Confira a versão do Essentials.");
        }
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

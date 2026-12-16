package br.com.pedrodalben.easyvip.fabric;

import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VipKitsTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void incompleteKitIsRejectedAndOnlyOverflowDrops() throws Exception {
        var tier = new EasyVipConfig.VipTierDefinition();
        tier.activationKit = "mare_ativacao";
        var player = mock(ServerPlayer.class);
        var level = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var inventory = mock(Inventory.class);
        player.containerMenu = mock(AbstractContainerMenu.class);
        when(player.serverLevel()).thenReturn(level);
        when(level.getServer()).thenReturn(server);
        when(server.isSameThread()).thenReturn(true);
        when(player.isAlive()).thenReturn(true);
        when(player.getInventory()).thenReturn(inventory);
        var original = new ItemStack(Items.DIAMOND, 8);
        var kit = new VipKits.Kit(tier.activationKit, List.of(original), 0, 0, "Sem permissão para este kit");
        var deliver = VipKits.class.getDeclaredMethod("deliver", ServerPlayer.class, EasyVipConfig.VipTierDefinition.class);
        deliver.setAccessible(true);
        try (var bridge = mockStatic(VipKits.class, CALLS_REAL_METHODS)) {
            bridge.when(() -> VipKits.get(player,tier.activationKit)).thenReturn(kit);
            tier.activationStacks = 2;
            assertEquals(false, deliver.invoke(null, player, tier));
            verifyNoInteractions(inventory);
            tier.activationStacks = 1;
            when(player.drop(any(ItemStack.class),eq(false),eq(true))).thenReturn(mock(ItemEntity.class));
            for (int space : new int[]{0,3,8}) {
                doAnswer(call -> {
                    call.getArgument(0,ItemStack.class).shrink(space);
                    return space > 0;
                }).when(inventory).add(any(ItemStack.class));
                assertEquals(true, deliver.invoke(null, player, tier));
                assertEquals(8, original.getCount());
                verify(player, times(space == 8 ? 0 : 1)).drop(
                        argThat(item -> item.is(Items.DIAMOND) && item.getCount() == 8 - space),eq(false),eq(true));
            }
            verify(player,times(2)).drop(any(ItemStack.class),eq(false),eq(true));
        }
    }
}

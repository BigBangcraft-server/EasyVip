package br.com.pedrodalben.easyvip.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import br.com.pedrodalben.easyvip.webstore.CentralMenus;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VipPhoneActionsTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void phoneChoicesRequireAValidSessionAndConsumeTheWholePage() throws Exception {
        var session = mock(VipCentral.class);
        var menus = mock(CentralMenus.class);
        var player = mock(ServerPlayer.class);
        set(session, "menus", menus);
        set(session, "player", player);
        when(menus.caption(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        when(menus.layout(anyString())).thenReturn("{}");
        var page = new VipPage(session, "home", "VIPs", null, false);
        var calls = new AtomicInteger();
        page.add(0, Items.EMERALD, "Escolha", calls::incrementAndGet);
        page.add(1, Items.PAPER, "Outra escolha", calls::incrementAndGet);
        String first = page.metadata.getString("vip_button_0");
        String other = page.metadata.getString("vip_button_1");
        when(session.valid()).thenReturn(false, true, true, true);
        page.acceptPhone(first);
        assertEquals(0, calls.get());
        page.acceptPhone(first);
        page.acceptPhone(first);
        page.acceptPhone(other);
        assertEquals(1, calls.get());
    }

    @Test void privateDataPreviewsAndTimedPagesDoNotUseThePublicPhoneProtocol() throws Exception {
        var session = mock(VipCentral.class);
        var menus = mock(CentralMenus.class);
        set(session, "menus", menus);
        set(session, "player", mock(ServerPlayer.class));
        when(menus.caption(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        when(menus.layout(anyString())).thenReturn("{}");
        assertFalse(PhoneBridge.open(new VipPage(session, "contact", "Contato", null, true)));
        var preview = new VipPage(session, "preview", "Itens", null, false);
        preview.previews = 1;
        assertFalse(PhoneBridge.open(preview));
        var timed = new VipPage(session, "kits", "Kits", null, false);
        timed.timed = true;
        assertFalse(PhoneBridge.open(timed));
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = VipCentral.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}

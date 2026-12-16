package br.com.pedrodalben.easyvip.webstore;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CentralActionsTest {
    @Test void onlyCurrentConnectionAndPageCanInvokeTheRegisteredChoice() {
        var player = new Object();
        var old = new CentralActions<>(player, false);
        var current = new CentralActions<>(player, false);
        var count = new AtomicInteger();
        String oldButton = old.bind(false, ignored -> fail());
        String claim = current.bind(false, ignored -> count.incrementAndGet());
        String cancel = current.bind(false, ignored -> fail());
        assertNull(current.take(new Object(), claim));
        assertNull(current.take(player, oldButton));
        assertNull(current.take(player, UUID.randomUUID().toString()));
        assertNull(current.take(player, "1"));
        assertNull(current.take(player, claim + ":extra"));
        assertFalse(current.consumed());
        assertEquals(0, count.get());
        current.take(player, claim).run();
        assertTrue(current.consumed());
        assertNull(current.take(player, claim));
        assertNull(current.take(player, cancel));
        assertEquals(1, count.get());
    }

    @Test void concurrentChoicesCanOnlyCommitOneOperation() {
        var player = new Object();
        var page = new CentralActions<>(player, true);
        var claims = new AtomicInteger();
        String first = page.bind(false, ignored -> claims.incrementAndGet());
        String second = page.bind(false, ignored -> claims.incrementAndGet());
        IntStream.range(0, 128).parallel().forEach(i -> {
            var operation = page.take(player, i % 2 == 0 ? first : second);
            if (operation != null) operation.run();
        });
        assertEquals(1, claims.get());
    }

    @Test void expiryUsesOnlyServerTime() {
        for (boolean confidential : new boolean[] {false, true}) {
            var time = new AtomicLong();
            var player = new Object();
            var page = new CentralActions<>(player, confidential, time::get);
            String token = page.bind(false, ignored -> fail());
            time.set(TimeUnit.MINUTES.toNanos(confidential ? 3 : 10));
            assertTrue(page.expired());
            assertNull(page.take(player, token));
        }
    }

    @Test void onlyTheFormAcceptsAnEnvelopeForStoreValidation() {
        var player = new Object();
        var page = new CentralActions<>(player, true);
        var sent = new AtomicReference<String>();
        String submit = page.bind(true, sent::set);
        String back = page.bind(false, ignored -> fail());
        String envelope = "A".repeat(100) + "==--" + "B".repeat(24);
        assertNull(page.take(player, back + ":" + envelope));
        assertNull(page.take(player, submit));
        assertNull(page.take(player, submit + ":mail@example.invalid"));
        assertNull(page.take(player, submit + ":" + "X".repeat(2048)));
        assertNull(page.take(player, submit + ":" + envelope + ":extra"));
        page.take(player, submit + ":" + envelope).run();
        assertEquals(envelope, sent.get());
        assertNull(page.take(player, submit + ":" + envelope));
    }

    @Test void callbackFailureDoesNotReopenThePage() {
        var player = new Object();
        var page = new CentralActions<>(player, true);
        String token = page.bind(false, ignored -> { throw new IllegalStateException(); });
        assertThrows(IllegalStateException.class, page.take(player, token)::run);
        assertNull(page.take(player, token));
    }
}

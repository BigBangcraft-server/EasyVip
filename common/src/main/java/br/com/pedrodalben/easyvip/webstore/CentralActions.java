package br.com.pedrodalben.easyvip.webstore;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** One server-owned menu. No slot, price, product or player is parsed from a click. */
public final class CentralActions<T> {
    private static final Pattern CONTACT = Pattern.compile("[A-Za-z0-9+/=_-]{32,2000}");
    private record Button(boolean needsContact, Consumer<String> execute) {}

    private final T connection;
    private final Map<String,Button> buttons = new HashMap<>();
    private final LongSupplier nanos;
    private final long created;
    private final long lifetime;
    private boolean consumed;

    public CentralActions(T connection, boolean confidential) {
        this(connection, confidential, System::nanoTime);
    }

    CentralActions(T connection, boolean confidential, LongSupplier nanos) {
        this.connection = Objects.requireNonNull(connection);
        this.nanos = nanos;
        this.created = nanos.getAsLong();
        this.lifetime = TimeUnit.MINUTES.toNanos(confidential ? 3 : 10);
    }

    public String bind(boolean needsContact, Consumer<String> execute) {
        String token = UUID.randomUUID().toString();
        buttons.put(token, new Button(needsContact, Objects.requireNonNull(execute)));
        return token;
    }

    public boolean expired() { return nanos.getAsLong() - created >= lifetime; }
    public synchronized boolean consumed() { return consumed; }

    /** Burn every choice on this page before dispatch, even if the operation fails. */
    public synchronized Runnable take(T sender, String message) {
        if (sender != connection || consumed || expired() || message == null
                || message.length() < 36 || message.length() > 2048) return null;
        Button button = buttons.get(message.substring(0, 36));
        if (button == null) return null;
        if (!button.needsContact() && message.length() != 36) return null;
        String contact = "";
        if (button.needsContact()) {
            if (message.length() <= 37 || message.charAt(36) != ':') return null;
            contact = message.substring(37);
            if (!CONTACT.matcher(contact).matches()) return null;
        }
        consumed = true;
        buttons.clear();
        String sealed = contact;
        return () -> button.execute().accept(sealed);
    }
}

package br.com.pedrodalben.easyvip.webstore;

import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import com.google.gson.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Blocking operations. Called on the bounded Fabric worker, never on the game thread. */
public record CentralShop(UUID owner, String username, String auth) {
    public CentralShop {
        Objects.requireNonNull(auth);
    }

    public static String text(JsonObject data, String key) {
        return data.has(key) && data.get(key).isJsonPrimitive() ? data.get(key).getAsString() : "";
    }

    private JsonObject request(String path, JsonObject body) throws Exception {
        body.addProperty("minecraft_uuid", owner.toString());
        body.addProperty("minecraft_username", username);
        body.addProperty("auth_method", auth);
        return ShopService.request(path, body);
    }

    private void checkOwner(JsonObject response) {
        if (!owner.toString().equals(text(response, "minecraft_uuid"))
                || !EasyVipConfig.fulfillment.serverId.equals(text(response, "server_id"))) throw new SecurityException();
    }

    public static String failureMessage(Throwable reason) {
        if (reason instanceof ShopService.ShopException problem && problem.code!=null) {
            return switch (problem.code) {
                case "catalog_changed", "legal_acceptance_required" -> "Preço ou documentos alterados. Revise a oferta.";
                case "invalid_history" -> "Histórico desatualizado. Abra Minhas compras novamente.";
                case "stale_attempt", "pix_unavailable", "invalid_display" -> "Atualize o pedido em Minhas compras.";
                case "purchase_rate_limited" -> "Aguarde antes de fazer outra compra.";
                case "identity_unavailable" -> "Confira o vínculo da conta em Como ativar.";
                default -> "Compra indisponível. Consulte Minhas compras.";
            };
        }
        return "Serviço indisponível. Confira Minhas compras antes de repetir um pagamento.";
    }

    public JsonObject catalog() throws Exception {
        if (!EasyVipConfig.webstore.shopEnabled) throw new IllegalStateException();
        return request("catalog", new JsonObject());
    }

    public String link() throws Exception {
        String value = text(request("link", new JsonObject()), "code");
        if (value.isBlank() || value.length() > 128) throw new SecurityException();
        return value;
    }

    public JsonObject history(JsonObject filters) throws Exception {
        var result = request("purchases/history", filters.deepCopy());
        checkOwner(result);
        return result;
    }

    public String protect(String challenge, JsonObject view) throws Exception {
        var body = new JsonObject();
        body.addProperty("challenge", challenge);
        body.add("view", view);
        String ticket = text(request("presentation", body), "ticket");
        if (ticket.isBlank() || ticket.length() > 32768) throw new SecurityException();
        return ticket;
    }

    public String contact(String action, String sealed) throws Exception {
        var body = new JsonObject();
        body.addProperty("action", action);
        body.addProperty("contact", sealed);
        String email = text(request("presentation", body), "email");
        if (!ShopService.validEmail(email)) throw new SecurityException();
        return email;
    }

    public static boolean channel(JsonObject catalog, String channel) {
        var config = EasyVipConfig.webstore;
        return config.shopEnabled && ShopService.privateCommandLogging
                && ("pix".equals(channel) && config.shopPixEnabled || "link".equals(channel) && config.shopLinkEnabled)
                && catalog.getAsJsonArray("payment_channels").contains(new JsonPrimitive(channel));
    }

    /** Created only after explicit plan selection and a protected email submission. */
    public static final class Review {
        private final long deadline = System.currentTimeMillis() + 180_000L;
        private final String requestId = UUID.randomUUID().toString();
        private final AtomicBoolean submitted = new AtomicBoolean();
        private final String email;
        private final String sku;
        private final JsonObject catalog;

        public Review(String email, String sku, JsonObject catalog) {
            this.email = email;
            this.sku = sku;
            this.catalog = catalog.deepCopy();
        }

        public String masked() { return ShopService.maskEmail(email); }
        public boolean consume() { return System.currentTimeMillis() < deadline && submitted.compareAndSet(false, true); }
    }

    public JsonObject submit(Review review, String channel) throws Exception {
        var product = EasyVipConfig.fulfillment.products.get(review.sku);
        if (!review.consume() || !WebStoreFulfillmentService.isAvailable() || !channel(review.catalog, channel)
                || product == null || !ShopService.validProduct(product) || product.autoActivate) throw new IllegalStateException();
        JsonObject body = new JsonObject();
        body.addProperty("channel", channel);
        body.addProperty("request_id", review.requestId);
        body.addProperty("sku", review.sku);
        body.addProperty("email", review.email);
        body.addProperty("catalog_revision", text(review.catalog, "catalog_revision"));
        var ids = new JsonArray();
        for (var doc : review.catalog.getAsJsonArray("legal_documents")) ids.add(doc.getAsJsonObject().get("id"));
        body.add("accepted_legal_document_ids", ids);
        ShopLedger.remember(review.requestId, owner, username, auth, review.sku);
        var order = request("checkouts", body);
        checkOwner(order);
        if (!review.sku.equals(text(order, "sku"))) throw new SecurityException();
        ShopLedger.update(review.requestId, order);
        return order;
    }

    public JsonObject order(String id) throws Exception {
        var body = new JsonObject();
        body.addProperty("order_id", id);
        var rows = request("purchases/query", body).getAsJsonArray("purchases");
        if (rows.size() != 1) throw new SecurityException();
        var order = rows.get(0).getAsJsonObject();
        checkOwner(order);
        if (!id.equals(text(order, "order_id"))) throw new SecurityException();
        ShopLedger.update(order);
        return order;
    }

    public JsonObject pix(JsonObject order) throws Exception {
        checkOwner(order);
        if (!"pending_payment".equals(text(order, "status")) || !"pix".equals(text(order, "channel"))
                || !order.get("pix_ready").getAsBoolean()) throw new SecurityException();
        var body = new JsonObject();
        body.addProperty("attempt_id", text(order, "attempt_id"));
        var result = request("pix", body);
        checkOwner(result);
        for (String key : List.of("order_id", "attempt_id", "amount_cents", "order_number")) {
            if (text(order,key).isBlank() || !text(order,key).equals(text(result,key))) throw new SecurityException();
        }
        if (!ShopService.withinPaymentDeadline(result, Instant.now())) throw new SecurityException();
        PixBitmap.colors(text(result,"map_bits"));
        return result;
    }

    public String activation(String id) throws Exception {
        var order = order(id);
        if (!Set.of("paid","delivery_pending","partially_delivered","delivered").contains(text(order, "status")))
            throw new SecurityException();
        for (var value : order.getAsJsonArray("items")) {
            var item = value.getAsJsonObject();
            if ("ready".equals(text(item,"status")) && item.get("code_ready").getAsBoolean())
                return Objects.requireNonNull(ShopLedger.code(owner, text(order, "order_number")));
        }
        throw new IllegalStateException();
    }
}

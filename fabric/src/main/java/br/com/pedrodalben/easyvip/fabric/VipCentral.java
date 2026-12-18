package br.com.pedrodalben.easyvip.fabric;

import br.com.pedrodalben.easyvip.command.ShopCommands;
import br.com.pedrodalben.easyvip.config.EasyVipConfig;
import br.com.pedrodalben.easyvip.persistence.PersistenceManager;
import br.com.pedrodalben.easyvip.persistence.SqlDatabaseManager;
import br.com.pedrodalben.easyvip.platform.PermissionBridge;
import br.com.pedrodalben.easyvip.webstore.*;
import com.google.gson.*;
import com.mojang.brigadier.CommandDispatcher;
import java.nio.file.*;
import java.text.NumberFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import net.minecraft.commands.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.*;
import static br.com.pedrodalben.easyvip.webstore.CentralShop.text;

final class VipCentral {
    private static CentralMenus current;
    private static BiConsumer<ServerPlayer,String> sendTab;
    final CentralMenus menus;
    static List<CentralPlan> plans = List.of();
    // Respawning replaces ServerPlayer. Only the display handshake and open limit survive it.
    private static final Map<ServerGamePacketListenerImpl,String> clients = new IdentityHashMap<>();
    private static final Map<ServerGamePacketListenerImpl,Long> lastOpen = new IdentityHashMap<>();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));
    private static ThreadPoolExecutor pool;
    private static boolean alias;
    private static JsonObject cached;
    private static long cacheUntil;
    private static CompletableFuture<JsonObject> loading;
    final ServerPlayer player;
    final String challenge;
    final CentralShop shop;
    private final MinecraftServer server;
    final VipCommerce commerce;
    JsonObject catalog;
    private Map<String,Long> expires = Map.of();
    private int operation;

    private static Path menuFile(MinecraftServer server) {
        return server.getServerDirectory().resolve("config/easyvip/vip-menus.json");
    }

    private static boolean knownItem(String id) {
        return BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id));
    }

    private static CentralMenus initialMenus(MinecraftServer server) throws java.io.IOException {
        Path file = menuFile(server);
        if (Files.notExists(file)) {
            try (var in = VipCentral.class.getResourceAsStream("/vip-menus.json")) {
                Files.copy(Objects.requireNonNull(in), file);
            }
        }
        try {
            return CentralMenus.load(file, VipCentral::knownItem);
        } catch (java.io.IOException | IllegalArgumentException invalid) {
            System.err.println("[EasyVip] vip-menus.json inválido. Usando o modelo interno. Confira /easyvip menus validate.");
            return CentralMenus.load(VipCentral.class.getResourceAsStream("/vip-menus.json"), VipCentral::knownItem);
        }
    }

    @SuppressWarnings("unchecked")
    static void start(MinecraftServer server) {
        stop();
        if (!"bigmoncraft".equals(EasyVipConfig.fulfillment.serverId)) return;
        try {
            Path file = server.getServerDirectory().resolve("config/easyvip/vip-central.json");
            if (Files.notExists(file)) {
                try (var in = VipCentral.class.getResourceAsStream("/vip-central.json")) {
                    Files.copy(Objects.requireNonNull(in), file);
                }
            }
            var config = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (!config.get("enabled").getAsBoolean() || !"bigmoncraft".equals(text(config,"server"))) return;
            var list = CentralPlan.parse(config.getAsJsonArray("plans"));
            VipKits.bind(list);
            current = initialMenus(server);
            sendTab = (BiConsumer<ServerPlayer,String>) Class.forName("com.pedrodalben.bigminecraftaddons.menu.VipWire")
                .getMethod("listenV3",BiConsumer.class)
                .invoke(null,(BiConsumer<ServerPlayer,String>)VipCentral::message);
            alias = config.has("alias") && config.get("alias").getAsBoolean();
            pool = new ThreadPoolExecutor(3,3,0L,TimeUnit.SECONDS,new ArrayBlockingQueue<>(48),
                    task -> { Thread t = new Thread(task,"EasyVip-Central"); t.setDaemon(true); return t; });
            plans = list;
            registerAlias(server.getCommands().getDispatcher());
        } catch (Exception | LinkageError failure) {
            System.err.println("[EasyVip] Central VIP indisponível. Verifique vip-central.json e Addons. "+failure.getClass().getSimpleName());
        }
    }

    static void stop() {
        if (pool != null) pool.shutdownNow();
        PhoneBridge.clear();
        clients.keySet().forEach(connection -> ShopService.privateDisplay(connection.getPlayer().getUUID(),false));
        current = null; sendTab = null;
        clients.clear(); lastOpen.clear(); plans = List.of(); cached = null; loading = null; alias=false;
    }

    static void quit(ServerPlayer p) { PhoneBridge.forget(p); clients.remove(p.connection); lastOpen.remove(p.connection); ShopService.privateDisplay(p.getUUID(),false); }

    static void message(ServerPlayer p,String input) {
        if (plans.isEmpty() || input == null || input.length() > 2048 || p.hasDisconnected()
                || p.getServer() == null || !p.getServer().isSameThread()
                || p.connection == null || p.connection.getPlayer() != p) return;
        if (!clients.containsKey(p.connection)) {
            if (input.length() == 64 && input.matches("[0-9a-f]{64}")) {
                clients.put(p.connection,input);
                ShopService.privateDisplay(p.getUUID(),true);
                sendTab.accept(p, current.tab());
            }
            return;
        }
        if (p.containerMenu instanceof VipPage.Panel panel) panel.accept(p, input);
    }

    static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("easyvip").then(Commands.literal("central")
                .requires(src -> !plans.isEmpty() && allowed(src)).executes(ctx -> open(ctx.getSource().getPlayerOrException()))));
        dispatcher.register(Commands.literal("easyvip").then(Commands.literal("menus")
                .requires(src -> !plans.isEmpty() && managesMenus(src))
                .then(Commands.literal("validate").executes(ctx -> reloadMenus(ctx.getSource(), false)))
                .then(Commands.literal("reload").executes(ctx -> reloadMenus(ctx.getSource(), true)))));
        registerAlias(dispatcher);
    }

    private static boolean managesMenus(CommandSourceStack src) {
        if (src.getEntity() instanceof ServerPlayer player)
            return PermissionBridge.hasPermission(player, "easyvip.admin");
        return src.getEntity() == null && src.hasPermission(4);
    }

    private static int reloadMenus(CommandSourceStack src, boolean apply) {
        if (!managesMenus(src) || plans.isEmpty() ||
                src.getEntity() instanceof ServerPlayer p && ShopCommands.authentication(p) == null) return 0;
        MinecraftServer server = src.getServer();
        CentralMenus next;
        try {
            next = CentralMenus.load(menuFile(server), VipCentral::knownItem);
        } catch (java.io.IOException | IllegalArgumentException e) {
            String why = e instanceof IllegalArgumentException ? e.getMessage() : "leitura ou sintaxe JSON";
            src.sendFailure(Component.literal("vip-menus.json inválido (" + why + "). Modelo anterior preservado."));
            return 0;
        }
        if (apply) {
            for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                if (PhoneBridge.page(online) != null) {
                    PhoneBridge.dismiss(online);
                    online.sendSystemMessage(Component.literal("Central VIP atualizada. Reabra o menu. Confira pedidos em Minhas compras."));
                }
            }
            current = next;
            for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                if (online.containerMenu instanceof VipPage.Panel) {
                    online.closeContainer();
                    online.sendSystemMessage(Component.literal("Central VIP atualizada. Reabra o menu. Confira pedidos em Minhas compras."));
                }
                if (clients.containsKey(online.connection)) sendTab.accept(online, next.tab());
            }
        }
        src.sendSuccess(() -> Component.literal(apply ? "Menus VIP recarregados." : "vip-menus.json válido."), false);
        return 1;
    }

    private static void registerAlias(CommandDispatcher<CommandSourceStack> dispatcher) {
        if (alias && dispatcher.getRoot().getChild("vips") == null) {
            dispatcher.register(Commands.literal("vips").requires(src -> alias && allowed(src))
                    .executes(ctx -> open(ctx.getSource().getPlayerOrException())));
        }
    }
    static boolean allowed(CommandSourceStack src) {
        return src.getEntity() instanceof ServerPlayer p && PermissionBridge.hasPermission(p,"easyvip.use");
    }

    static int open(ServerPlayer p) {
        if (ShopCommands.authentication(p) == null || !PermissionBridge.hasPermission(p,"easyvip.use")) return 0;
        if (plans.isEmpty() || VipPage.type() == null || !clients.containsKey(p.connection)) {
            p.sendSystemMessage(Component.literal("Central indisponível. Use /viptime, /kits, /easyvip compras ou /easyvip comprar."));
            return 1;
        }
        long now = System.currentTimeMillis();
        if (now-lastOpen.getOrDefault(p.connection,0L)<750) return 0;
        lastOpen.put(p.connection,now);
        ShopCommands.hideMap(p);
        var session = new VipCentral(p);
        session.page("loading","Consultando seus VIPs…",null).open();
        session.load(() -> {
            session.catalog = now < cacheUntil ? cached : null;
            session.home();
            if (session.catalog == null) session.loadCatalog();
        });
        return 1;
    }

    VipCentral(ServerPlayer p) {
        player=p;
        menus=current;
        server=p.getServer();
        challenge=clients.get(p.connection);
        shop=new CentralShop(p.getUUID(),p.getGameProfile().getName(),ShopCommands.authentication(p));
        commerce=new VipCommerce(this);
    }
    boolean valid() {
        return menus == current && !plans.isEmpty() && challenge.equals(clients.get(player.connection)) && player.isAlive() && !player.hasDisconnected()
                && server.getPlayerList().getPlayer(shop.owner())==player
                && shop.auth().equals(ShopCommands.authentication(player))
                && PermissionBridge.hasPermission(player,"easyvip.use")
                && "bigmoncraft".equals(EasyVipConfig.fulfillment.serverId);
    }

    void loadCatalog() {
        if (loading == null) {
            try {
                var request = CompletableFuture.supplyAsync(() -> {
                    try { return shop.catalog(); } catch (Exception e) { return null; }
                },pool);
                loading=request;
                request.thenAcceptAsync(data -> {
                    if (loading != request) return;
                    cached=data; cacheUntil=System.currentTimeMillis()+60_000L; loading=null;
                },server);
            } catch (RejectedExecutionException ignored) { return; }
        }
        if (loading == null) { catalog=cached; return; }
        loading.thenAcceptAsync(data -> {
            if (data==null || !valid()) return;
            catalog=data;
            VipPage shown = player.containerMenu instanceof VipPage.Panel panel ? panel.page : PhoneBridge.page(player);
            if (shown != null && shown.session == this && shown.page.equals("home") && !shown.actions.consumed()) home();
        },server);
    }

    <T> void work(Callable<T> task,Consumer<T> success) {
        int op=++operation;
        var origin=player.containerMenu;
        String phoneOrigin=PhoneBridge.current(player);
        try {
            CompletableFuture.supplyAsync(() -> {
                try { return task.call(); } catch (Exception e) { throw new CompletionException(e); }
            },pool).orTimeout(25,TimeUnit.SECONDS).whenCompleteAsync((data,err) -> {
                if (op!=operation || player.containerMenu!=origin || !PhoneBridge.same(player,phoneOrigin) || !valid()) return;
                if (err==null) {
                    try { success.accept(data); return; }
                    catch (RuntimeException | LinkageError failure) { /* fail closed */ }
                }
                Throwable reason=err instanceof CompletionException ? err.getCause() : err;
                error(CentralShop.failureMessage(reason));
            },server);
        } catch (RejectedExecutionException busy) { error("Serviço ocupado. Tente novamente."); }
    }

    void load(Runnable next) {
        work(() -> {
            Map<String,Long> result=new HashMap<>();
            var reg=PersistenceManager.isSqlMode() ? SqlDatabaseManager.readPlayerVips(shop.owner())
                    : PersistenceManager.getPlayerVips(shop.owner());
            if (reg!=null) reg.getVips().forEach((tier,record)->result.put(tier,record.getExpiryTime()));
            return result;
        }, data->{ expires=data; next.run(); });
    }

    private void reopen() {
        // A throttled refresh gets a new page. Never reset an accepted action.
        if (open(player) == 0 && valid()) home();
    }

    void error(String note) {
        var page=page("notice","Central VIP",this::home);
        page.add(0,Items.BARRIER,note,null);
        page.configured(1,"history",commerce::history);
        page.configured(2,"refresh",this::reopen);
        page.open();
    }
    VipPage page(String key,String title,Runnable back) { return new VipPage(this,key,title,back,false); }
    static String date(long value) { return value<0?"Sem vencimento":DATE.format(Instant.ofEpochMilli(value))+" BRT"; }
    static String money(JsonObject obj,String key) {
        return NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR")).format(java.math.BigDecimal.valueOf(obj.get(key).getAsLong(),2));
    }
    static Item icon(CentralPlan plan) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(plan.icon())).orElse(Items.CHEST);
    }
    boolean owns(CentralPlan plan) {
        return EasyVipConfig.tiers.list.containsKey(plan.tier()) && plan.active(expires,System.currentTimeMillis());
    }
    List<CentralPlan> owned() {
        return plans.stream().filter(this::owns).sorted(Comparator.comparingInt(CentralPlan::priority).reversed()).toList();
    }
    static String benefits(JsonObject offer) {
        return offer==null?"Loja indisponível":money(offer,"price_cents")+" / "+text(offer,"duration_days")+" dias · "+
            text(offer.getAsJsonObject("benefits"),"homes")+" homes";
    }
    static String territoryBenefit(CentralPlan plan) {
        return switch (plan.tier()) {
            case "bmc_vip_mare_v1" -> "+20 chunks · 3 carregados online";
            case "bmc_vip_farol_v1" -> "+40 chunks · 10 carregados online";
            case "bmc_vip_aurora_v1" -> "+100 chunks · 20 carregados online";
            default -> "";
        };
    }
    static List<String> utilityBenefits(CentralPlan plan) {
        return switch (plan.tier()) {
            case "bmc_vip_mare_v1" -> List.of("/craft · /nv · /hat",
                    "/feed · /pokeheal · /back: 30 min", "Mercado Pokémon: +2 anúncios");
            case "bmc_vip_farol_v1" -> List.of("/craft · /nv · /hat",
                    "/feed · /pokeheal · /back: 15 min", "Baú próprio · bigorna · cortador",
                    "/pc Pokémon: 10 min", "2 reparos/dia · mercado: +5 anúncios");
            case "bmc_vip_aurora_v1" -> List.of("/craft · /nv · /hat",
                    "/feed · /pokeheal · /back: 5 min", "Baú próprio · bigorna · cortador",
                    "/pc Pokémon: 2 min", "5 reparos/dia · mercado: +10 anúncios",
                    "/fly · ferraria · rebolo · tear · cartografia");
            default -> List.of();
        };
    }
    static String[] benefitLines(CentralPlan plan,String... extra) {
        var lines = new ArrayList<String>();
        lines.add(territoryBenefit(plan));
        lines.addAll(utilityBenefits(plan));
        lines.addAll(List.of(extra));
        return lines.toArray(String[]::new);
    }
    static String[] usageLines(ServerPlayer player) {
        try {
            Object raw = Class.forName("com.pedrodalben.bigbangessentials.vip.VipRuntime")
                    .getMethod("status",ServerPlayer.class).invoke(null,player);
            if (!(raw instanceof Map<?,?> values) || values.isEmpty()) return new String[]{"Estado indisponível."};
            var lines = new ArrayList<String>();
            for (var entry : new String[][] {{"feed","/feed"},{"pokeheal","/pokeheal"},{"back","/back"},{"pokemon_pc","/pc"}}) {
                if (!(values.get(entry[0]) instanceof Number number)) continue;
                long seconds = (number.longValue()+999)/1000;
                lines.add(entry[1]+": "+(seconds<=0?"pronto":seconds/60+" min "+seconds%60+" s"));
            }
            if (values.get("repairs_limit") instanceof Number limit && limit.longValue()>0
                    && values.get("repairs_remaining") instanceof Number remaining)
                lines.add("Reparos restantes: "+remaining.longValue()+"/"+limit.longValue());
            lines.add("Clique para atualizar.");
            return lines.toArray(String[]::new);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            return new String[]{"Estado indisponível no momento."};
        }
    }
    boolean consistent(CentralPlan plan,JsonObject offer) {
        String activation = VipKits.activation(plan);
        return offer!=null && (activation.isBlank() || VipKits.get(player,activation).matches(offer))
                && plan.kits().stream().allMatch(id->VipKits.get(player,id).matches(offer));
    }
    void home() {
        var active=owned();
        var page=page("home","VIPs",null);
        if (active.isEmpty()) page.configured(0,"welcome",null);
        else {
            long count=active.stream().mapToLong(plan -> plan.kits().stream().filter(id -> {
                var kit=VipKits.get(player,id);
                var offer=plan.offer(catalog);
                return kit.ready() && (offer==null || kit.matches(offer));
            }).count()).sum();
            var main=active.getFirst();
            page.add(0,icon(main),"["+main.name()+"] · "+count+" de "+active.size()*2+" kits disponíveis",()->kits(""),
                    "Vence em "+date(expires.get(main.tier())),"Ver todos os prazos e retirar");
            page.decorate(0,main.color(),expires.get(main.tier()));
        }
        page.configured(1,"kits",()->load(()->kits("")));
        page.configured(2,"history",commerce::history);
        page.configured(3,"compare",this::compare);
        page.configured(4,"help",this::help);
        int i=9;
        for (var plan:plans) {
            page.add(i,icon(plan),plan.name()+" · Ver benefícios",()->plan(plan,this::home),benefits(plan.offer(catalog)),
                    "["+plan.name()+"] no chat",owns(plan)?"Vence em "+date(expires.get(plan.tier())):"Diário + semanal");
            page.decorate(i++,plan.color(),0);
        }
        page.add(20,Items.OAK_SIGN,"VIP não libera a whitelist",null,"VIPs ativos somam chunks e carregamentos. Vale o maior limite de homes.");
        page.configured(21,"refresh",this::reopen);
        page.refreshAt=active.stream().mapToLong(p->expires.get(p.tier())).filter(t->t>0).min().orElse(Long.MAX_VALUE);
        page.refresh=()->load(this::home);
        page.open();
    }
    void help() {
        var page=page("help","Como ativar",this::home);
        page.configured(0,"purchases_help",commerce::history);
        page.configured(1,"link",()->commerce.link(this::help));
        page.configured(2,"overlap",null);
        page.open();
    }

    void compare() {
        var page=page("compare","Comparar planos",this::home);
        int i=0;
        for (var plan:plans) {
            page.add(i,icon(plan),plan.name(),()->plan(plan,this::compare),benefitLines(plan,benefits(plan.offer(catalog)),"["+plan.name()+"] no chat"));
            page.decorate(i,plan.color(),0);
            for (int k=0;k<2;k++) {
                String id=plan.kits().get(k);
                var kit=VipKits.get(player,id);
                page.add(9+9*k+i,icon(plan),plan.name()+" · "+kitName(plan,id),()->preview(plan,id,0,this::compare),
                        kit.items().isEmpty()?kit.state():"Ver itens · "+kit.interval()/3600000L+" h");
            }
            i++;
        }
        page.open();
    }
    String kitName(CentralPlan plan,String id) {
        var offer=plan.offer(catalog);
        if (offer!=null) for (var value:offer.getAsJsonObject("benefits").getAsJsonArray("kits")) {
            var kit=value.getAsJsonObject();
            if (id.equals(text(kit,"comando"))) return text(kit,"nome");
        }
        return id;
    }
    void plan(CentralPlan plan,Runnable back) {
        var p=page("plan",plan.name(),back);
        var offer=plan.offer(catalog);
        Runnable here=()->plan(plan,back);
        p.add(0,icon(plan),"VIP "+plan.name(),null,benefits(offer),"Sufixo ["+plan.name()+"]",
                owns(plan)?"Vence em "+date(expires.get(plan.tier())):"Prazo a partir da ativação");
        p.decorate(0,plan.color(),0);
        String activation = VipKits.activation(plan);
        if (!activation.isBlank()) {
            p.add(3,Items.ENDER_CHEST,"Ativação · 30 dias",()->preview(plan,activation,0,here),
                    benefitLines(plan,"Esvazie o inventário. Excedente cai no chão!",
                            "Diário · use o ticket na mão principal no Farol"));
        }
        p.add(4,Items.PAPER,"Regras das vantagens",null,
                "Atividades especiais podem bloquear comandos.",
                "Tempos: vale o melhor VIP ativo.",
                "Reparos e anúncios não são somados.",
                "Chunks e carregamentos são somados.",
                "Renovar não reinicia os tempos de espera.");
        if (!owned().isEmpty()) p.add(5,Items.CLOCK,"Seus tempos de uso",here,usageLines(player));
        int i=0;
        for (String id:plan.kits()) {
            VipKits.Kit kit=VipKits.get(player,id);
            boolean ok=!kit.items().isEmpty() && (offer==null || kit.matches(offer));
            p.add(1+i,Items.CHEST,(i==0?"Diário · ":"Semanal · ")+kitName(plan,id),ok?()->preview(plan,id,0,here):null,
                    ok?"Ver todos · "+kit.interval()/3600000L+" h":"Conteúdo indisponível");
            if (ok) for (int j=0;j<Math.min(9,kit.items().size());j++) p.preview(9+9*i+j,kit.items().get(j));
            i++;
        }
        p.configured(27,"compare",this::compare);
        boolean buy=consistent(plan,offer) && WebStoreFulfillmentService.isRunning() && (CentralShop.channel(catalog,"pix") || CentralShop.channel(catalog,"link"));
        p.add(28,Items.EMERALD,buy?(owns(plan)?"Renovar ":"Comprar ")+plan.name():"Compra indisponível",
                buy?()->commerce.begin(plan,here):null,"VIP não libera a whitelist.");
        if (buy) p.highlight(28);
        p.open();
    }
    void preview(CentralPlan plan,String id,int index,Runnable back) {
        var kit=VipKits.get(player,id);
        var offer=plan.offer(catalog);
        if (kit.items().isEmpty() || offer!=null && !kit.matches(offer)) { error("Conteúdo em atualização"); return; }
        var p=page("preview",plan.name()+" / "+kitName(plan,id),back);
        if (id.equals(VipKits.activation(plan))) {
            p.add(0,Items.ENDER_CHEST,"Automático por ativação",null,"O excedente cai no chão.");
        } else p.add(0,Items.CLOCK,"A cada "+kit.interval()/3600000L+" h",null,owns(plan)?"Retire em Meus kits":"Requer VIP "+plan.name());
        int first=index*36;
        for(int j=0;j<36 && first+j<kit.items().size();j++) p.preview(9+j,VipKits.prepared(player,id,kit.items().get(first+j)));
        if (kit.items().size()>36) p.paginate(index+1,index>0?()->preview(plan,id,index-1,back):null,
                first+36<kit.items().size()?()->preview(plan,id,index+1,back):null);
        p.open();
    }
    void kits(String notice) {
        var p=page("kits","Meus kits",this::home);
        List<CentralPlan> active=owned();
        if (!notice.isBlank()) p.add(0,Items.PAPER,notice,null);
        if (active.isEmpty()) {
            boolean expired = plans.stream().anyMatch(plan -> expires.containsKey(plan.tier()));
            p.add(1,Items.CHEST,expired ? "VIP expirado" : "Você precisa de um VIP válido",this::compare,"Conheça os planos");
        }
        int row=0;
        long next=Long.MAX_VALUE;
        for (var plan:active) {
            int start=9+row++*9;
            long end=expires.get(plan.tier());
            if (end>0) next=Math.min(next,end);
            p.add(start,icon(plan),plan.name()+" · Renovar",()->plan(plan,()->kits("")),"Vence em "+date(end));
            p.decorate(start,plan.color(),end);
            int col=1;
            for(String id:plan.kits()) {
                var kit=VipKits.get(player,id);
                var offer=plan.offer(catalog);
                String name=kitName(plan,id);
                boolean ok=offer==null || kit.matches(offer);
                p.add(start+col,Items.CHEST,(col==1?"Diário · ":"Semanal · ")+name,()->preview(plan,id,0,()->kits("")),"Ver itens");
                int action=start+col+1;
                String state=kit.ready()?"Resgatar agora":"Em espera".equals(kit.state())?"Disponível em":kit.state();
                p.add(action,kit.ready()?Items.EMERALD:Items.CLOCK,!ok?"Conteúdo em atualização":state,
                        ok && kit.ready()?()->confirm(plan,kit):null,name);
                long at=kit.remaining()>0?System.currentTimeMillis()+kit.remaining():0;
                if (at>0) next=Math.min(next,at);
                p.decorate(action,plan.color(),at);
                if(ok && kit.ready()) p.highlight(action);
                col+=2;
            }
        }
        p.configured(40,"check_kits",()->load(()->kits("")));
        p.refreshAt=next;
        p.refresh=()->load(()->kits(""));
        p.open();
    }
    void confirm(CentralPlan plan,VipKits.Kit shown) {
        var p=page("claim","Confirmar retirada",()->kits(""));
        p.add(0,icon(plan),kitName(plan,shown.id()),null,"Novo prazo de "+shown.interval()/3600000L+" h. Outros kits não mudam.");
        for(int i=0;i<Math.min(36,shown.items().size());i++) p.preview(9+i,shown.items().get(i));
        p.add(1,Items.EMERALD,"Confirmar retirada",()->load(()->{
            if(!owns(plan)) { kits("VIP expirado"); return; }
            if (!plan.kits().contains(shown.id())) { kits("Kit indisponível"); return; }
            var fresh=VipKits.get(player,shown.id());
            if (!fresh.ready()) { kits(fresh.state()); return; }
            if(fresh.interval()!=shown.interval() || fresh.items().size()!=shown.items().size()) { kits("Kit atualizado. Revise novamente."); return; }
            for(int i=0;i<fresh.items().size();i++) if(!ItemStack.matches(fresh.items().get(i),shown.items().get(i))) {
                kits("Kit atualizado. Revise novamente."); return;
            }
            String result=VipKits.give(player,shown.id());
            kits("ok".equals(result)?"Kit "+kitName(plan,shown.id())+" recebido!":result);
        }));
        p.configured(2,"cancel",()->kits(""));
        p.open();
    }
}

package br.com.pedrodalben.easyvip.fabric;

import br.com.pedrodalben.easyvip.service.KeyService;
import br.com.pedrodalben.easyvip.webstore.*;
import com.google.gson.*;
import java.time.Instant;
import java.util.*;
import net.minecraft.world.item.Items;
import static br.com.pedrodalben.easyvip.webstore.CentralShop.text;
import static br.com.pedrodalben.easyvip.fabric.VipCentral.*;

final class VipCommerce {
    private final VipCentral s;
    private final CentralShop shop;
    private final List<String> cursors = new ArrayList<>();
    private static final String[] FILTERS={"all","pending","paid","closed","review"};
    private static final String[] LABELS={"Todas","Pendentes","Pagas","Encerradas","Em análise"};
    private static final String[] ORIGINS={"all","game","web"};
    private static final String[] SOURCES={"Todas","Jogo","Site"};
    private static final int[] DAYS={0,30,90,365};
    private int filter,origin,period,product,index;

    VipCommerce(VipCentral session) { s=session; shop=s.shop; }
    private VipPage page(String id,String title,Runnable back) { return new VipPage(s,id,title,back,true); }

    void link(Runnable back) {
        s.work(shop::link, code -> {
            var p=page("link","Vincular ao site",back);
            p.add(0,Items.NAME_TAG,"Código pessoal · "+code,null,
                    "Abra Perfis Minecraft no site e digite o código. Não compartilhe com ninguém.");
            p.add(2,Items.BOOK,"Abrir Perfis Minecraft",null);
            p.view.addProperty("url2","https://bigbangcraft.com.br/minecraft_profiles");
            p.open();
        });
    }

    void begin(CentralPlan plan, Runnable back) {
        s.work(shop::catalog, data -> {
            s.catalog=data;
            var offer=plan.offer(data);
            if (!s.consistent(plan,offer)) { s.error("A oferta mudou. Confira os kits e o preço."); return; }
            var form=page("contact","Dados da compra",back);
            form.view.addProperty("input",true);
            form.add(0,icon(plan),plan.name()+" · "+benefits(offer),null,
                    "Informe seu e-mail para receber a confirmação. Ele não será enviado pelo chat.");
            form.add(1,Items.ARROW,"Continuar",()->{
                String sealed=form.contact;
                s.work(()->shop.contact(form.action,sealed), email -> {
                    var review=new CentralShop.Review(email,plan.sku(),data);
                    review(plan,data,review,back);
                });
            });
            form.add(2,Items.BARRIER,"Cancelar",back);
            form.open();
        });
    }

    private void review(CentralPlan plan,JsonObject catalog,CentralShop.Review review,Runnable back) {
        var p=page("review","Revisar compra",back);
        var offer=plan.offer(catalog);
        if (!s.consistent(plan,offer)) { s.error("Oferta indisponível"); return; }
        p.add(0,icon(plan),"VIP "+plan.name()+" · "+benefits(offer),null,
                shop.username()+" · BigMonCraft · "+review.masked(),"O prazo começa ao ativar. VIP não libera a whitelist.",
                "Planos diferentes correm juntos e acumulam kits. Vale o maior limite de homes.",
                "Ao pagar, você aceita os documentos abaixo.");
        int slot=9;
        for(var value:catalog.getAsJsonArray("legal_documents")) {
            JsonObject doc=value.getAsJsonObject();
            String path=text(doc,"path");
            if (!Set.of("/termos-de-uso","/politica-de-privacidade","/politica-de-reembolso","/politica-de-chargeback","/documentos-legais").contains(path)) {
                s.error("Documentos indisponíveis."); return;
            }
            p.add(slot,Items.BOOK,text(doc,"title"),null,text(doc,"version"));
            p.view.addProperty("url"+slot++, "https://bigbangcraft.com.br"+path);
        }
        if (slot==9) { s.error("Documentos indisponíveis."); return; }
        for (String channel:List.of("pix","link")) {
            if (!CentralShop.channel(catalog,channel)) continue;
            boolean pix=channel.equals("pix");
            p.add(pix?20:21,pix?Items.EMERALD:Items.PAPER,pix?"Aceitar e pagar com Pix":"Aceitar e pagar por link",()->{
                if(!s.consistent(plan,plan.offer(catalog))) { s.error("Revise os benefícios novamente."); return; }
                s.work(()->shop.submit(review,channel),order->order(text(order,"order_id"),true));
            });
        }
        p.add(22,Items.BARRIER,"Cancelar",back);
        p.open();
    }

    void history() {
        index=0;
        cursors.clear();
        cursors.add("");
        list();
    }
    private void list() {
        if (cursors.isEmpty()) { history(); return; }
        var args=new JsonObject();
        args.addProperty("filter",FILTERS[filter]);
        args.addProperty("origin",ORIGINS[origin]);
        args.addProperty("days",DAYS[period]);
        if(product>0) args.addProperty("sku",plans.get(product-1).sku());
        if(index>0) args.addProperty("cursor",cursors.get(index));
        s.work(()->shop.history(args),data->{
            var p=page("history","Minhas compras",s::home);
            p.add(0,Items.HOPPER,LABELS[filter],()->{ filter=(filter+1)%FILTERS.length; history(); });
            p.add(1,Items.COMPASS,"Origem · "+SOURCES[origin],()->{ origin=(origin+1)%ORIGINS.length; history(); });
            p.add(2,Items.CLOCK,period==0?"Todo o período":DAYS[period]+" dias",()->{period=(period+1)%DAYS.length; history();});
            p.add(3,Items.CHEST,product==0?"Todos os planos":plans.get(product-1).name(),()->{product=(product+1)%(plans.size()+1); history();});
            p.add(4,Items.PAPER,"Atualizar",this::history);
            int slot=9;
            for(var value:data.getAsJsonArray("purchases")) {
                var row=value.getAsJsonObject();
                String id=text(row,"order_id");
                String label=status(text(row,"status"));
                if (fulfillable(row)) {
                    if (row.get("used").getAsBoolean()) label="Ativado";
                    else if(row.get("ready").getAsBoolean()) label="Disponível para ativar";
                }
                p.add(slot++,Items.BOOK,product(row)+" · "+money(row,"amount_cents"),()->order(id,false),
                        date(ms(row,"created_at")),source(row)+" · "+label,text(row,"number")+" · Detalhes");
            }
            if(slot==9) p.add(9,Items.PAPER,"Nenhuma compra encontrada",null);
            String cursor=text(data,"next_cursor");
            p.paginate(index+1,index==0?null:()->{index--; list();},cursor.isBlank()?null:()->{
                cursors.subList(index+1,cursors.size()).clear(); cursors.add(cursor); index++; list();
            });
            p.open();
        });
    }

    private static String source(JsonObject row) {
        return ("game".equals(text(row,"origin"))?"Jogo":"Site")+" · "+("pix".equals(text(row,"channel"))?"Pix":"Link");
    }
    private static String product(JsonObject row) {
        return text(row,"name").isBlank()?text(row,"sku"):text(row,"name");
    }
    private static long ms(JsonObject obj,String key) { return Instant.parse(text(obj,key)).toEpochMilli(); }
    private static boolean fulfillable(JsonObject obj) {
        return Set.of("paid","delivered","delivery_pending","partially_delivered").contains(text(obj,"status"));
    }
    private static String status(String key) {
        return switch(key) {
            case "pending_payment" -> "Aguardando pagamento";
            case "payment_processing" -> "Pagamento em análise";
            case "paid","delivery_pending","partially_delivered" -> "Pagamento confirmado · Preparando entrega";
            case "delivered" -> "Entregue";
            case "cancelled" -> "Cancelado";
            case "expired" -> "Expirado";
            case "refunded" -> "Reembolsado";
            case "revoked" -> "Revogado";
            case "failed" -> "Falha no pagamento";
            default -> "Em análise";
        };
    }

    record Details(JsonObject summary,JsonObject live,JsonObject pix,String local) {}
    private Details read(String id,boolean display) throws Exception {
        JsonObject args=new JsonObject();
        args.addProperty("order_id",id);
        var summary=shop.history(args).getAsJsonObject("purchase");
        var live=shop.order(id);
        if(!id.equals(text(summary,"order_id")) || !text(summary,"number").equals(text(live,"order_number"))
                || !text(summary,"amount_cents").equals(text(live,"amount_cents"))) throw new SecurityException();
        JsonObject pix=display && live.get("pix_ready").getAsBoolean()?shop.pix(live):null;
        return new Details(summary, live, pix, ShopLedger.state(shop.owner(),text(summary,"number")));
    }
    private void order(String id,boolean display) {
        refreshOrder(id,display,null,null);
    }

    private void refreshOrder(String id,boolean display,Details previous,VipPage existing) {
        s.work(()->read(id,display),details->{
            if (previous!=null && previous.equals(details) && s.player.containerMenu instanceof VipPage.Panel panel
                    && panel.page==existing && System.currentTimeMillis()-panel.opened<150_000L) {
                existing.refreshAt=System.currentTimeMillis()+15_000L;
                return;
            }
            var info=details.summary();
            var live=details.live();
            boolean pix=details.pix()!=null;
            var p=page(pix?"pix":"order",pix?"Pagamento Pix":"Detalhes do pedido",this::list);
            String state=text(live,"status");
            boolean paid=fulfillable(live);
            boolean used=paid && ("used".equals(details.local()) || info.get("used").getAsBoolean());
            boolean ready=paid && !used && info.get("ready").getAsBoolean() && "ready".equals(details.local());
            String label=used?"Ativado":ready?"Pronto para ativar":status(state);
            if (state.equals("pending_payment") && text(live,"preference_state").equals("analyzing")) label="Pagamento em análise";
            p.add(0,Items.BOOK,product(info)+" · "+money(info,"amount_cents"),null,
                    text(info,"number")+" · "+source(info),date(ms(info,"created_at")),label);
            if(pix || state.equals("pending_payment") && ShopService.validCheckoutUrl(text(live,"checkout_url"))) {
                p.view.addProperty("payment_order",id);
                p.view.addProperty("payment_attempt",text(live,"attempt_id"));
            }
            if(pix) {
                long end=ms(details.pix(),"expires_at");
                p.view.addProperty("bits",text(details.pix(),"map_bits"));
                p.view.addProperty("expires",end);
                p.view.addProperty("amount",money(info,"amount_cents"));
                p.add(1,Items.CLOCK,"Expira em "+date(end),null,"Confira o valor e o recebedor no aplicativo do banco.");
            } else if(state.equals("pending_payment")) {
                if(live.get("pix_ready").getAsBoolean()) p.add(1,Items.MAP,"Ver QR Code",()->order(id,true));
                else if(ShopService.validCheckoutUrl(text(live,"checkout_url"))) {
                    p.add(1,Items.EMERALD,"Continuar pagamento",null);
                    p.view.addProperty("url1",text(live,"checkout_url"));
                    p.view.addProperty("expires",ms(live,"expires_at"));
                } else p.add(1,Items.CLOCK,"Aguardando atualização da loja",null);
            }
            if (ready) {
                p.add(2,Items.EMERALD,"Ativar VIP",()->activate(id,info));
                p.add(3,Items.CLOCK,"Ativar depois",this::list);
            }
            p.add(4,Items.COMPASS,"Verificar pagamento",()->order(id,display));
            p.add(5,Items.BOOK,"Minhas compras",this::list);
            if(!pix) {
                int slot=9;
                for(var e:info.getAsJsonArray("events")) {
                    var event=e.getAsJsonObject();
                    p.add(slot++,Items.PAPER,status(text(event,"status")),null,date(ms(event,"at")));
                }
            }
            if(!used && !ready && (state.equals("pending_payment") || state.equals("payment_processing") || paid)) {
                p.refreshAt=System.currentTimeMillis()+15_000;
                p.refresh=()->refreshOrder(id,display,details,p);
            }
            p.open();
        });
    }

    private void activate(String id,JsonObject info) {
        var p=page("activation","Confirmar ativação",()->order(id,false));
        p.add(0,Items.BOOK,product(info),null,"A ativação inicia ou estende a validade.",
                "Planos diferentes correm ao mesmo tempo e acumulam kits.");
        p.add(1,Items.EMERALD,"Confirmar ativação",()->s.work(()->shop.activation(id),code->{
            var before=s.player.containerMenu;
            KeyService.redeemKeyAsync(s.player,code,true).whenCompleteAsync((result,error)->{
                if(!s.valid() || s.player.containerMenu!=before) return;
                if(error!=null || result!=KeyService.RedeemResult.SUCCESS) s.error("Ativação não confirmada. Consulte Minhas compras.");
                else s.load(()->s.kits("VIP ativado!"));
            },s.player.getServer());
        }));
        p.add(2,Items.BARRIER,"Cancelar",this::list);
        p.open();
    }
}

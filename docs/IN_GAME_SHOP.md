# Compras dentro do jogo e pela Webstore

O EasyVip 1.4.2 usa o mesmo fluxo no Forge, NeoForge e Fabric, para Minecraft 1.21.1 e Java 21.

## BigMonCraft

No servidor `bigmoncraft`, a sessão é reconhecida pelo EasyLogin passivo após o login no lobby. Use `/easyvip vincular` ou `/link` para gerar o código do perfil e `/easyvip lojaweb` para abrir a vitrine. Compras no site exigem um perfil verificado nesse servidor. A chave de uso único só fica disponível após a confirmação assinada da entrega. Ela é vinculada ao jogador e pode ser ativada com `/easyvip use SUA-CHAVE`. O prazo do VIP começa no resgate. Chaves pagas com `delivery_mode=activation_key` não usam o prazo de expiração de chaves promocionais.

A confirmação altera somente o item pendente da própria origem. A regressão `bigMonCraftWebsiteKeyIsReadyAfterSignedCompletionEvenBeforeHistoryPolling` usa HTTP local assinado e SQL em memória para testar a entrega antes da consulta de histórico, a titularidade e o bloqueio de reuso.

## Fluxo do jogador

1. Abra `/easyvip comprar`. Passe o mouse nos produtos para ver o preço, a duração e os benefícios configurados.
2. Selecione um produto e digite o e-mail no chat. O EasyVip intercepta a mensagem e mostra somente um endereço mascarado na confirmação.
3. Abra os documentos legais no menu, revise os dados e confirme. O jogo fornece o link HTTPS para pagar no Mercado Pago. `/easyvip voltar` troca o produto e `/easyvip cancelar` descarta uma seleção antes do envio.
4. A compra pelo jogo fica disponível para pagamento por 24 horas. `/easyvip compras` mostra o histórico de pedidos iniciados no jogo e deixa de oferecer pagamento quando o prazo termina.
5. Após a aprovação, o código pessoal fica disponível por e-mail e em `/easyvip codigo <pedido>`. Use `/easyvip ativar <pedido>` para resgatá-lo. Quando `confirm_before_use = true`, finalize com `/easyvip confirm`.

Uma compra direta no site pode ativar o VIP automaticamente quando o servidor configura `auto_activate = true` no SKU. A mesma opção mantém a compra pelo jogo no fluxo de código. O site continua sendo o ponto de pagamento e de consulta dos pedidos feitos no próprio site.

## Configuração por servidor

Em `config/easyvip`, mantenha a URL HTTPS da Webstore, o identificador do servidor, a persistência SQL e as credenciais de fulfillment já provisionadas. Deixe `shop_enabled` desligado até configurar o destino e os SKUs na Store. O jogador precisa de uma sessão autenticada e da permissão `easyvip.use`.

Mescle as chaves abaixo ao `webstore.toml`. Use o SKU exato e a duração cadastrada na Store.

```toml
shop_enabled = true
shop_use_menus = true
shop_pix_enabled = true
shop_link_enabled = true

[shop_commands]
comprar = "comprar"
confirmar = "confirmar"
pagarpix = "pagarpix"
pix = "pix"
fecharpix = "fecharpix"
trocarpagamento = "trocarpagamento"
compras = "compras"
cancelar = "cancelar"

[shop_menus]
catalog = ""
review = ""

[products.vip_estelar_30d]
shop_enabled = true
auto_activate = true
type = "vip"
tier_id = "vip_estelar"
duration = "30d"
max_uses = 1
bind_to_player = true
shop_icon = "minecraft:amethyst_shard"
shop_lore = ["Kit Estelar na ativação", "Acesso ao kit diário Estelar"]

[products.vip_cosmico_30d]
shop_enabled = true
auto_activate = true
type = "vip"
tier_id = "vip_cosmico"
duration = "30d"
max_uses = 1
bind_to_player = true
shop_icon = "minecraft:nether_star"
shop_lore = ["Kit Cósmico na ativação", "Acesso ao kit diário Cósmico"]
```

`shop_messages.toml` contém os títulos, botões, avisos e estados da loja. As mensagens de ativação e expiração ficam em `tiers.toml` e `messages.toml`. `shop_use_menus = false` usa ações clicáveis no chat. Um mod de menus pode chamar `/easyvip menu <SKU>` e `/easyvip confirmar`. Se ele aceitar comandos enviados pelo console, preencha os gatilhos `catalog` e `review` com o comando de abrir a tela para `%player%` e autorize o prefixo em `common.toml`. Deixe os gatilhos vazios para usar o inventário do EasyVip.

No `tiers.toml`, defina o grupo e os comandos que o servidor já oferece. Use uma lista por ação. O exemplo usa apenas comandos do Minecraft.

```toml
[vips.vip_estelar]
display_name = "Estelar"
priority = 10
luckperms_group = "vip_estelar"
activation_min_free_slots = 1

[vips.vip_estelar.commands]
activate = ["give %player% minecraft:gold_ingot 2"]
expire = []

[vips.vip_cosmico]
display_name = "Cósmico"
priority = 20
luckperms_group = "vip_cosmico"
activation_min_free_slots = 1

[vips.vip_cosmico.commands]
activate = ["give %player% minecraft:diamond 2", "xp add %player% 20 levels"]
expire = []
```

Inclua na allowlist de `common.toml` os prefixos usados nos comandos, como `give` e `xp add`. Para kits e XP de outros mods, use os comandos reais deles na lista do VIP. Os comandos de ativação são disparados a cada compra. O envio aguarda o jogador estar online e ter os espaços configurados no inventário.

## LuckPerms e prazos

- O EasyVip inclui o jogador em todos os grupos dos VIPs válidos. A compra de outro nível abre um prazo próprio e a renovação soma tempo apenas ao VIP comprado.
- Use pesos crescentes e configure os prefixos com prioridades correspondentes no LuckPerms. O mod que exibe o chat ou a lista de jogadores precisa ler o prefixo do LuckPerms. Veja um exemplo com Estelar e Cósmico abaixo.
- Em configurações antigas, remova comandos que fazem `parent set` ou retiram o grupo anterior quando a tag troca. Se quiser aplicar a prioridade do EasyVip também a comandos como `/easyvip info`, use `force_highest_priority_as_active = true` e `allow_player_active_selection = false` em `common.toml`.

```text
/lp group vip_estelar setweight 10
/lp group vip_estelar meta addprefix 10 "&e[Estelar] "
/lp group vip_cosmico setweight 20
/lp group vip_cosmico meta addprefix 20 "&b[Cósmico] "
/lp group default permission set easyvip.use true
```

## Homologação e suporte

Instale o JAR do carregador correto, preserve `config/easyvip` e confira `/easyvip config validate` e `/easyvip admin webstore status`. Teste com um SKU de homologação no jogo e no site antes de habilitar o destino em produção. Confira também a captura de chat em mods de auditoria e proxies que gravam mensagens diretamente.

O direito ao VIP e a reserva da recompensa são gravados em SQL por item do pedido. Uma reentrega da mesma confirmação não soma dias nem cria outra reserva. Em caso de falha ou interrupção durante os comandos, a entrega fica para revisão no log e em `easyvip_paid_vip_activations`, para evitar repetir itens ou XP já entregues. Use o identificador do item do pedido para verificar a ocorrência. Rode uma instância ativa por identificador de servidor do fulfillment.

Após um reembolso de compra pelo jogo, a Store envia o bloqueio do código ao servidor. Assistência manual continua necessária para benefícios já entregues. Manter o mapeamento local de um produto que saiu de venda permite concluir compras já pagas.

## Pix no jogo

A revisão do menu nativo oferece Pix e link quando a Webstore autoriza os dois e os respectivos canais estão habilitados em `webstore.toml`. A revisão usa os slots 14 e 16. A loja antiga continua com link no slot 15. Após a captura privada do e-mail, o botão Pix envia `pagarpix <review_id>`. Para pagar no navegador, o botão de link envia `confirmar <review_id>`. Em menus externos mantenha o identificador da revisão atual.

O QR é um mapa virtual privado enviado ao cliente vanilla. Olhe para baixo e aguarde as notificações desaparecerem. Agache ou troque de slot para fechar. Em `/easyvip compras`, clique na ação do Pix para reabrir a mesma cobrança. A troca só prossegue após o encerramento confirmado pela Webstore. Se restarem menos de 30 minutos para mudar de link para Pix, revise e aceite a compra nova para obter mais 24 horas.

A aprovação pelo jogo inicia a emissão da chave pessoal. A ativação e as recompensas aguardam o resgate, inclusive quando o produto admite ativação automática no site. Os textos de revisão, aprovação, mapa e resgate ficam em `shop_messages.toml`. Reserve as credenciais do Mercado Pago à Webstore.

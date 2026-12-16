# Central VIP do BigMonCraft

## Para o jogador

Abra a Central do Treinador com a tecla configurada no modpack (B por padrão) e entre em **VIPs**. Também é possível usar `/easyvip central` ou `/vips` se o alias estiver livre. Voltar e Esc retornam uma etapa. Central volta ao menu do treinador. Fechar sai da tela.

- **Comparar** mostra o preço, o prazo e o limite total de homes. Abra um plano e escolha o diário ou semanal para conferir os itens, quantidades e descrições. Ver os itens é gratuito.
- **Meus kits** reúne os planos válidos. Maré e Aurora juntos liberam Brisa, Enseada, Crepúsculo e Observatório. Com os três planos, são seis kits. Vale o maior limite de homes. Cada retirada inicia o próprio prazo, de 24 ou 168 horas. Guarde os itens se faltar espaço e use **Verificar novamente**.
- **Comprar** e **Renovar** pedem o e-mail em um formulário privado. Confira o personagem, o servidor, os documentos e o preço. Somente a confirmação final com Pix ou link solicita a cobrança. A compra não libera a whitelist. A ativação inicia 30 dias ou estende o mesmo plano. Planos diferentes vencem independentemente.
- **Minhas compras** mostra pedidos do jogo e do site vinculados ao personagem neste servidor. Clique nos filtros para alternar situação, origem, período e plano. Use Anterior e Próximo. Abra o pedido para ver detalhes, pagamento pendente, entrega e ativação. Em caso de dúvida, atualize o pedido antes de tentar comprar de novo.
- **Pix** aparece no menu. Confira o valor e o recebedor no banco antes de pagar. Ampliar QR ocupa a tela e Esc reduz a imagem. Fechar a tela não cancela o pedido. A entrega só permite ativação após a confirmação da loja e a liberação da chave local.
- Para comprar pelo site, use **Como ativar → Vincular ao site** e informe o código pessoal em Perfis Minecraft. Não compartilhe sua tela ou o código. Comandos antigos continuam disponíveis, inclusive `/vip <chave>`, `/viptime`, `/easyvip use`, `/easyvip comprar` e `/easyvip compras`.

## Instalação e contrato

Usar Fabric 1.21.1, Java 21 e Addons com `service_v1` e `vip_action_v1` dos dois lados. EasyVip e BigBangEssentials ficam no servidor. Preserve EasyLogin, SQL, LuckPerms, o filtro de comandos sensíveis e o fulfillment assinado. Em `webstore.toml`, confira `fulfillment.server_id = "bigmoncraft"`, URL HTTPS da loja, canais de pagamento e os SKUs pessoais de uso único com `auto_activate = false`. Mantenha os termos publicados e as ofertas habilitadas no painel.

O primeiro início nesse servidor instala [vip-central.json](vip-central.json) em `config/easyvip`, se ausente. Edite somente o arquivo externo e reinicie para aplicar. `enabled` controla a Central e `alias` controla a tentativa de registrar `/vips`. O menu principal usa `/easyvip central`. Sem a ponte, usar o catálogo e os comandos tradicionais. Clientes com interface antiga devem ser atualizados junto com o servidor.

1. Cada entrada associa SKU, tier, ícone, cor, kit diário e semanal. Nomes e prioridades vêm de `tiers.toml`. Confira os sufixos e limites no LuckPerms. Não herde grupos com kits extras. Só conceda `bigbangessentials.kits.<id>` ao grupo correto. No Essentials configure `useExternalPermissions` para o ambiente que usa LuckPerms e confirme o adaptador ativo no log.
2. A loja assina preço, dias, homes, kits e documentos. A lista é compartilhada por até 60 segundos. O servidor relê a oferta na compra e a loja verifica a revisão no aceite. Não altere os SKUs para contornar uma divergência de itens. Corrija a origem e reabra a Central.
3. A ponte lê cópias de ItemStack, permissão e tempos em milissegundos. A retirada usa o KitManager no servidor, inclusive pelo comando tradicional. A Central relê os VIPs, compara o conteúdo, confirma espaço total e persiste a retirada antes de aplicar os slots. Sem loja, o resgate de kits válidos continua disponível. Sem Essentials compatível, não há prévia, compra nem retirada pela Central.
4. A confirmação usa o registro de pedidos existente e um identificador por revisão. O pagamento é verificado a cada 15 segundos enquanto os detalhes estão abertos. Um resultado ambíguo exige conciliação por pedido. Não reemita uma chave nem remova o prazo de um kit sem conferir os registros e o inventário persistido. Uma queda entre salvar o prazo e gravar os dados do jogador pode exigir correção manual.

## Dados privados e operação

O EasyVip usa os POST assinados da loja, incluindo `shop/purchases/history` e `shop/presentation` sob `/api/v1/minecraft/`. Os cursores duram 30 minutos, usam oito pedidos por página e ficam vinculados a jogador, servidor e filtros. A consulta trata apenas compras próprias vinculadas. Pedidos sem vínculo comprovável e presentes não são atribuídos por nome ou e-mail. O detalhe inclui até 40 eventos de situação.

O Addons guarda um segredo aleatório por conexão e envia seu hash ao servidor. A loja cifra a tela por até três minutos. O cliente apresenta o segredo e o ticket diretamente em `https://bigbangcraft.com.br/api/v1/minecraft/vip/display`, sem redirecionamento. O formulário devolve ao jogo um contato cifrado ligado ao UUID e à ação. Só o EasyVip autenticado obtém o e-mail para o checkout. A chave de ativação nunca precisa ser enviada à tela. A loja confere a tentativa atual ao entregar o QR.

A segurança depende do proxy, da autenticação da sessão, da máquina do jogador e da proteção entre proxy e backend. O hash reduz exposição a leitura passiva e não autentica sozinho uma conexão adulterada. Restringir o backend ao proxy autorizado. Verificar TLS, encaminhamento de IP e esquema HTTPS, limitação de requisições e ausência de corpos de pedido em logs de proxy, APM e ferramentas de suporte. Não registrar e-mails, QR, tickets, links ou chaves. Não usar segredos de produção em testes.

## Publicação e reversão

Primeiro homologar a loja e os contratos assinados. Fazer backup dos bancos, JARs, perfis, configurações e dados de kits. Instalar o Essentials e o EasyVip no backend de homologação, distribuir o mesmo Addons ao cliente e ao servidor e testar através do proxy. Validar o acesso de visitante e de cada plano, simultaneidade, expiração aberta, renovação, inventário cheio, reconexão, retirada pelo comando e pelo menu, troca de preço e documentos, falhas de rede, Pix em ambiente de teste, revogação e ativação única. Comparar o histórico de duas identidades. Testar Dungeon, Ginásios e atalhos personalizados. Só publicar depois de aprovação.

Para desativar a interface, desligar `enabled` no JSON e reiniciar. Para retirar a versão, restaurar os JARs do Addons em conjunto, depois EasyVip e Essentials. Manter as rotas da loja até não haver clientes dependentes. Não restaurar um banco antigo sobre pedidos, baixas ou retiradas posteriores ao backup. Conciliar pendências e confirmar o fluxo anterior por comandos.

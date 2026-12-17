# Central VIP do BigMonCraft

## Para o jogador

Abra a Central do Treinador com a tecla configurada no modpack (B por padrão) e entre em **VIPs**. Também é possível usar `/easyvip central` ou `/vips` se o alias estiver livre. No celular, **Voltar** retorna uma etapa e Esc fecha a tela. Na apresentação anterior, Voltar e Esc retornam uma etapa; Central volta ao menu do treinador e Fechar sai da tela.

As páginas públicas usam cartões do celular. Pagamento, contato e pedidos abrem o painel compacto com ticket cifrado. As prévias de itens e os temporizadores usam o painel sincronizado em paisagem. Sem a integração, os comandos tradicionais continuam disponíveis.

- **Comparar** mostra o preço, o prazo e o limite total de homes. Abra um plano e escolha o diário ou semanal para conferir os itens, quantidades e descrições. Ver os itens é gratuito.
- **Meus kits** reúne os planos válidos. Maré e Aurora juntos liberam Brisa, Enseada, Crepúsculo e Observatório. Com os três planos, são seis kits. Vale o maior limite de homes. Cada retirada inicia o próprio prazo, de 24 ou 168 horas. Guarde os itens se faltar espaço e use **Verificar novamente**.
- **Comprar** e **Renovar** pedem o e-mail em um formulário privado. Confira o personagem, o servidor, os documentos e o preço. Somente a confirmação final com Pix ou link solicita a cobrança. A compra não libera a whitelist. A ativação inicia 30 dias ou estende o mesmo plano. Planos diferentes vencem independentemente.
- **Minhas compras** mostra pedidos do jogo e do site vinculados ao personagem neste servidor. Clique nos filtros para alternar situação, origem, período e plano. Use Anterior e Próximo. Abra o pedido para ver detalhes, pagamento pendente, entrega e ativação. Em caso de dúvida, atualize o pedido antes de tentar comprar de novo.
- **Pix** aparece no menu. Confira o valor e o recebedor no banco antes de pagar. Ampliar QR ocupa a tela e Esc reduz a imagem. Fechar a tela não cancela o pedido. A entrega só permite ativação após a confirmação da loja e a liberação da chave local.
- Para comprar pelo site, use **Como ativar → Vincular ao site** e informe o código pessoal em Perfis Minecraft. Não compartilhe sua tela ou o código. Comandos antigos continuam disponíveis, inclusive `/vip <chave>`, `/viptime`, `/easyvip use`, `/easyvip comprar` e `/easyvip compras`.

## Instalação e contrato

Use Fabric 1.21.1, Java 21 e a mesma versão do Addons (0.8.0 com suporte ao tema trainer) com `service_v1`, `vip_tab_v1` e `vip_action_v3` dos dois lados. EasyVip 1.6.1 e BigBangEssentials 1.0.2.6+build.1567 ficam exclusivamente no servidor. Preserve EasyLogin, SQL, LuckPerms, o filtro de comandos sensíveis e o fulfillment assinado. Em `webstore.toml`, confira `fulfillment.server_id = "bigmoncraft"`, URL HTTPS da loja, canais de pagamento e os SKUs pessoais de uso único com `auto_activate = false`. Mantenha os termos publicados e as ofertas habilitadas no painel.

O primeiro início nesse servidor instala [vip-central.json](vip-central.json) em `config/easyvip`, se ausente. Edite somente o arquivo externo e reinicie para aplicar. `enabled` controla a Central e `alias` controla a tentativa de registrar `/vips`. O menu principal usa `/easyvip central`. Sem a ponte, usar o catálogo e os comandos tradicionais. Clientes com interface antiga devem ser atualizados junto com o servidor.

1. Cada entrada associa SKU, tier, ícone, cor, kit diário e semanal. Nomes e prioridades vêm de `tiers.toml`. Confira os sufixos e limites no LuckPerms. Não herde grupos com kits extras. Só conceda `bigbangessentials.kits.<id>` ao grupo correto. No Essentials configure `useExternalPermissions` para o ambiente que usa LuckPerms e confirme o adaptador ativo no log.
2. A loja assina preço, dias, homes, kits e documentos. A lista é compartilhada por até 60 segundos. O servidor relê a oferta na compra e a loja verifica a revisão no aceite. Não altere os SKUs para contornar uma divergência de itens. Corrija a origem e reabra a Central.
3. A ponte lê cópias de ItemStack, permissão e tempos em milissegundos. A retirada usa o KitManager no servidor, inclusive pelo comando tradicional. A Central relê os VIPs, compara o conteúdo, confirma espaço total e persiste a retirada antes de aplicar os slots. Sem loja, o resgate de kits válidos continua disponível. Sem Essentials compatível, não há prévia, compra nem retirada pela Central.
4. A confirmação usa o registro de pedidos existente e um identificador por revisão. O pagamento é verificado a cada 15 segundos enquanto os detalhes estão abertos. Um resultado ambíguo exige conciliação por pedido. Não reemita uma chave nem remova o prazo de um kit sem conferir os registros e o inventário persistido. Uma queda entre salvar o prazo e gravar os dados do jogador pode exigir correção manual.

## Editar a Central sem atualizar o modpack

Instale a mesma versão do Addons uma vez no cliente e no servidor com EasyVip 1.6.1 no servidor. O EasyVip instala [vip-menus.json](vip-menus.json) em `config/easyvip/` se ainda não existir. O Addons ignora cópias antigas de `menus/services/easyvip.json` sem apagá-las. A mudança é restrita à aba e às 16 telas da Central VIP. Os outros serviços e as personalizações do treinador seguem independentes. O atalho anterior e os comandos legados continuam disponíveis quando a Central avançada estiver indisponível.

1. Faça uma cópia do arquivo externo e edite somente `config/easyvip/vip-menus.json` no servidor. Salve em UTF-8. Mantenha o modelo anterior para reversão.
2. Use `/easyvip menus validate` para validar sem aplicar. No console, omita a barra. Dentro do jogo é necessário estar autenticado e ter acesso a `easyvip.use` e `easyvip.admin`.
3. Use `/easyvip menus reload` para ler de novo e aplicar. O servidor troca o conjunto inteiro de uma vez, atualiza a aba na conexão e fecha as páginas VIP antigas. Abra B novamente para ver a nova aba. Nenhum jogador precisa reconectar. Uma operação já aceita pode terminar depois da recarga. Consulte Minhas compras antes de repetir uma compra.
4. Se a validação falhar, a versão ativa e as telas abertas permanecem iguais. Corrija o arquivo ou restaure a cópia e recarregue. Se o arquivo for inválido no início do servidor, o EasyVip usa o modelo interno sem sobrescrever a edição. Mesmo após uma validação bem-sucedida, confira a leitura em escala pequena.

| Campo | O que editar |
|---|---|
| `tab` | Nome, ícone e posição da aba. O primeiro índice é 0. Uma aba personalizada com ID `vips` é preservada. |
| `title`, `icon`, `theme`, `accent` | Caminho do cabeçalho, item registrado, tema `trainer`, `classic` ou `christmas` e cor `#RRGGBB`. A página pode sobrescrever os três últimos. |
| `labels` | Voltar, Central, Fechar, Anterior, Próximo, ampliar QR e dica do campo de e-mail. Use textos curtos. |
| `cards` | Nome, ícone e até três linhas dos atalhos e textos de ajuda listados no modelo. A ação de cada cartão é fixa no servidor. |
| `pages` | Título em `caption`, exceto nos detalhes de plano e prévia, que exibem o nome real. `groups` define seções em ordem, com `heading`, `slots`, `columns` de 1 a 4, `lines` de 0 a 6 e `highlight`. A página define colunas e linhas padrão para cartões avulsos. |

Para colocar as compras antes dos kits e usar duas colunas, ajuste o segundo grupo de `pages.home.groups` para `{"slots":[2,1,3,4],"columns":2}`. Na página inicial, 0 contém o resumo, 1 a 4 são os atalhos, 9 a 11 os planos e 20 a 21 o aviso e a atualização. Os números identificam os cartões daquela página. Não os repita. Cartões não agrupados continuam acessíveis abaixo das seções. Ações de navegação e paginação ficam no cabeçalho ou rodapé.

O arquivo aceita até 64 KiB, apenas campos conhecidos, textos literais e itens do registro. Não aceita comandos, links, scripts, arquivos remotos ou ações arbitrárias. Preços, oferta, itens, prazos, permissões, avisos obrigatórios e confirmações financeiras continuam a cargo do servidor e da loja. O arquivo de apresentação não altera o mapeamento comercial de `vip-central.json`. Novas ações exigem código no servidor. Um novo tipo de componente ou protocolo pode exigir atualizar o Addons novamente.

## Como a página e a resposta trafegam

1. O Addons anuncia suporte pela conexão e envia o hash do verificador local. O EasyVip manda apenas o rótulo, o ícone e a posição da aba em `vip_tab_v1`. A entrada usa um comando fixo da Central.
2. Para cada abertura o EasyVip monta a página com os dados do jogador. O pacote `service_v1` contém em `vip_layout` só o visual da página atual, de até 8 KiB. O Addons valida o formato e desenha o que recebeu em memória. Um layout inválido bloqueia os controles.
3. Nas telas privadas a loja protege os cartões e as ações, a posição de retorno, a paginação e um resumo SHA-256 da identificação, do título e do visual da página. O Addons confere esses dados na resposta HTTPS antes de permitir interações. A autenticidade vem da proteção da loja e do canal HTTPS. O resumo serve para detectar diferenças. Os itens privados ficam vazios na sincronização do inventário.
4. No canal `vip_action_v3` o clique devolve um identificador aleatório de uso único. Só o envio do formulário acrescenta o contato cifrado. O servidor localiza a ação na tela atual, vinculada à conexão e à versão ativa do modelo. A autorização segue as [orientações da OWASP para transações](https://cheatsheetseries.owasp.org/cheatsheets/Transaction_Authorization_Cheat_Sheet.html).

## O que o cliente pode fazer

Distribua aos jogadores apenas `central-vip-cliente.zip`. Ele contém o Addons para desenhar as telas, exibir itens, contar o tempo visualmente e devolver a escolha. O pacote `central-vip-servidor.zip` é do operador. Nunca leve os JARs de servidor, arquivos de integração ou segredos do backend para o modpack.

Para conferir os dois ZIPs de uma compilação local, execute `python3 scripts/verify_vip_packages.py central-vip-cliente.zip central-vip-servidor.zip` a partir do repositório EasyVip, informando o caminho dos pacotes. O verificador compara o Addons byte a byte, confere os manifestos e rejeita classes externas, JARs aninhados e configurações de servidor conhecidas no Addons. Essa verificação de empacotamento não autentica o cliente em execução. O servidor precisa tratar inclusive um cliente alterado como não confiável.

- **Sessão.** O servidor usa o jogador da conexão autenticada, a permissão atual, a instância do jogador e a tela aberta. O reconhecimento do Addons acompanha a conexão ao renascer. Uma tela antiga não acompanha o novo jogador. Desconectar encerra o vínculo.
- **Ação.** Cada escolha disponível recebe um identificador aleatório vinculado àquela tela. A primeira escolha aceita invalida todas as demais antes de executar, inclusive se a operação falhar. O prazo máximo pelo relógio do servidor é de dez minutos na tela pública e três na privada. O formulário também aceita o contato cifrado para validação da loja. Cliques comuns de inventário são ignorados na Central.
- **Decisão.** O identificador seleciona uma ação preparada no servidor. Antes da entrega, o EasyVip relê os planos e o Essentials verifica permissão, prazo, conteúdo e espaço. A prévia nunca é usada como inventário de origem. O cliente não define UUID, itens, quantidade, preço, plano, número do pedido, quitação ou chave a ativar. A loja verifica titularidade, revisão da oferta e pagamento. A confirmação de ativação consulta de novo o pedido e a chave vinculada no servidor.
- **Limite.** Um cliente modificado pode mudar o que aparece na própria tela ou solicitar uma escolha oferecida à sua conta. O bloqueio visual de clique duplo serve apenas à usabilidade. A prevenção de repetição entre telas e comandos depende também dos registros de pedidos e de retirada e do uso único da chave.

## Dados privados e operação

O EasyVip usa os POST assinados da loja, incluindo `shop/purchases/history` e `shop/presentation` sob `/api/v1/minecraft/`. Os cursores duram 30 minutos, usam oito pedidos por página e ficam vinculados a jogador, servidor e filtros. A consulta trata apenas compras próprias vinculadas. Pedidos sem vínculo comprovável e presentes não são atribuídos por nome ou e-mail. O detalhe inclui até 40 eventos de situação.

O Addons guarda um segredo aleatório por conexão e envia seu hash ao servidor. A loja cifra a tela por até três minutos. O cliente apresenta o segredo e o ticket diretamente em `https://bigbangcraft.com.br/api/v1/minecraft/vip/display`, sem redirecionamento. O formulário devolve ao jogo um contato cifrado ligado ao UUID e à ação. Só o EasyVip autenticado obtém o e-mail para o checkout. A chave de ativação nunca precisa ser enviada à tela. A loja confere a tentativa atual ao entregar o QR.

A segurança depende do proxy, da autenticação da sessão, da máquina do jogador e da proteção entre proxy e backend. O hash reduz exposição a leitura passiva e não autentica sozinho uma conexão adulterada. Restringir o backend ao proxy autorizado. Verificar TLS, encaminhamento de IP e esquema HTTPS, limitação de requisições e ausência de corpos de pedido em logs de proxy, APM e ferramentas de suporte. Não registrar e-mails, QR, tickets, links ou chaves. Não usar segredos de produção em testes.

## Publicação e reversão

Primeiro homologar a loja e os contratos assinados. Fazer backup dos bancos, JARs, perfis, configurações e dados de kits. Instalar o Essentials e o EasyVip no backend de homologação, distribuir o mesmo Addons ao cliente e ao servidor e testar através do proxy. Validar o acesso de visitante e de cada plano, simultaneidade, expiração aberta, renovação, inventário cheio, reconexão, retirada pelo comando e pelo menu, troca de preço e documentos, falhas de rede, Pix em ambiente de teste, revogação e ativação única. Comparar o histórico de duas identidades. Testar Dungeon, Ginásios e atalhos personalizados. Só publicar depois de aprovação.

Para desativar a interface, desligar `enabled` no JSON e reiniciar. Para retirar a versão, restaurar os JARs do Addons em conjunto, depois EasyVip e Essentials. Manter as rotas da loja até não haver clientes dependentes. Não restaurar um banco antigo sobre pedidos, baixas ou retiradas posteriores ao backup. Conciliar pendências e confirmar o fluxo anterior por comandos.

## BigMonCraft • ativação automática em Fabric 1.6.1

Os arquivos de referência estão em [bigmoncraft](bigmoncraft/README.md). Instale tiers.toml, messages.toml e vip-menus.json em config/easyvip e kits.json em world/serverconfig/bigbangessentials. Mantenha vip-central.json com apenas os IDs periódicos. O cartão 3 de plan abre a prévia paginada de ativação.

O campo activation_kit aponta para um kit protegido com sufixo _ativacao e intervalo zero. activation_stacks conta as entradas físicas após dividir pilhas. Uma divergência impede a entrega automática. Ao modificar uma composição, atualize também o catálogo assinado da loja. Não conceda a permissão de retirada manual desses três kits. A picareta de diamante do Aurora recebe Eficiência IV na cópia exibida e entregue pelo EasyVip.

A chave pessoal da loja estende o plano comprado em 30 dias ou inicia um novo período se já expirou. Outros planos mantêm seus prazos. A política administrativa deny do tiers.toml é independente das compras. Cada item de pedido fornece uma entrega, inclusive na renovação. A fila SQL aguarda o jogador autenticado. Uma interrupção durante o envio exige conferir o estado review em easyvip_paid_vip_activations e o inventário antes de compensar. Não reenvie automaticamente.

As chaves de Raid entram primeiro. O excedente da ativação cai aos pés do jogador e pode ser perdido. Os periódicos exigem espaço para o lote completo. O Ticket de Expedição diário é trocado pela chave pessoal da Dungeon usando o item na mão principal após liberar o Farol. O VIP não dispensa os requisitos de acesso.

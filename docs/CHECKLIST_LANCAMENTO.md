# Checklist de lançamento

Documento vivo. Criado em **07/11/2026** a partir de `ESTADO_ATUAL.md`, `REVISAO_UX_CLIENTE.md`,
`HOMOLOGACAO_ASSINATURA_P0.md` e dos roteiros de pagamento no staging.
Última atualização: **24/12/2026** — A6: a assinatura cancelada bloqueia a loja, como a expirada (PR #194, no staging);
e só loja com o cadastro aprovado vende (PR #195, no staging).
Antes: **23/12/2026** — A6: telas da loja expirada (PR #181) e recusa de pedido recorrente (PR #183)
corrigidas, publicadas e conferidas no staging, junto com a recusa de um pedido novo e o aviso do PDV;
menu do painel conforme a permissão da conta, da loja (PR #185) e da administração (PR #187), conferidos no
staging; painéis da marca conferidos com login (B14).
Antes: **22/12/2026** — marca definida: **Feastly**, no lugar de Vupzy (D9), e a troca no código
publicada no staging (B14). Conferidos no mesmo dia: A6, B12, B13, C6, G1, G2 e G4.
Antes: **10/12/2026** — decidido lançar sem login por SMS (C6 feito, C4 para depois do lançamento) e
primeira minuta do contrato com as lojas (D6), com o preço da assinatura decidido: R$ 99,00 a cada 30 dias.
Antes: **09/12/2026** (tarde) — etapa 0 quase fechada (0.2 a 0.5), nome **Vupzy** escolhido
(D9) e modelo de dinheiro registrado (D11). Antes, no mesmo dia: entrou o **plano de ataque** (seção logo abaixo do resumo) e
os itens A5, B14, B15, C6, D9, D10 e G4; B11 e B12 atualizados com o retrato de 16/11 do
`ESTADO_ATUAL.md`. Antes: **09/11/2026** — conferência de prontidão (staging ao vivo, VPS por SSH só
leitura, GitHub e Sentry), com os itens B10 a B13, D6 a D8 e a seção G; C3 foi confirmado.

Responde a uma pergunta: **o que falta para abrir a Feastly ao público?** O detalhe de cada item
fica no documento de origem; aqui fica só o item, o dono, o estado e a fonte.

> **Convenção.** Fato não confirmado entra como **`(a confirmar)`**. Ao fechar um item, troque o
> estado por **feito (dd/mm)** e diga onde está a prova (PR, pedido de teste, run do deploy).

**Donos:** **Werner** (decisão, contas e credenciais, que só o dono tem); **Código** (time/agente,
sai em PR); **Jurídico** (revisão externa); **Operação** (VPS, provedores, deploy).

**Estados:** pendente · em andamento · bloqueado (diz por quê) · feito (dd/mm).

## Resumo

O produto funciona de ponta a ponta no staging (cliente, loja, cozinha, entregador, pagamento
online com a conta da loja e estornos). O que separa isso do lançamento é, sobretudo, **não código**:
o ambiente de produção, a cobrança da assinatura (única receita), o e-mail real e o jurídico.

**Caminho crítico:** ~~decidir a conta que recebe a assinatura (A1)~~ (feito em 07/11) → ~~provar a cobrança no staging
(A2, A3)~~ (feito em 07/11) → ~~teste de carga (B9)~~ (feito em 14/11) → ~~nome da marca (D9)~~ (Feastly, 22/12; falta registrar) → **domínio (B1)** → e-mail
(C1, C1.1) → aplicação de produção do Mercado Pago (B3, B4) → credenciais (B5) → produção no ar (B6) → primeira
transação real (F1).

## Plano de ataque (09/12/2026)

Saiu de uma avaliação de 09/12: a engenharia está quase toda pronta, e o lançamento está parado em
**decisões que só o dono toma**. O último commit é de 16/11. Meta: **F1 com uma loja piloto por volta de
30/12**. As datas são sugestões e ainda não foram acertadas com o dono `(a confirmar)`.

**Regras enquanto o plano valer:**
1. **Nada de funcionalidade nova.** Só entra correção, troca de marca e o que estiver no caminho crítico.
   Apps mobile, chat, campanhas e recorrência esperam (E9 fica para depois do piloto).
2. **Toda decisão tem prazo.** Se o prazo passar sem decisão, vale a recomendação escrita aqui.
3. **Nenhum documento novo.** O andamento é registrado só nesta página.

**Itens que podem atrasar tudo, e os três são do Werner:** o nome (D9), a conta da empresa e o CNPJ
(D8 / revisão de A1) e a aplicação de produção do Mercado Pago (B3).

### Etapa 0 — semana de 09/12 (cada item leva menos de 1 h)

| Passo | O quê | Itens | Dono |
| --- | --- | --- | --- |
| 0.1 | Ligar a detecção de segredos, o bloqueio de push com segredo e os alertas do Dependabot | G1, G2 | Werner |
| 0.2 | Conferir no staging o que aconteceu com as assinaturas que venciam em 07/12 | A5 | Código + Operação |
| 0.3 | ~~Decidir o destino dos três documentos não versionados no PC~~ — feito (09/12): `HOMOLOGACAO_ASSINATURA_P0.md` apagado (P0 fechada em 07/11; histórico no `ESTADO_ATUAL.md` §0.1); os dois `PLANO_APPS_MOBILE_*` versionados, com nota no topo | — | Código + Werner |
| 0.4 | ~~Apagar as branches locais já mescladas na `main`~~ — feito (09/12): 120 apagadas com `git branch -d`. Ficaram 3 abertas em worktrees antigas, 2 com um commit fora da `main` (`docs/estado-atual-2026-11-16` e `feat/backup-r2`) e a da PR #160 | — | Código |
| 0.5 | ~~Mesclar ou fechar as PRs do Dependabot (#141, #147, #148 e #149)~~ — feito (09/12): as quatro foram fechadas; as imagens Docker passaram para `node:24-alpine` (ver G4) | G4 | Código + Werner |

### Etapa 1 — decisões de negócio (até 16/12)

| Passo | Decisão | Recomendação | Itens |
| --- | --- | --- | --- |
| 1.1 | **Nome da marca** — escolhido em 22/12: **Feastly**; faltam o domínio e o pedido no INPI (ver D9) | Trocar. Levar três candidatos, conferir no mesmo dia a busca no INPI (classes 35, 42 e 43) e o `.com.br` livre, registrar o domínio na hora e pedir a marca no INPI (custo `(a confirmar)`) | D9, B1 |
| 1.2 | **Conta que recebe o dinheiro** | Usar uma conta Mercado Pago **da empresa** antes da F1, e não a pessoal (revê a decisão A1). Se ainda não há CNPJ `(a confirmar)`, começar já, porque é o item mais lento | A1, D8 |
| 1.3 | ~~**SMS no lançamento**~~ — decidido (10/12): sem SMS (ver C6) | **Lançar sem SMS.** O `/entrar` já tem e-mail e senha (o SMS aparece como opção recolhida), e o cadastro exige e-mail verificado (C3). O SMS traria custo variável contra receita fixa | C4, C6 |
| 1.4 | **Contrato com as lojas** — primeiro rascunho feito (10/12), falta o advogado (ver D6) | Minuta curta (assinatura, estorno e chargeback por conta da loja), com o primeiro rascunho pelo Código e revisão de advogado antes da loja piloto assinar | D6 |
| 1.5 | **Loja piloto** | Escolher de 1 a 3 lojas reais e conversar com elas agora | D10 |
| 1.6 | ~~**O que a falta de pagamento bloqueia**~~ — decidido e no staging desde 09/12 (ver A6) (achado do A5 em 09/12: a loja suspensa continua vendendo) | `suspended`: só um aviso no painel. `expired`: a loja sai da vitrine e recusa pedidos novos. O Código implementa na etapa 2 | A6 |

### Etapa 2 — montar a produção (17/12 a 23/12)

| Passo | O quê | Itens | Dono |
| --- | --- | --- | --- |
| 2.1 | Trocar a marca no código: textos, logo, `MAIL_FROM`, metadados e PWA | B14 | Código |
| 2.2 | DNS do domínio e Caddy da produção | B1 | Werner (registrador) + Operação |
| 2.3 | Resend com o domínio verificado, SPF, DKIM e DMARC; depois testar verificação de e-mail e recuperação de senha | C1, C1.1, C2 | Werner + Operação + Código |
| 2.4 | Aplicação de produção do Mercado Pago com a URL do domínio, e chave Pix | B3, B4 | Werner |
| 2.5 | Preencher as 9 variáveis que faltam até o `conferir-env.sh production` passar sem erro, e o Sentry da produção | B5, B8, B11 | Werner (segredos) + Operação |
| 2.6 | **Monitor externo à VPS** apontando para o `/ready` da produção | B15 | Operação |
| 2.7 | Ensaio de restauração do backup da produção pelo R2, antes de existir dado real | B7 | Operação |
| 2.8 | Promover para a produção o commit do staging, com banco limpo | B6 | Operação, com o ok do Werner |

### Etapa 3 — primeira transação e piloto (24/12 a 30/12)

| Passo | O quê | Itens |
| --- | --- | --- |
| 3.1 | **F1:** Pix de valor baixo com a conta real da loja piloto, webhook 200 e estorno | F1 |
| 3.2 | Abrir para a loja piloto com o contrato assinado. O B9 mostra folga para algumas centenas de clientes simultâneos | D6, D10 |
| 3.3 | Daí em diante, revisar toda semana os erros no Sentry e a CPU e a memória da VPS | B8, B10 |

**Depois do piloto, sem data:** testes do site e divisão dos componentes grandes
(`customer-context.tsx`, `CatalogManager.tsx`, `OrderService.java`), Spring Boot 4 (fecha as críticas
aceitas no G2), teste de invasão (G3), reescrita do histórico (D5), segunda VPS ou staging fora da
produção, `ESTADO_ATUAL.md` de uma página só e, por último, a volta das funcionalidades novas.

## A. Receita — assinatura das lojas

| # | Item | Dono | Estado | Fonte |
| --- | --- | --- | --- | --- |
| A1 | Decidir a **conta da empresa** que recebe a assinatura | Werner | feito (07/11): **a conta Mercado Pago do Werner** recebe a assinatura. O token e a public key dela vão em `SUBSCRIPTIONS_ACCOUNT_*` | decisão do dono |
| A2 | Configurar a conta de teste da assinatura no staging (`SUBSCRIPTIONS_*`, cobrança real ligada) | Werner | feito (07/11): as três `SUBSCRIPTIONS_*` (conta de teste no papel da Foodie) foram acrescentadas ao `deploy/.env`; às 16:50:53 UTC o log da API mostrou `Cobrança real da assinatura LIGADA` | `HOMOLOGACAO_ASSINATURA_P0.md` §2 |
| A3 | Rodar a homologação da P0: reativar as três assinaturas, ver as cobranças Pix nascerem e pagar uma | Código + Werner | feito (07/11): reativadas as três assinaturas, nasceram as cobranças Pix #1 a #3. A loja 1 pagou com cartão de teste (`APRO-AUTH`): cobrança #4 `card/paid`, Pix #3 `cancelled`, assinatura `active` até 07/12. Os três webhooks às 17:15 UTC deram 200, sem reenvio manual. O Pix não pôde ser pago no sandbox (faltava o nome do pagador); corrigido na branch `fix/assinatura-pix-pagador` | `HOMOLOGACAO_ASSINATURA_P0.md` |
| A4 | Roteiro funcional da assinatura no painel da loja (Pix e cartão com 3DS) | Código + Werner | em parte (07/11): cartão sem verificação do banco passou (lojas 1 e 3) e o **Pix passou** (PRs #112 e #113 no ar; Doceria, cobrança Pix #6 com prazo preenchido, aprovada pelo sandbox, webhooks das 18:52 UTC em 200). As três lojas estão `active` até 07/12. Falta só o cartão com a página do banco (`APRO-CHOK`) | `ESTADO_ATUAL.md` §4 |
| A5 | Conferir a **primeira expiração real** de assinatura: as três lojas do staging estavam `active` até 07/12. Ver se viraram o estado esperado, se a loja foi bloqueada como previsto e se houve aviso ou nova cobrança | Código + Operação | feito (09/12), com um bloqueador novo (A6). **O ciclo funcionou como o código prevê:** as cobranças Pix de renovação nasceram em 04/12 às 21:46 UTC (3 dias antes do vencimento) e foram reemitidas a cada ~30 h (o Pix vence em 24 h e o job roda a cada 6 h): 12 cobranças, 9 `expired` e 3 `pending` até 09/12 às 15:46 UTC. As três assinaturas viraram `suspended` em 07/12 às 21:46 UTC (até 6 h depois do vencimento, que é o intervalo do job), com `delinquent_since` gravado. As lojas receberam 4 avisos "Assinatura em atraso" e 16 "Assinatura a pagar", e o log da API não tem erro da renovação. A expiração (`expired`) está prevista para ~12/12 às 21:46 UTC (carência de 5 dias, `app.subscriptions.grace-days`). **A loja não foi bloqueada:** em 09/12 a vitrine pública das lojas 1, 3 e 4 responde 200 com `open: true`, e o código diz que o bloqueio "é trabalho posterior" (`SubscriptionRenewalRunner`). **Para decidir:** quem paga atrasado ganha 30 dias contados da emissão da cobrança, não do vencimento (as cobranças 16 a 18 terminam em 07/01 às 15:46, e não às 17:15), então os dias em atraso saem de graça; e os avisos "a pagar" chegam a cada ~30 h durante a carência | VPS (banco e logs do staging, só leitura) e `SubscriptionRenewalRunner.java` / `SubscriptionBillingService.java` |
| A6 | **Bloquear a loja com assinatura em atraso.** Hoje `suspended` e `expired` só mudam o estado no banco e mandam aviso: a loja continua aberta e vendendo (A5). Como a assinatura é a única receita, isso bloqueia o lançamento. Decidir o que cada estado bloqueia (por exemplo, `suspended` mostra um aviso no painel e `expired` tira a loja da vitrine e recusa pedidos novos) e implementar | Werner (decisão) + Código | em parte (24/12): regra aprovada pelo Werner em 09/12 (`suspended` só avisa; `expired` tira a loja da vitrine e recusa pedidos novos), feita na PR #165 e no staging desde 09/12. `RestaurantVisibility.SELLING` vale nas consultas do cliente (catálogo, cobertura por CEP, carrinho, pedido, vitrine, cotação de entrega e cadastro de recorrência), pela assinatura mais recente. **Conferido em 22/12 pela API pública:** as lojas 1, 3 e 4 saíram de `/public/storefronts` e a página delas responde 404; as lojas 5, 6 e 7 continuam no ar. **Conferido em 22/12 com login no staging:** a faixa vermelha aparece no painel da loja. **PDV:** o Werner decidiu em 22/12 mantê-lo bloqueado, com aviso. O login mostrou telas erradas na loja expirada (PDV só com "Nenhum prato", loja fora dos seletores do administrador, selo "aberta", cobrança prometida); corrigido na PR #181, no staging desde 23/12 (`db32ae8`) e **conferido com login em 23/12**, como loja (PDV, visão geral e Assinatura) e como administrador (Lojas, Suporte, Zonas, Equipe, Assinaturas e Cupons). **Recusa de pedido conferida em 23/12 no staging, como cliente:** nenhum prato das lojas 1, 3 e 4 entra no carrinho e nenhum pedido foi criado. O cadastro de pedido recorrente aceitava loja expirada; corrigido na PR #183, no staging (`4f24798`) e conferido. O prato que já estava no carrinho quando a assinatura venceu está coberto por teste com banco. **Aviso do PDV sem `payments.manage` conferido em 23/12 no staging**, com uma conta só de pedidos e PDV: manda avisar a pessoa responsável pela loja, sem botão nem item Assinatura. O mesmo login mostrou que o menu oferecia à conta restrita telas que a API recusa (Catálogo, Horários, Mesas, Estoque, Promoções, Financeiro e Minha página), e a conta sem "Ver pedidos" fazia login e voltava para `/entrar`. Os dois foram corrigidos na PR #185, no staging desde 23/12 (`69acf25`). **O menu, as telas e a entrada sem "Ver pedidos" foram conferidos no staging em 23/12**, com contas de teste da loja (cozinha, só no PC, com API simulada). O menu do administrador com papel restrito tinha o mesmo defeito: corrigido na PR #187 e conferido no staging em 23/12, com uma conta de teste. **`cancelled` também bloqueia** (decisão do Werner em 24/12), na hora do cancelamento e pela assinatura mais recente, então trocar de plano não tira a loja do ar; feito na PR #194, no staging desde 24/12 (`5a96c10`) e **conferido como administrador**. O mesmo teste mostrou que **loja com cadastro pendente ou recusado também vendia**: por decisão do Werner em 24/12, só loja aprovada vende; feito na PR #195, no staging desde 24/12 (`9c1a393`) e **conferido como visitante e administrador**. Retomar uma recorrência pausada também passa a conferir a loja (decisão do Werner em 24/12); feito na PR #198, no staging desde 24/12 (`fad87a3`) e **conferido como cliente**. O painel ganhou o botão de cancelar a assinatura, com confirmação e registro na trilha (24/12): testado no PC, **falta publicar** | A5 |

## B. Ambiente de produção

| # | Item | Dono | Estado | Fonte |
| --- | --- | --- | --- | --- |
| B1 | Domínio de produção e DNS | Werner | pendente | `ESTADO_ATUAL.md` §4, prontidão |
| B2 | Onde roda a produção | Werner | feito (07/11): **na VPS atual** | decisão do dono |
| B2.1 | Definir se o staging continua na mesma VPS depois da virada (memória de 4 GB e disco) ou sai | Werner + Operação | feito (16/11): **o staging continua ligado**, com limites de memória e de CPU; staging e produção viram dois projetos Compose separados, com banco próprio cada um | `RUNBOOK_VPS.md` §13 |
| B3 | Aplicação Mercado Pago de **produção** (OAuth das lojas, webhook, URL de produção no painel) | Werner | pendente | `ESTADO_ATUAL.md` §3, "Falta para fechar" item 5 |
| B4 | Chave Pix registrada na conta (o provedor exige para produção) | Werner | pendente `(a confirmar)` | `ESTADO_ATUAL.md` §3, item 4 |
| B5 | **Trocar todas as credenciais** (Mercado Pago, segredos de webhook, senhas de teste); nenhuma de teste vai para produção | Werner + Operação | pendente (decisão de 14/10) | `ESTADO_ATUAL.md` §3, item 3 |
| B6 | Banco de produção nasce limpo: sem dados e contas de demonstração do staging | Código + Operação | pendente | `REVISAO_UX_CLIENTE.md`, "Dados do staging" |
| B7 | Backup diário cifrado no Cloudflare R2 (bucket `foodie-backups`) e ensaio de restauração | Operação | feito (R2 em 20/10, ensaio em 04/11); na virada, conferir que o backup pega o banco de produção | `RUNBOOK_VPS.md` §5 |
| B8 | Sentry na API e no site (projetos `foodie-api` e `foodie-web`) | Operação | feito (PRs #65–#67); na virada, conferir o ambiente marcado nos eventos `(a confirmar)` | `ESTADO_ATUAL.md` §4 |
| B9 | **Teste de carga na VPS** — prioridade máxima | Código + Operação | feito (14/11): níveis 1 e 4 passaram; o nível 2 ficou reprovado e foi aceito pelo dono em 13/11 (leituras p95 980 ms contra 800 ms), com o lançamento em 2 núcleos e o alerta `FoodieCapacityLimit` (PR #134) como gatilho para passar a 4. Nível 3 em 14/11: ruptura com ~650 clientes (4,3× o esperado), API estabilizada em 250–290 req/s, nada caiu; o alerta disparou e chegou no Telegram. Repetição em 16/11 com a rede de casa livre: mesmo quadro (ruptura com ~700 clientes, teto de ~306 req/s, erros 3,57%, nada caiu), então os tempos esgotados de conexão vêm da VPS saturada, não da internet de casa | `PLANO_TESTE_CARGA.md`, `RESULTADO_TESTE_CARGA_2026-11-11.md` |
| B10 | **Tamanho da VPS para a produção.** Em 09/11: 2 vCPUs e 3,8 GB, divididos com Story Verse (produção e QA), Umami, Mailpit e o monitoramento; parada, usa 666 MB de swap e tem 1,6 GB disponível. Os contêineres do Foodie não têm limite de memória. Decidir com o resultado do B9: aumentar o plano, tirar o staging (B2.1) ou os dois, e definir limites de memória | Werner + Operação | em andamento (16/11): fica na VPS atual, com limites de memória por contêiner (produção api 1.280 MB, db 512 MB, web 384 MB; staging 640/256/256). Conferir a memória com os dois ambientes no ar antes de lançar; o gatilho para 4 núcleos continua sendo o `FoodieCapacityLimit` | `ssh`: `free -m`, `docker stats` (09/11) |
| B11 | **Configuração de produção no repositório.** O único Compose tem o nome fixo `foodie-staging` e padrões de staging (`PAYMENTS_REQUIRE_TEST_ACCOUNTS=true`, `SITE_INDEXABLE=false`, `SENTRY_ENVIRONMENT=staging`). Definir como produção e staging convivem (nome do projeto, volumes, domínio no Caddy compartilhado) e a lista de variáveis que a produção tem de definir | Código + Operação | em andamento (16/11): PR `ops/ambiente-producao` — nome do projeto pelo `.env`, `deploy/.env.production.example`, `conferir-env.sh` (para o deploy se a produção tiver padrão de staging), promoção só do commit do staging, implantação inicial sem demonstração. Em 16/11: PR #150 mesclada e publicada no staging (`f06c15e`), e a árvore da produção criada na VPS (`/home/deploy/foodie-production`, `.env` 600 com segredos gerados lá). Falta: as 9 variáveis que dependem do Werner (`FOODIE_DOMAIN`, `MAIL_FROM`, `SPRING_MAIL_HOST`, `MERCADOPAGO_CLIENT_ID`/`SECRET`/`WEBHOOK_SECRET`, `SUBSCRIPTIONS_ACCOUNT_ACCESS_TOKEN`/`PUBLIC_KEY` e `WEBPUSH_SUBJECT`) e o Sentry da produção | `ESTADO_ATUAL.md` §0.3 |
| B12 | Reiniciar a VPS numa janela combinada: há reinício pendente (55 dias ligada em 09/11). Disco em 71% | Operação | feito (16/11, ~19:45 UTC): VPS reiniciada, kernel `6.8.0-149` sem reinício pendente, disco em 59%, home do staging e `/ready` com 200. **Há novo reinício pendente em 22/12** (kernel `6.8.0-151` em uso, disco em 60%): combinar outra janela, de preferência antes de criar a produção (B6) | `ESTADO_ATUAL.md` §0 e §0.3 |
| B13 | Permissão do `deploy/.env` para `600` (em 09/11 estava `664`) | Operação | pendente: o `.env` da produção nasceu 600 em 16/11; o do staging **continua `664`** (conferido em 22/12) | `ssh`: `stat` (22/12) |
| B14 | **Trocar a marca no código** depois do D9: textos, logo, `MAIL_FROM`, metadados, PWA e páginas legais | Código | em andamento (23/12): textos, logo, metadados, PWA, e-mails, páginas legais (`V082`) e ID do app da cozinha trocados na PR #176 e **no staging** (`8ca54bc`, schema `082`). Conferido nas páginas públicas, e nas páginas legais só o nome mudou. Painéis da loja, do administrador, do entregador e do cliente conferidos com login em 22/12. **Falta:** conferir um e-mail real e o app da cozinha num aparelho; trocar o ícone do app, que ainda é o padrão do Expo; `MAIL_FROM` depende do domínio (B1); trocar também o nome do aplicativo no Mercado Pago e nos logins sociais `(a confirmar)` | plano de ataque 2.1 |
| B15 | **Monitor externo à VPS** para o `/ready` da produção. Hoje Prometheus, Alertmanager e blackbox rodam na mesma VPS: se ela cair, o alerta cai junto | Operação | pendente (09/12) | plano de ataque 2.6 |

## C. Contas e comunicação com o cliente

| # | Item | Dono | Estado | Fonte |
| --- | --- | --- | --- | --- |
| C1 | Configurar o **SMTP** real com o **Resend** | Werner + Operação | em andamento (07/11): Resend escolhido e conta criada; falta verificar o domínio e gravar `MAIL_*`/`SPRING_MAIL_*` no `.env`. Sem domínio verificado, o Resend só envia para o e-mail da própria conta | `ESTADO_ATUAL.md` §4 |
| C1.1 | SPF, DKIM e DMARC no domínio de produção, para o e-mail não cair no spam | Werner + Operação | bloqueado por B1 e C1 | — |
| C2 | Testar no staging o link de verificação de e-mail e o de recuperação de senha | Código | bloqueado por C1 | `ESTADO_ATUAL.md` §4 |
| C3 | Confirmar se o cadastro trava sem e-mail verificado (define se C1 é bloqueador) | Código | feito (09/11): **trava, e C1 é bloqueador.** O cliente só define a senha depois de confirmar o e-mail, e o `EmailVerificationGuard` responde 403 ao cliente sem e-mail confirmado (`REQUIRE_EMAIL_VERIFICATION=true` por padrão) | `EmailVerificationGuard.java`, `app/entrar/page.tsx` |
| C4 | Provedor de SMS de produção para o login por código (cotas e custo) | Werner + Operação | **depois do lançamento** (C6, 10/12): sai do caminho crítico. Se voltar, pode ser opcional por loja. O padrão é `SMS_PROVIDER=local`, que não envia nada. Estimar o custo antes de escolher: a receita é fixa por loja, e o SMS é pago pela Foodie a cada login (a sessão dura 3 dias) | `application.yml` |
| C6 | **Lançar sem SMS.** Decidido pelo Werner em 10/12: o SMS custa a cada envio e a receita é fixa por loja; os avisos ficam pela notificação do app (web push) e pelo e-mail. Hoje o SMS só servia ao login por código (`PhoneOtpService`), e a opção aparecia no `/entrar` mesmo com `SMS_PROVIDER=local`, sem enviar nada | Werner + Código | feito (22/12): PR #168 no staging; o `/entrar` publicado mostra só e-mail e senha. A opção sai do `/entrar` e do aviso legal, e só volta com `NEXT_PUBLIC_SMS_LOGIN=1` no build, junto de um provedor real. O código da API fica, desligado. Pendências pequenas: a política de privacidade (V078) ainda cita "provedores de e-mail, SMS e hospedagem" `(a decidir se ajusta)`, e o painel de templates oferece o canal SMS, que nada envia | plano de ataque 1.3, `app/entrar/page.tsx` |
| C5 | Conferir se o login com Google e Facebook está configurado para o domínio de produção (`GOOGLE_CLIENT_ID`, `FACEBOOK_APP_ID`/`SECRET`); sem eles, os botões não funcionam | Werner + Operação | `(a confirmar)` | `application.yml` |

## D. Jurídico e LGPD

| # | Item | Dono | Estado | Fonte |
| --- | --- | --- | --- | --- |
| D1 | Revisão de termos, privacidade e reembolso (editáveis em Conteúdo → Páginas) | Werner | feito (07/11): o dono leu e aprovou os três textos. Não houve revisão de advogado | `ESTADO_ATUAL.md` §4, LGPD mínima |
| D2 | Indicar o **encarregado** (LGPD, art. 41): a pessoa que atende os titulares e a ANPD. Pode ser alguém da Foodie (o próprio dono) ou um serviço contratado. Nome e contato (ex.: um e-mail de privacidade) vão na política de privacidade. Agente de pequeno porte pode ficar dispensado de nomear, mas continua obrigado a manter o canal `(a confirmar com o jurídico)` | Werner | feito no código (07/11): **o encarregado é o Werner Saboia**, com contato em `axyonsoftwarehouse@gmail.com` até existir o e-mail do domínio de produção. A migration `V079` acrescenta a seção à Política de privacidade; vale depois do deploy. Ao trocar o e-mail, editar em Conteúdo → Páginas | idem |
| D3 | Licença do kit visual de terceiros (Figma) | Werner | não se aplica (07/11): o kit só serviu de inspiração, e nada dele foi usado | decisão do dono |
| D4 | Quem opera: marca própria ou cliente (afeta termos e contas) | Werner | feito (07/11): **marca própria**. A Foodie opera a plataforma com o próprio nome e é a ponte entre clientes e restaurantes; os restaurantes assinam e vendem. Não é um software entregue a um cliente para operar com a marca dele. Nos termos e na política, a plataforma continua **operada pela Axyon Software House** | decisão do dono |
| D5 | Reescrita do histórico do Git para tirar nomes de fornecedor (repositório público) | Código + equipe | pendente (adiada até a equipe pausar) | memória do projeto `(a confirmar)` |
| D6 | **Contrato com as lojas** (termos do lojista): assinatura, e estorno e chargeback por conta da loja (decisões de 05/10 e 14/10) | Werner + advogado + contador | em andamento (10/12): primeira minuta escrita pelo Código num documento privado do Werner, fora do repositório. Cobre as regras que o sistema já aplica (teste de 15 dias, cobrança 3 dias antes, nova tentativa a cada 2 dias, carência de 5 dias, loja `expired` fora da vitrine), o dinheiro dos pedidos direto para a loja (D11), estorno e chargeback da loja, LGPD e sem fidelidade. **Decidido pelo Werner em 10/12:** R$ 99,00 por ciclo de 30 dias corridos, com preço de fundador garantido por 12 meses às lojas do piloto; sem multa nem juros por atraso no piloto; cancelamento sem devolver o proporcional; encerramento após 60 dias com a assinatura expirada; suporte pelo WhatsApp em dias úteis; foro da sede da empresa; encarregado de dados com o e-mail da empresa. **Falta:** quem é a contratada e em que conta cai a assinatura (A1, D8), nota fiscal (contador), ressarcimento por fato da loja, papéis na LGPD, limite de responsabilidade e aceite eletrônico (advogado); CNPJ, endereço e e-mail da empresa e cidade do foro `(a confirmar)`. Ideia para depois do piloto: faixas por volume de pedidos (exige mudança no sistema) | `ESTADO_ATUAL.md` §1 e §5, plano de ataque 1.4 |
| D7 | Política de privacidade: citar a **transferência internacional** de dados. A hospedagem fica na Finlândia (Hetzner), e Sentry e Cloudflare R2 também recebem dados | Werner | `(a confirmar com o jurídico)` | `V078`, `RUNBOOK_VPS.md` §1 |
| D8 | Efeito fiscal de a assinatura cair na conta Mercado Pago pessoal do Werner (A1) enquanto os termos dizem "operada pela Axyon Software House": nota fiscal e imposto | Werner | `(a confirmar com o contador)`. Recomendação de 09/12: conta da empresa antes da F1, revendo o A1 | A1, D4, plano de ataque 1.2 |
| D9 | **Nome da marca.** A busca no INPI de 26/11 achou conflitos do "Foodie" nas classes 35, 42 e 43, com recomendação de trocar o nome. Domínio (B1), e-mail (C1.1) e troca no código (B14) dependem disso | Werner | em andamento: **Feastly** escolhido em 22/12, no lugar de Vupzy (risco alto na classe 35, busca de 11/12). Na mesma busca, Feastly teve risco baixo e `feastly.com.br` estava livre. Falta consultar um agente de marcas, registrar o domínio e pedir a marca `(a confirmar)` | busca INPI de 26/11, plano de ataque 1.1 |
| D10 | **Loja piloto**: escolher de 1 a 3 lojas reais para a F1 e a abertura, com o contrato (D6) assinado | Werner | pendente (09/12) | plano de ataque 1.5 |
| D11 | **Modelo de dinheiro**: o dinheiro dos restaurantes **não passa pela plataforma**; a plataforma só cobra a mensalidade das lojas | Werner | feito (09/12). Se o pagamento online pela conta Mercado Pago da própria loja continua como opção é `(a confirmar)` | decisão do dono; reforça a de 09/11 |

## E. Produto e experiência

| # | Item | Dono | Estado | Fonte |
| --- | --- | --- | --- | --- |
| E1 | Conferir no staging os itens 5 a 7 da revisão de UX | Código | em parte (07/11): PR #108 mesclada e publicada (`852f11e`); item 5 conferido como visitante no celular (o toque na descrição do prato sem opções abre a ficha, sem mexer no carrinho, e "Adicionar" coloca o prato no carrinho). Os itens 6 e 7 pedem um pedido com cliente logado | `REVISAO_UX_CLIENTE.md` |
| E2 | Conferir a rolagem do `/entrar` num celular real (cardápio sem login) | Werner | pendente | `REVISAO_UX_CLIENTE.md`, item 2 |
| E3 | UX item 8: página pública da loja com aberto/fechado, horário, taxa e mínimo | Código | feito (14/11): conferido no staging `89c38c8`, no celular, na Cozinha Demo: "Aberto agora" na capa; tempo (45–55 min), taxa (R$ 5,99) e mínimo (R$ 15,00); seção de horário; o fuso não sai na API. Não deu para ver a loja fechada, a semana de horários nem a faixa "depende do bairro": nenhuma loja do staging tem horário e todas atendem uma zona só. **Achado:** sem horário a loja conta como sempre aberta, e a página mostra "Aberto agora" junto de "A loja ainda não informou o horário" (decisão do dono: mostrar algo como "Aberta 24 horas"?) | `REVISAO_UX_CLIENTE.md` |
| E4 | UX item 9: o login cita Google e Facebook, mas só existe SMS | Código | feito (14/11): no staging `89c38c8`, o `/entrar` diz "Ao continuar com SMS…", sem Google nem Facebook (não configurados no staging) | idem |
| E5 | UX item 10: "Indique esta loja" acima do cardápio | Código | feito (14/11): no staging `89c38c8`, logado como cliente, no celular: o bloco vem depois do último prato (topo em 1.514 px) e o primeiro prato aparece na primeira tela (639 px de 812) | idem |
| E6 | UX item 13: loja sem foto mostra foto de hambúrguer | Código | conferido no código (11/11): a loja sem capa já mostra a capa neutra com a inicial (`restaurant-media.tsx`). A foto de hambúrguer vem do seed de demonstração, que grava a mesma capa em todas as lojas (`tools/src/seed.ts`); não aparece num banco limpo (B6). Falta decidir se o seed muda | idem |
| E7 | UX itens 16 e 17: alvos de toque abaixo de 44 px e contraste abaixo de 4,5:1 | Código | em parte (14/11): no staging `89c38c8`, favoritar com 44×44 px, filtros com 44 px de altura e `--text-muted` em `#656c61`. Falta conferir o número do sino e o tema escuro | idem |
| E8 | UX itens 11, 12, 14, 15 e 18 (detalhes) | Código | pendente; podem ir depois do lançamento | idem |
| E9 | Homologar no staging recorrência e campanhas | Código + Werner | pendente (código testado, nunca visto publicado) | `ESTADO_ATUAL.md` §3 |

## F. Pagamento do pedido (conta da loja)

| # | Item | Dono | Estado | Fonte |
| --- | --- | --- | --- | --- |
| F1 | **Primeira transação real em produção**: um Pix de valor baixo com a conta real de uma loja, webhook 200 e estorno. Não repete os roteiros do staging: confere só o que o staging não prova (credenciais trocadas, segredo do webhook e aplicação de produção) | Werner + Código | bloqueado por B1, B3–B5 | — |
| F2 | Nova tentativa: cartão `OTHE` recusado e depois `APRO` no mesmo pedido | Código + Werner | feito (07/11): testado repetidas vezes no staging, segundo o dono | decisão do dono |
| F3 | Ver o formulário do cartão destravar depois de "Ocorreu um erro" | Código + Werner | feito (07/11): testado no staging, segundo o dono | decisão do dono |
| F4 | Decidir se basta o aviso para quem usa bloqueador (Firefox rígido, Brave, uBlock quebram o formulário do cartão) | Werner | pendente | `PAGAMENTOS_MODO_TESTE.md` §7 |
| F5 | Limpar do `.env` as variáveis sem uso (`MERCADOPAGO_SANDBOX`, `MERCADOPAGO_NOTIFICATION_URL`) | Operação | pendente | `ESTADO_ATUAL.md` §3, item 7 |

## G. Segurança do repositório e da aplicação

| # | Item | Dono | Estado | Fonte |
| --- | --- | --- | --- | --- |
| G1 | Ligar no GitHub a **detecção de segredos** e o **bloqueio de push com segredo** (gratuitos em repositório público; em 09/11 estavam desligados) | Werner (admin do repositório) | pendente: os dois **continuam desligados** em 22/12 | `gh api repos/axyonsoftwarehouse/food-delivery-suite` |
| G2 | Ligar o **Dependabot** (alertas e atualizações de segurança) e auditar as dependências do Java no CI; hoje o CI só roda `pnpm audit` em nível crítico | Werner + Código | em andamento (22/12): o CI está pronto e **falta só o dono ligar os alertas**. `.github/dependabot.yml` (npm, Maven, Actions e Docker, semanal, com agrupamento) e o job `Auditoria Java (crítica)` (OSV-Scanner no `pom.xml`, falha só em crítica) na branch `ci/dependabot-auditoria-java`. O job não é requisito da `main`. O primeiro run (11/11) apontou 62 vulnerabilidades, dez críticas: oito saem na PR #118 (Tomcat 10.1.61 e `web-push` sem `async-http-client`) e duas do `spring-webmvc` 6.2.19 (GHSA-j9f9-w8pj-32f8 e GHSA-pc63-qcmh-9cmg) foram **aceitas como risco documentado** pelo dono em 11/11: só há correção no Spring Boot 4, e a API não usa `XsltView` nem SSE com fragmentos de view; rever na migração. Em 22/12 a auditoria está verde na `main` (`b89b878`), depois de subir o Tomcat para 10.1.63 pela CVE-2026-118028 (PR #176). No fim do mesmo dia, a GHSA-qrf8-rpgm-gx6r (CVE-2026-59414, Spring Boot 3.5.16) passou a crítica e também foi **aceita como risco documentado** pelo dono (PR #181): só há correção no Spring Boot 4, e a API não usa o Spring Security; rever na migração. Em 23/12 foi a vez da GHSA-cqhh-73qg-8434 (CVE-2026-59313, `spring-webmvc` 6.2.19), também **aceita** pelo dono (PR #188): a correção aberta só existe no Spring Boot 4, e a API não usa rotas funcionais nem SSE. **Falta o dono** ligar Dependency graph, Dependabot alerts e security updates em Settings → Advanced Security: em 22/12 os alertas e as atualizações de segurança estavam desligados, então o Dependabot só abre PR de versão nova | `.github/workflows/ci.yml` |
| G3 | Decidir se haverá teste de invasão por terceiros antes de abrir. As revisões de 16/10 e 21/10 foram internas | Werner | pendente | `ESTADO_ATUAL.md`, cabeçalho |
| G4 | PRs do Dependabot paradas: #141, #147, #148 e #149 (abertas em 16/11) | Código + Werner | feito (09/12): fechadas. #141 (springdoc 3) exige Spring Boot 4; #149 (jest 30) sai do par com o `jest-expo` do Expo 57; #147 e #148 (Node 26) deram lugar ao `node:24-alpine`, a versão do CI e do `engines` (o Node 25 das imagens saiu do suporte em junho de 2026). Depois: #161 e #162 mescladas em 10/12; #170, #171, #175 e #178 mescladas em 22/12; #172 (springdoc 3) e #173 (OpenPDF 4, exige Java 25) fechadas, e o Dependabot deixa de sugerir essas versões maiores (PR #177) | `ESTADO_ATUAL.md` §0 |

Conferido por fora no staging em 09/11 (`1739a95`, schema `079`), sem pendência: rotas protegidas
respondem 401 sem login; webhook sem assinatura, 401; escrita com origem estranha, 403; actuator e
Swagger não respondem por fora; cabeçalhos de segurança e HSTS presentes; TLS 1.0/1.1 recusado; só as
portas 22, 80 e 443 abertas; `fail2ban` e atualizações automáticas ativos; backup do R2 de 09/11
06:02 UTC feito; nenhum erro aberto no Sentry em 14 dias.

## Depois do lançamento

Latência: a VPS fica em Helsinque e a ida e volta a partir do Brasil mede cerca de 195 ms (09/11);
cada chamada custa no mínimo ~180 ms. Não bloqueia; reavaliar a região depois da abertura.

Não bloqueiam a abertura: Apple Sign In, driver S3, carteira do cliente como meio de pagamento,
contrato dos módulos, relatórios do admin que ainda expõem dados individuais, tokens do Mapbox
`(a confirmar)` e documentação de operação consolidada (`ESTADO_ATUAL.md` §4, prioridade média).

## Critério de "pronto para lançar"

- Seções **A, B, C e D** inteiras em **feito** (ou com a decisão registrada de lançar sem o item).
- Na seção **E**, de E1 a E7 feitos.
- **F1** passou em produção, com a loja piloto (D10).
- Na seção **G**, G1 e G2 feitos e G3 decidido.
- `VERIFY_INTEGRATION=1 pnpm verify` verde no commit publicado e o `.deployed` de produção conferido.

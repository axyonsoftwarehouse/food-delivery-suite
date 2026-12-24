# Estado atual do Feastly

> Marca trocada de **Foodie** para **Feastly** em 22/12/2026 (D9 e B14 do `CHECKLIST_LANCAMENTO.md`). Os
> documentos datados mantêm o nome antigo, e os identificadores técnicos também (lista no `.hermes.md`).

Documento vivo. Última atualização: **24/12/2026** (§0 e §0.4: datas sem hora, dia dos
relatórios, dia local de campanhas, cupom e fatura, status "Concluído", faturamento sem estornados e
bloqueio da assinatura cancelada e da loja não aprovada, Operação das lojas no menu e formulário de aprovação
e retomada de recorrência no staging; botão de cancelar a assinatura de uma loja, a publicar).
Em 23/12: telas da loja com assinatura expirada
corrigidas, recusa de pedido e de recorrência nessa loja, e menu do painel, da loja e da administração, conforme
a permissão da conta. Em 22/12: marca Feastly e schema `082` no staging, Tomcat corrigido,
dependências em dia e alertas da VPS recuperados. O que entrou entre 16/11 e 09/12 **não foi
revisado item a item** aqui: a fonte é o `git log` e o `CHECKLIST_LANCAMENTO.md`.
Atualização anterior: **16/11/2026, noite** (§0, §0.3 e §5: árvore e segredos da produção
criados na VPS, reinício da VPS, Alertmanager recuperado e as PRs #153 e #154). Antes, no mesmo dia: ambiente
de produção preparado na PR #150, `f06c15e` publicado no staging com o Compose novo, schema `081`, e a
repetição do nível 3 do teste de carga. O que entrou entre 03/11 e 16/11 (PRs #98 a #146) **não foi
revisado item a item** aqui: a fonte é o `git log` e o `CHECKLIST_LANCAMENTO.md`.
Atualização anterior: **03/11/2026** (PRs #81 a #97; `f4dd4c8` no staging, schema `077`; P0 da
assinatura, importação CSV e Origin/CSRF na `main`).
Rodada de segurança em 21/10/2026 (PRs #70 a #80): cadastro sem senha até verificar o
e-mail, login social vinculado com segurança, OAuth sem token na URL, IDOR, XSS,
cabeçalhos HTTP, janela de tempo e ids assinados no webhook, OTP com telefone E.164,
bloqueio por IP e conta, sessão absoluta de 3 dias com expiração por ociosidade de 24 h
(`V074`), métodos offline filtrados por loja, SCrypt versionado e auditoria de
dependências críticas no CI.
Correções de segurança em 16/10/2026: equipe, modalidade do pagamento,
webhook/concorrência da assinatura, fatura e chat; revisão complementar com oito
correções de concorrência, login, 3DS, arquivos privados e cotas de SMS. Migration
local `V070` impede excluir papéis ainda atribuídos. Ver
`CORRECOES_REVISAO_SEGURANCA_2026-10-16.md`. `VERIFY_INTEGRATION=1 pnpm verify`
passou com Docker em 16/10 (811 testes Java: 799 habituais + 12 com MariaDB real,
sem falhas ou testes ignorados; 22 testes do site, 21 da cozinha e cinco smokes).
Após mesclar com a `main`, `pnpm verify` passou em 17/10 (812 testes Java: 800
executados + 12 de integração ignorados com Docker parado; 22 do site, 21 da
cozinha e 13 COPYs). Provedor externo simulado; homologação e publicação
**(a confirmar)**.
Base: `PLANO_EPICOS.md`, `PENDENCIAS_IMPLEMENTACAO_2026-09-28.md`,
`REFERENCIA_FUNCIONAL.md`, `AVALIACAO_E_PLANO_DE_EVOLUCAO.md`, `.hermes.md`,
`RUNBOOK_VPS.md` e inspeção do `git log` / do código.

Responde, em 30 segundos, onde o projeto está e qual é o próximo passo.
Mantenha curto. Se crescer, corte.

> **Convenção.** Fato não confirmado entra como **`(a confirmar)`**, com o
> comando que confirma. Não preencher lacuna por dedução.

## 0. Retrato de hoje

| Item | Valor |
| --- | --- |
| `origin/main` | **`fad87a3`** — merge da PR #198 (retomada da recorrência), 24/12 19:06 UTC, com a `Verificação` verde. No mesmo dia entraram as #189 a #197. A numeração **reiniciou** na migração do repositório (06/10): as PRs a partir de #1 são as do `axyonsoftwarehouse` |
| Em revisão | botão para o administrador cancelar a assinatura de uma loja, com registro na trilha (24/12, §0.4), com esta documentação junto |
| **Código na VPS** | **`fad87a3`** — publicado pelo **botão do GitHub** em **24/12 19:14 UTC** (run `51650128143`, sucesso). `.deployed` conferido: `sha=fad87a3`, `ambiente=staging`, `schema=082`, `previous=c707368`. Logo depois: páginas principais em 200, nenhum erro nos registros, 12 regras de alerta inativas e 7 alvos no ar. A vitrine tem as lojas 5, 6 e 7 |
| Schema (`/ready`) | **`082`** na VPS e no `main` (`{"schemaVersion":"082","status":"ready"}` em 24/12). Última migration: `V082__rename_brand_to_feastly` |
| Distância | nenhuma até a `main`. O botão de cancelar assinatura (site e API, sem migration) **precisa de deploy** depois do merge |
| Ambientes na VPS | **só o staging** (`foodie-staging`) roda, reconferido em 22/12: nenhum contêiner nem `.deployed` da produção. As pendências a seguir são de 16/11 e não foram reconferidas `(a confirmar)`. A **árvore da produção existe** (`/home/deploy/foodie-production`, com `.env` e segredos gerados lá), mas **nada subiu**: faltam o domínio, a aplicação de produção do Mercado Pago, as credenciais da assinatura, o e-mail real e o `WEBPUSH_SUBJECT` (§0.3) |
| Registro de deploy | `/home/deploy/foodie-platform/.deployed` (sha, ambiente, sha256, schema, data); a produção terá o seu em `/home/deploy/foodie-production/.deployed` |
| Testes | `Verificação` verde no **`fad87a3`**. No PC, em 24/12, sobre o botão de cancelar assinatura: **1.040 testes Java** sem falhas nem pulados (com os de MariaDB), **127 do site** e os oito smokes em banco efêmero (sem o da implantação inicial). Os testes da cozinha, das ferramentas e do deploy rodaram no PC pela última vez na branch da marca |
| Verificação canônica | `VERIFY_INTEGRATION=1 pnpm verify` |
| Disco da VPS | **64%** (13 GB livres) em 24/12, logo depois da publicação das 18:03 UTC. O timer limpa a cada 2 dias (04:30 UTC) quando o disco passa de 60% |
| Memória da VPS | em 24/12, logo depois da publicação das 18:03 UTC: 2,0 GB disponíveis e **1,2 GB de swap em uso**. Contêineres do staging: api 297 de 640 MB, web 110 de 256 MB, db 25 de 256 MB. Kernel `6.8.0-151` com **reinício pendente** (B12 do checklist) |
| Árvore de trabalho | branch **`fix/retomada-recorrencia-loja-bloqueada`** (esta atualização). Não versionados: `.claude/` e `platform/.m2-cache/` |

Como o deploy é confirmado: não há `.git` na VPS (é cópia, não clone), então o
`.deployed` é a fonte (sha, sha256, schema, data). Quando ele é dúvida, o commit
se confere comparando o **hash de blob** dos arquivos implantados com os do
repositório — foi assim que se descobriu, em 01/10, que a VPS rodava `bf8a6a3`
(o aviso de `88efbe8`/schema `048` estava dois deploys desatualizado). O
`.deployed` já se mostrou mais novo que a documentação duas vezes: em 02/10 e de
novo em 03/10, quando a `main` e a ficha diziam `dd7e2c8`/PR #20 e a VPS já
estava em `df503c0`/PR #35.

Como publicar: pelo **botão do GitHub** (`Actions → Deploy - Foodie → Run workflow`, exige digitar
`PUBLICAR`) — desde 07/10 é o caminho normal, e o `.deployed` identifica a origem pelo `package`
(`ci-incoming/…`). Alternativa no PC: `.\platform\deploy\release.ps1`, que empacota o commit, envia e
aplica com backup, verificação e rollback — ver `RUNBOOK_VPS.md` §4.
Desde 16/11 há também o botão **Deploy - Foodie (produção)** e `release.ps1 -Ambiente production`; a
produção só aceita o commit que já está no staging (`RUNBOOK_VPS.md` §13). Enquanto a produção não
existir, os dois só servem para isso no futuro.

### 0.4 Marca Feastly, assinatura expirada, dependências e alertas (22 a 24/12/2026)

**No staging:** quatro publicações em 22/12 (`8ca54bc`, `59737e0`, `b89b878` e `5143bb2`), todas com
backup antes, quatro em 23/12 (`db32ae8`, `4f24798`, `69acf25` e `e8de63b`) e nove em 24/12 (`5b9ffd3`,
`5fab594`, `603e170`, `62c7398`, `5a96c10`, `9c1a393`, `c12a6b7`, `c707368` e `fad87a3`).
- **Marca (PR #176, `V082`):** textos, logo, PWA, e-mails e páginas legais. As seis páginas do banco foram
  comparadas com uma cópia de antes da migração: mudou só o nome. Os painéis da loja, do administrador, do
  entregador e do cliente foram conferidos com login em 22/12. Faltam um e-mail real e o app da cozinha num aparelho.
- **Segurança (PR #176):** Tomcat 10.1.61 → 10.1.63, pela CVE-2026-118028 (GHSA-hjgg-fgrg-v37h), que passou a
  ser classificada como crítica em 21/12 e reprovava a auditoria em qualquer PR.
- **Dependências:** #171 (Sentry da API), #175 (npm) e #170 (imagem do Maven) mescladas. #172 (springdoc 3, exige
  Spring Boot 4) e #173 (OpenPDF 4, exige Java 25) fechadas; a #177 faz o Dependabot
  ignorar as duas. A #178 trouxe as versões menores de ambas (springdoc 2.10.2 e OpenPDF 3.0.8);
  uma fatura de exemplo gerada no PC com a versão nova saiu correta.
- **Assinatura vencida (A6):** as lojas 1, 3 e 4 não aparecem na vitrine e a página delas responde 404. O PDV
  dessas lojas **continua bloqueado** (decisão do Werner em 22/12), agora com aviso. A PR #181 corrigiu as telas:
  o `/catalog` passou a considerar quem está logado, então a loja vê os próprios pratos e o administrador volta a
  ver a loja nos seletores, com o selo "Bloqueada". Conferido com login no staging em 23/12, como loja e como
  administrador.
- **Pedido na loja expirada (A6):** conferido no staging em 23/12, como cliente. Nenhum prato dessas lojas entra no
  carrinho ("Produto indisponível") e nenhum pedido foi criado. O cadastro de **pedido recorrente** só olhava se a
  loja estava ativa; a PR #183 corrigiu, e as lojas 1, 3 e 4 agora respondem "Restaurante indisponível". O caso do
  prato que já estava no carrinho quando a assinatura venceu está coberto por teste com banco, não no staging.
  Retomar uma recorrência pausada não conferia a loja; corrigido em 24/12 (acima).
- **Cancelar a assinatura pelo painel (a publicar):** em Promoções > Assinaturas, a assinatura em teste, ativa ou em
  atraso ganha o botão "Cancelar"; antes, só a API cancelava. Como a loja sai do ar na hora, o botão pede confirmação
  com o nome da loja e avisa que um Pix já aberto, se for pago, traz a assinatura de volta. "Reativar"
  traz a loja de volta, com cobrança nova. Mudar a situação de uma assinatura também não deixava rastro; agora a
  trilha do administrador guarda quem pediu, o que pediu e a situação anterior. Conferido no PC, com a API de verdade.
- **Retomada de recorrência (PR #198):** o cliente conseguia retomar um pedido recorrente pausado mesmo com
  a loja bloqueada. Nenhum pedido indevido saía: no dia, ele era recusado e a recorrência pausava de novo. Mas o cliente
  achava que tinha dado certo. A retomada passa a responder "Restaurante indisponível", como o cadastro, e a recorrência
  segue pausada. Pausar e cancelar continuam funcionando com a loja bloqueada. Provado com testes no MariaDB (o da
  recusa falhava antes) e **conferido no staging em 24/12** (`fad87a3`), como cliente: com a Burger House deixada pendente
  por menos de um minuto, a retomada foi recusada; aprovada de novo, funcionou. O pedido recorrente do teste foi cancelado.
- **Formulário de aprovação (PR #197):** em Operação das lojas, "Situação" abria sempre em "Aprovado",
  qualquer que fosse a loja, e a escolha feita para uma loja continuava marcada ao trocar para outra. Como a aprovação
  agora decide quem vende, salvar sem reparar podia pôr no ar ou tirar do ar a loja errada. O campo passa a mostrar a
  situação atual da loja escolhida, a escolha não passa para a outra e o botão só liga quando algo mudou. **Conferido no
  staging em 24/12** (`c707368`), como administrador: as seis lojas com a situação certa e a aprovação da Burger House
  salva pela tela, com o ok do Werner.
- **Operação das lojas no menu (PR #196):** a tela `/painel/operacao` do administrador só abria pelo endereço, e é nela
  que se aprova ou bloqueia uma loja, se ligam entregadores e se liberam módulos. Volta ao menu como "Operação das
  lojas", para não confundir com Configurações > Operação, e só para quem tem permissão de lojas, entregadores ou
  configurações. Ela tinha saído em outubro, quando servia para operar a loja; isso continua no modo suporte. Pedidos
  segue fora do menu e abre pelo sino. Conferido no PC com três combinações de permissão e **no staging em 24/12**
  (`c12a6b7`), como administrador.
- **Loja não aprovada (PR #195):** a aprovação do cadastro não bloqueava nada. Loja pendente ou recusada só
  ganhava um aviso no painel e continuava vendendo, como a Burger House (loja 7) no staging. Decisão do Werner em
  24/12: **só loja aprovada vende**. A regra fica em `RestaurantVisibility`, junto da assinatura, e vale na vitrine,
  no catálogo, no carrinho, no pedido e na recorrência. A loja vê na faixa e no PDV que o motivo é o cadastro; o
  administrador vê "Bloqueada". Loja nova **continua nascendo aprovada**. Provado com
  testes no MariaDB, que falhavam antes. **Conferido no staging em 24/12** (`9c1a393`), como visitante e como
  administrador: a loja 7 saiu da vitrine e do catálogo, com 404 na página e nos pratos, e apareceu como "Bloqueada" até
  ser aprovada, no mesmo dia; aprovada, voltou a vender na hora. As telas vistas pela loja, só no PC, com API simulada.
- **Assinatura cancelada (A6, PR #194):** decisão do Werner em 24/12: `cancelled` segue a regra da expirada, já no
  momento do cancelamento, mesmo com dias pagos. A loja sai da vitrine, não recebe pedido nem recorrência nova e o PDV
  fica bloqueado; os avisos dizem "foi cancelada". Vale a assinatura mais recente, então **trocar de plano não
  bloqueia**: a troca cancela a antiga e cria a nova na mesma transação. O administrador ganhou "Reativar" na
  cancelada, só se ela for a mais recente da loja. Um Pix pago depois do cancelamento reativa a assinatura, como na
  expirada. O painel **não tem botão de cancelar**: hoje só a API faz isso. Nenhuma loja do staging estava cancelada
  em 24/12. **Conferido no staging em 24/12** (`5a96c10`), como administrador: a assinatura da loja 1 passou a
  cancelada e voltou a expirada; a loja ficou fora da vitrine e do catálogo, com 404 na página e nos pratos, e o painel
  mostrou "Bloqueada" e "Reativar". As telas vistas pela loja, só no PC, com API simulada.
- **Painel conforme a permissão (PR #185):** o menu da loja oferecia telas que a API recusa, e algumas mostravam
  vazio enganoso. Agora o menu e as páginas seguem a mesma regra (`painel/store-access.ts`). Conferido no staging em
  23/12 com uma conta só de pedidos e PDV, que também mostrou o aviso do PDV sem `payments.manage` (A6). A mesma PR
  faz entrar a conta sem "Ver pedidos", que voltava para `/entrar`: conferido no staging em 23/12 com uma conta da
  loja só de catálogo e outra de administrador restrito; cozinha, só no PC, com API simulada.
- **Menu do administrador com papel restrito (PR #187):** tinha o mesmo defeito, com nove telas do menu abertas a quem a API
  recusa. O menu, as páginas e as abas de Promoções e Financeiro passam a seguir `painel/admin-access.ts`, com teste
  que compara a regra da maioria das telas com os controladores da API; tela nova precisa entrar nessa lista ou fica
  fechada. Conferido no PC, com API simulada: acesso total, nenhum acesso e 15 permissões, uma de cada vez.
  Conferido no staging em 23/12 com um administrador só de clientes e de ver o financeiro: menu com cinco itens, abas
  certas e aviso nas oito telas fechadas testadas pelo endereço. O botão de excluir despesa foi
  conferido no staging em 24/12, com uma despesa de teste. Na época, Pedidos e Operação
  ficaram fora do menu da administração.
- **Faturamento com pedido estornado (PR #193):** o relatório "Por dia" da loja e as somas da
  administração incluíam pedido já estornado; os Ganhos e o Resumo da loja, não. Decisão do Werner em 24/12: o
  estornado sai do faturamento e do ticket médio, e continua na contagem de pedidos. A regra fica em `Revenue` e vale
  no diário da loja e, na administração, nos relatórios, CSV de lojas, indicadores, rankings, saúde das lojas e gasto
  do cliente. Provado com testes no MariaDB, que falhavam antes. **Continuam como estavam:** o valor por status, o
  "Valor total", o ticket médio do relatório de clientes e os "Mais vendidos" da loja, que somam pedidos de qualquer
  status; e a taxa de entrega e a gorjeta, que o faturamento soma e os Ganhos da loja descontam.
  **Conferido no staging em 24/12** (`62c7398`): na loja 1, de R$ 508,20 para R$ 416,50, só pelos pedidos estornados 86
  e 105; na administração, de R$ 635,58 para R$ 543,88 no diário, nos indicadores, no ranking e na saúde das lojas, com
  os mesmos 103 pedidos e a loja 1 igual nos dois lados.
- **Datas sem hora (PR #188):** o defeito era real. A API manda só o dia (`2026-12-23`), o site lia como meia-noite em UTC e
  mostrava **um dia antes** no Brasil. Atingia as despesas e o relatório diário, na administração e na loja. O dia
  gravado era o escolhido; só a exibição errava. No formulário de despesa, a data sugerida também passava para o dia
  seguinte depois das 21h, e essa **ia para o banco** se ninguém a trocasse. As telas passam a usar `app/date-only.ts`.
  Conferido no staging em 24/12, como administrador: uma despesa de teste lançada com a data sugerida apareceu como
  24/12/2026 (e foi excluída), e os 20 dias do relatório diário bateram com os da API. O Financeiro da loja foi
  conferido no staging no mesmo dia, depois da PR #189.
- **Dia dos relatórios em UTC (PR #189):** o defeito era real. A API e o banco usam UTC, e um pedido das
  21h30 em Brasília contava no dia seguinte; provado com um teste no MariaDB, que falhava antes da correção. Agora o
  dia começa e termina à meia-noite local: na **loja**, no fuso dela (`restaurants.timezone`); na **administração**, em
  Brasília (`America/Sao_Paulo`) para todas as lojas, decisão do Werner em 23/12. Uma loja de Manaus pode ver um pedido
  das 23h30 no dia dela, e a administração, no dia seguinte.
  - **API:** `ReportPeriod` vale no painel de indicadores, nos relatórios e CSVs, na saúde das lojas, na conciliação de
    pagamentos, no extrato, na trilha de auditoria e no Financeiro da loja. O histórico do entregador ("Hoje" e
    semana) usa o fuso da loja dele. As horas dos CSVs da administração também saem em Brasília, e não mais em UTC.
  - **Site:** os filtros usam `localDaysAgo` (`app/date-only.ts`), o dia do aparelho de quem usa a tela.
  - **Sem `CONVERT_TZ` por nome:** a imagem `mariadb:11.4` nova traz as tabelas de fuso, mas o banco da VPS não foi
    conferido `(a confirmar)`; por isso a diferença de horas vem do Java. Vale uma diferença só por período: serve para
    os fusos do Brasil, sem horário de verão desde 2019.
  - **Conferido no staging em 24/12:** como administrador (`5fab594`), 103 pedidos, 33 deles depois das 21h, todos no
    dia certo no relatório diário e nos indicadores; como loja 1 (`603e170`), 54 pedidos, 11 deles à noite, também.
    **Falta** o histórico do entregador: sem entregas recentes, a lista viria vazia.
- **Dia local fora dos relatórios (PR #191):** o mesmo defeito atingia desconto e fatura, provado com
  testes no MariaDB com o relógio às 21h30 de Brasília, que falhavam antes da correção. Vale o fuso da loja, ou
  Brasília quando não há loja.
  - **Campanhas:** o desconto começava e acabava às 21h da véspera; agora vale do início do primeiro dia ao fim do último.
  - **Anúncios:** a mesma regra, no fuso da loja do anúncio; os da plataforma seguem Brasília.
  - **Pedido recorrente:** a pausa é comparada com o dia da entrega na loja, e não com a data em UTC.
  - **Fatura:** a data e a hora saem no fuso da loja; saíam em UTC, 3 horas adiantadas em relação a Brasília.
  - **Cupom da loja:** com validade, perdia o último dia inteiro; agora vale até 23:59:59 dele, e uma data inexistente
    responde 400. A tela de cupons ainda não envia a validade: só a API aceita. Cupons já gravados não mudam.
  - **Conferido no staging em 24/12:** a fatura do pedido 107 saiu com 04/11/2026 22:03, a hora local. Campanhas,
    anúncios, pausas e cupom dependem do relógio depois das 21h e estão cobertos só pelos testes.
- **Status em inglês nos painéis (PR #192):** o pedido concluído aparecia como "completed" no "Por status" do
  Financeiro da loja, visto no staging em 24/12. Faltava o nome na tabela que os painéis usam, que agora
  fica em `app/labels.ts`, com teste que cobra todos os status da API. Conferido no staging em 24/12, como loja e como
  administrador.
- **Risco aceito (PR #181):** a GHSA-qrf8-rpgm-gx6r (CVE-2026-59414, Spring Boot 3.5.16) passou a crítica em 22/12
  e só tem correção no Spring Boot 4. O dono aceitou como risco documentado: a API não usa o Spring Security.
- **Risco aceito (PR #188):** a GHSA-cqhh-73qg-8434 (CVE-2026-59313, `spring-webmvc` 6.2.19) passou a crítica em
  23/12. A correção aberta só existe no Spring Boot 4; a 6.2.20 exige suporte pago. O dono aceitou: a API não usa
  rotas funcionais nem SSE. São quatro críticas aceitas no `ci.yml`, a rever na migração.

**Alertas que ficaram desligados de 09/12 a 22/12.** O alerta de disco (`DiscoBaixo`) e os dois da Easy Prospect
tinham sido criados direto na VPS em 01/12 e só estavam na PR #160, ainda aberta. O deploy de 09/12
(`cc358ee`, 17:01 UTC) apagou os três, porque o `rsync --delete` remove o que não está no repositório. Voltaram com
a #160 (`b89b878`): 12 regras carregadas, nenhuma disparada, todos os alvos no ar, e continuaram depois dos dois
deploys seguintes. A sonda da Easy Prospect não
tem dados entre 09/12 17:28 e 22/12 18:28 UTC; antes do buraco, registrou falhas em 08/12 e 09/12
`(causa a confirmar)`. **Regra:** configuração feita na VPS só está segura depois de mesclada na `main`.

### 0.3 Produção na VPS e staging com limites (16/11/2026)

**Teste de carga, nível 3 repetido com a rede de casa livre** (16/11, 04:20–04:51 UTC). O resultado foi o
mesmo de 14/11: ruptura com cerca de 700 clientes, teto de ~306 chamadas/s na API, 3,57% de erros (quase
todos tempo esgotado ao abrir a conexão TCP), carga de 30–33 em 2 núcleos e nada caiu; o alerta
`FoodieCapacityLimit` foi para `pending` às 04:32 e para `firing` às 04:42. Conclusão: os tempos esgotados
vêm da VPS saturada, não da internet de casa. Os dados de carga foram apagados depois. Detalhes e linha
do tempo em `RESULTADO_TESTE_CARGA_2026-11-11.md`, "Nível 3, segunda rodada".

**Decisões do Werner (16/11):**
- a produção fica **na VPS atual** (B2, 07/11) e o **staging continua ligado**, com limites de memória e
  CPU (B2.1);
- staging e produção são **dois projetos Compose separados, com o mesmo `docker-compose.yml`**, cada um com
  árvore, `.env`, banco, volumes e rede próprios. Banco compartilhado e Compose separado foram descartados.

**PR #150 (mesclada e publicada no staging, `f06c15e`):**
- o nome do projeto vem de `COMPOSE_PROJECT_NAME` no `.env` (sem ele, o Compose subiria um banco vazio, e o
  deploy para antes); limites de memória e CPU por variável;
- o `deploy.sh` recebe `FOODIE_ENV`, confere tudo antes de alterar qualquer coisa e, na produção, só aceita
  o commit que está no staging;
- `conferir-env.sh` recusa a produção com padrão de staging (conta de teste do Mercado Pago, e-mail em
  `log`, Sentry ou domínio de staging, endereço `sslip.io`) ou com segredo igual ao do staging, sem nunca
  mostrar valores;
- o `seed` e o `load:setup` recusam a produção; a `implantacao:inicial` cria o administrador e os planos;
- botão de publicação na produção, `deploy-ci.sh` versionado, backup da produção no R2 e
  `RUNBOOK_VPS.md` §13. Desenho e plano: `docs/superpowers/specs/2026-11-16-ambiente-producao-design.md` e
  `docs/superpowers/plans/2026-11-16-ambiente-producao.md`;
- revisão independente sem achados críticos; os importantes foram corrigidos. O CI pegou um defeito real
  (o `deploy.sh` carregava a lib do pacote antes de conferir CRLF), corrigido no `1c4aa3e`. Ficaram
  pequenos itens anotados na descrição da PR.

**Staging na VPS (16/11):**
- antes do merge: backup `foodie_platform-20261116-161151.sql`, `COMPOSE_PROJECT_NAME=foodie-staging` no
  `.env` (cópia em `.env.bak-20261116-1612`) e `deploy-ci.sh` novo instalado (o antigo em
  `deploy-ci.sh.bak-20261116`);
- depois da publicação: os mesmos volumes `foodie-staging_*`, nenhum `deploy_*`, dados preservados (16
  usuários, 6 lojas, 103 pedidos) e os limites aplicados;
- k6 nível 0: 14 de 14 checagens, 0 erros em 217 chamadas. Depois do teste, a API ficou em 500 MB de
  640 MB, sem reinício. **Conferência de 24 h agendada para 17/11 às 14:00** (tarefa
  `foodie-staging-conferencia-24h`); se a API reiniciar por memória, o ajuste previsto é `API_MEMORY=768m`.

**Árvore da produção na VPS (16/11, 19:07 UTC; tarefa 11, passo 1 e parte do 2):**
- criadas `/home/deploy/foodie-production/deploy` e `/home/deploy/releases-production` (750);
- `.env` (600) montado do `.env.production.example`, com os segredos gerados na própria VPS e nunca exibidos:
  senhas do banco, `PAYMENTS_TOKEN_KEY` e o par VAPID. Nenhum é igual ao do staging;
- nada subiu. O `conferir-env.sh production` aponta **9 erros, todos dependentes do Werner**: `FOODIE_DOMAIN`,
  `MAIL_FROM`, `SPRING_MAIL_HOST`, `MERCADOPAGO_CLIENT_ID`/`SECRET`/`WEBHOOK_SECRET`,
  `SUBSCRIPTIONS_ACCOUNT_ACCESS_TOKEN`/`PUBLIC_KEY` e `WEBPUSH_SUBJECT`. O Sentry da produção ainda está vazio.

**Reinício da VPS (16/11, ~19:45 UTC; tarefa 10 / B12):**
- antes: backup do Foodie `foodie_platform-20261116-194425.sql` e do StoryVerse `backups/20261116T194426Z`
  (só na VPS: o envio remoto do StoryVerse não está configurado);
- kernel `6.8.0-138` → `6.8.0-149`, sem reinício pendente, swap zerado. Voltaram sozinhos o staging do Foodie
  (schema `081`, limites mantidos), o StoryVerse, o Umami e o Caddy de borda;
- a janela de observação de 24 h do staging recomeçou com o reinício; a conferência de 17/11 mede daqui.

**Alertmanager recuperado (16/11, noite):**
- no reinício o Alertmanager não subiu. O `rsync --delete` do `deploy.sh` tinha apagado `monitoring/.env`
  (token do Telegram) e `monitoring/alertmanager.rendered.yml`, que ficam fora do git; o contêiner seguia com o
  arquivo aberto até o reinício. Não havia cópia em nenhum snapshot nem no R2;
- **PR #153** (`8b10078`): o rsync preserva os dois arquivos e o snapshot do código não os guarda;
- o Werner recriou o `monitoring/.env`. Ao subir, o contêiner dava `permission denied`: o arquivo é montado
  como secret e o Alertmanager roda como `nobody` (65534). Resolvido com `chown 65534:65534` na VPS e, no
  repositório, na **PR #154** (`67a704b`): o `render.sh` entrega o arquivo a esse uid e troca por renomeação;
- alerta de teste entregue no Telegram (1 envio, 0 falhas). As duas correções chegam à árvore da VPS no
  próximo deploy.

**Observação:** o `deploy/.env` do staging tem permissão `664` (o grupo `deploy` lê os segredos). Já era
assim; não foi alterado `(a decidir)`.

### 0.1 Assinatura — achado e correção P0 (03/11/2026)

O staging estava com as **três assinaturas `expired` desde 01/11** e **zero** linhas em
`subscription_charges`. A causa não era só a `V077`: os dois `docker-compose` **não
repassavam nenhuma variável `SUBSCRIPTIONS_*`** para a API. O `.env` até podia ter os
valores, mas o container nunca os recebia; `allow-real-charges` ficava `false` e o job
não criava cobrança — sem log. Confirmei no container: nenhuma variável
`SUBSCRIPTIONS_*` presente.

A correção P0 (PR #93, publicada em 03/11 no `f4dd4c8`) faz:

- repassar `SUBSCRIPTIONS_*` (e as demais variáveis lidas pela API) no `docker-compose`
  local e no de deploy, com os `.env.example` correspondentes;
- logar no start e a cada rodada do job quando a cobrança real está desligada;
- permitir que o admin **reative** uma assinatura `expired`/`suspended`/`cancelled` pelo
  painel: o `PATCH` limpa `delinquent_since`, agenda `next_charge_at = NOW()` e o job
  gera a cobrança do ciclo; a tela de Promoções ganhou o botão **Reativar**;
- impedir a regressão com `scripts/check-compose-env.mjs` no `pnpm verify` (toda variável
  do `application.yml` tem de estar declarada no serviço da API dos dois Compose).

**Estado depois do deploy de 03/11:** o container já recebe as `SUBSCRIPTIONS_*`
(a checagem no `pnpm verify` garante isso), mas o `deploy/.env` está com
`SUBSCRIPTIONS_ALLOW_REAL_CHARGES=false` e os tokens vazios. As três assinaturas
continuam `expired` e `subscription_charges` continua vazia. **Falta:** preencher
`SUBSCRIPTIONS_*` no `deploy/.env` (valores com o Werner), reativar as três
assinaturas no painel e conferir a geração das três cobranças Pix no sandbox.

**Fechado em 07/11:** a cobrança foi ligada no staging, as três cobranças Pix nasceram e a loja 1
pagou com cartão de teste; o webhook conciliou sozinho (200) e a assinatura ficou `active` até 07/12.
Detalhes no `CHECKLIST_LANCAMENTO.md`, itens A2 e A3. Achados: o Pix da assinatura saía sem o nome do
pagador, o que impedia o teste no sandbox (corrigido na branch `fix/assinatura-pix-pagador`), e o
prazo do Pix (`expires_at`) ficava vazio. Numa order real do staging (07/11), o prazo vem em
`transactions.payments[].date_of_expiration` (padrão de 24 h), e o gateway só lia a order; corrigido
na branch `fix/prazo-pix-orders`. No mesmo dia, os subdomínios de papel ganharam HTTPS (correção no
Caddy compartilhado, `RUNBOOK_VPS.md` §9).

### 0.2 O que entrou no deploy de 03/11 (`f4dd4c8`)

- **P0 da assinatura** (PR #93): Compose repassa `SUBSCRIPTIONS_*`, log de cobrança
  desligada, reativação de assinatura expirada pelo admin e checagem do Compose no
  `pnpm verify`.
- **Fronteira do super-admin** (PR #93): saíram as escritas administrativas de
  disponibilidade/tags da loja; o extrato individual do restaurante saiu do admin.
- **Importação de catálogo por CSV** (PR #95): endpoint com `dryRun`, criação/atualização,
  botão no painel e `smoke:import`.
- **Origem/CSRF** (PRs #96 e #97): `OriginCheckFilter` valida `Origin`/`Referer` nas
  escritas com cookie; o padrão cobre o domínio base, os quatro papéis e a API. Testado
  no staging: origem desconhecida responde **403**; domínio base e `cliente.` passam
  para a validação normal do login (**400**, sem corpo).
- **Documentação** (PR #93): ESTADO_ATUAL, RUNBOOK, README e plano de testes atualizados.

## 1. O que é o Foodie hoje

Plataforma de delivery com **modelo descentralizado**: o **lojista** opera a
própria loja (catálogo, horário, pedidos, mesas, PDV) e é **dono da venda**.
A **Foodie** cobra **assinatura** da loja, não comissão sobre a venda.

> **Decisão de 05/10/2026 (dono do produto): a Foodie só trabalha com a assinatura e o suporte.**
> Todos os valores do pedido são de **responsabilidade exclusiva da loja**: a venda, o frete, a gorjeta,
> o cashback e o **estorno**. A obrigação de estornar é da loja; a Foodie não recebe, não guarda e não
> devolve dinheiro de pedido. Consequências no código, ainda pendentes: §4, "Decorrências da decisão de
> 05/10".
>
> **Reafirmado em 14/10/2026 (dono do produto):** o **estorno é sempre responsabilidade da loja**. A
> conta da empresa que mantém o sistema (a que recebe a assinatura) **ainda está em discussão**. O
> **chargeback** (contestação da compra pelo cliente no banco ou na bandeira do cartão) **também é da
> loja** (decidido em 14/10). Como a cobrança cai na conta Mercado Pago da loja, a disputa chega a essa
> conta; falta deixar isso escrito no contrato com as lojas.
>
> **3DS decidido em 14/10:** o desafio do banco emissor será **mostrado na tela do cartão** (em vez de
> recusar o pagamento).

**Legado de terceiros (v9) — removido por completo.** Saiu do repositório em
25/09/2026 (commit de remoção do código legado) e da VPS na mesma data. Não existe mais `admin-panel`, `web`,
`app-*` nem `payment-gateway` na árvore. Em **01/10/2026** a limpeza foi
completada a pedido: a pasta `reference/flutter-apps/` (os três apps do pacote)
e a tag `legacy-v9` foram removidas — a tag também do remoto. Não há
licença do pacote comercial, então ele não fica no repositório nem como atalho.
Em **06/10/2026** o histórico do Git foi reescrito e o repositório passou para a
organização `axyonsoftwarehouse`. O código do pacote **não existe mais em nenhum commit**,
e o repositório antigo foi excluído. O registro da auditoria está em
`docs/AUDITORIA_LEGADO_2026-10-01.md`.

**Plataforma própria** (`platform/`): Java 21 + Spring Boot (API), Next.js
(web), MariaDB isolado, deploy próprio. **É aqui que o projeto vive.**

## 2. O que está pronto (verificado)

### Fundação
E01 RBAC admin, E02 Configurações, E03 Arquivos/storage.

### Inteligência e dinheiro
E04 Dashboard, E05 Relatórios de ganhos, E06 Relatórios operacionais,
E07 Gestão de clientes, E15 Financeiro.

### Comercial e pessoas (Onda 2)
E11 Carteira do cliente, E12 Fidelidade, E13 Cashback, E14 Referral,
E16 Gorjeta, E08 Restaurantes, E09 Entregadores, E17 Campanhas, E19 Banners,
E27 Fatura, E28 Motivos de cancelamento, E29 Reembolso, E36 Templates de
mensagem.

### Recorrência e conteúdo (Onda 3)
E20 Assinatura SaaS, E21 Recorrência do cliente, E22 Cuisines, E23 Atributos,
E24 Nutrição, E25 Moderação, E18 Anúncios, E32 CMS/páginas, E33 Landing,
E34 i18n admin, E35 Analytics, E37 Configurações de terceiros.

### Experiência e integrações (Onda 4)
E38 Chat (interface do pedido pronta desde a PR #89), E39 Favoritos, E40 Mapa/rastreio, E41 Busca por voz,
E42 Tema/PWA, E43 IA de cardápio, E44 Interesses, E45 Gateways, E46 SMS,
E47 Social (**Facebook ✅** via `/auth/social/facebook`, Google ✅; **Apple
pendente** — não há código Apple no backend).

### Ciclo do cliente e do pedido
- Catálogo por restaurante/categoria/produto/zona
- Endereço, carrinho persistente, checkout transacional com idempotência
- Ciclo do pedido com estados normais e excepcionais
- Home pública em `/`, login em `/entrar`, navegação por restaurantes
- Página pública `/para-restaurantes` (S01, 09/11): planos ativos com preço lidos de
  `GET /public/subscription-packages`, teste grátis, perguntas frequentes e chamada para o WhatsApp
  das configurações do admin (grupo Analytics, campo WhatsApp). Publicação no staging **(a confirmar)**
- Tipos de pedido: entrega, retirada, consumo no local, PDV de balcão

### Deploy e verificação
- **Homologação pública:** `staging.2.29.42.104.sslip.io`
- **884 testes Java** (12 de integração) + tipos TypeScript + build Next + checagem do Compose (`VERIFY_INTEGRATION=1 pnpm verify`)
- Smokes: pedido, carrinho, exceções, contas e cobertura por CEP (`pnpm smoke:cart`,
  `smoke:exceptions`, `smoke:auth`)
- Teste de carga: `pnpm load`
- **Maven Central com 429** (derrubou o CI duas vezes em 23/12, sem defeito no código): desde 24/12 a `Auditoria Java`
  repete o scanner até 3 vezes (30, 60 e 120 s), só em erro dele, e o Maven do `Dockerfile` da API, também usado no
  deploy, insiste por ~3 min em vez de ~30 s. Erro que persiste e crítica nova continuam falhando.
  Não cobre bloqueio longo: em 24/12 o CI da `main` falhou no build da imagem depois de 6 min de recusa e passou ao
  ser refeito
- Monitoramento: Prometheus + Alertmanager + Blackbox em `platform/monitoring`,
  alertas no Telegram (`.hermes.md`)

## 3. O que está no limbo (feito, mas precisa confirmar)

- **Taxa de entrega por bairro, definida pela loja** — PR 1 feito em 09/11 (branch
  `feat/taxa-por-bairro`, migration `V080`): a zona passou a ser o bairro do CEP (ViaCEP, depois
  BrasilAPI, com cache) e a taxa, o mínimo e o tempo passaram para o vínculo loja × bairro; as faixas
  de CEP e a taxa por km saíram. Desenho e decisões em
  `docs/superpowers/specs/2026-11-09-taxa-por-bairro-design.md`. **Ao publicar no staging, rodar o
  seed uma vez** (grava os CEPs de demonstração no cache). Falta o PR 2 (tela "Área de entrega" da
  loja). Publicação no staging **(a confirmar)**.
- **Descontos são da loja** — implementado em 03/10 e **publicado em 05/10** (`c910409`, PR #39,
  schema `056`): o campo `restaurants.discount_percent` saiu (migration `V056`) e o admin passou a
  **só ler** campanhas e cupons, que agora pertencem sempre a uma loja. Efeito conferido no banco do
  staging: `BEMVINDO` e `FRETE10` (globais) foram apagados e sobrou só o `CANTINA15`, da loja.
- **Apple Sign In** (E47) — pendente (confirmado: sem código Apple)
- **S3 storage** (E03/E37) — abstração pronta (`StorageProvider`), driver S3 não
  implementado; driver não configurado responde **503**
- **i18n (E34)** — **encerrado: a plataforma é só em português.** A camada de tradução saiu em
  01/10 (PR #10): os 156 textos que passavam pelo dicionário viraram literais nos componentes, e
  saíram o `messages.ts` (509 entradas em pt/en/es), o provider, o hook e o seletor de idioma —
  que oferecia EN/ES e entregava **tela misturada**, porque o percurso do cliente (carrinho, pedidos,
  perfil, cardápio) nunca traduziu. Em **02/10** saiu o que restava: a aba *Traduções* do painel
  Conteúdo (que voltou a ser só *Páginas*), o `TranslationController` (`/admin/translations` e
  `/public/translations/{locale}`, sem nenhum consumidor), os quatro registros de exemplo do seed
  e a tabela (`V055` derruba a `translations`; a criação fica em `V046` como histórico). O contrato
  do `api-client` foi regerado.
- **Cache offline do catálogo** (E42) — entregue: busca, tags e detalhe do prato ficam no `localStorage` por 7 dias e são usados quando a rede falha, com aviso de dados salvos
- **Importação em massa de catálogo** (E23) — entregue na PR #95 (CSV com dry-run, criação/atualização e smoke)
- **Imagens de mock dos restaurantes** na home — cosmético
- **Homologação funcional no staging** de recorrência e campanhas — o código
  está pronto e testado, mas ainda não foi validado em ambiente publicado

### Pagamentos online — o que já está provado e o que falta

**Provado no staging (02/10 e 03/10):** o Pix sai do nosso checkout com **QR de verdade**
(`POST /v1/orders` → `201`) e o cartão foi **pago pelo Card Payment Brick** (`paid`/`accredited`) —
telas `PixPayment.tsx` e `CardPaymentForm.tsx`.

**Provado de ponta a ponta em 05/10, sem intervenção:** o **pedido #23** (Pix com "Pagar agora", cliente
`APRO Cliente Teste` #18, order `ORDTST01M46YWNX5DQS3…`) foi criado às 21:18:05 UTC. O QR saiu em 2 s, e o
Mercado Pago **aprovou e notificou sozinho**: duas notificações automáticas, às 21:18:08 e 21:18:12, as
duas **200**. O pedido virou **`paid`/`accredited`** às 21:18:12, sem reenvio pelo painel. No dia
anterior, o pedido #22 tinha mostrado a mesma aprovação automática, mas com as notificações em **401**
(ver o item 3 abaixo).

**Provado no staging em 04/10, com a assinatura do provedor conferida:** os Pix dos pedidos **#19 e
#20** (cliente `APRO Cliente Teste`, orders `ORDTST01M423…` e `ORDTST01M4250…`) estavam
`processed/accredited` no Mercado Pago e `pending` no Foodie. A notificação de cada um foi reenviada pelo
"Simular notificação" do painel. O webhook respondeu **200**, conferiu a assinatura com o segredo e
**consultou a order no provedor**, e os dois viraram **`paid`/`accredited`** às 17:43 UTC. Passo a
passo de teste: **`docs/PAGAMENTOS_MODO_TESTE.md`**.

**Por que não funcionava (resolvido em 04/10 e 05/10).** Eram três causas, e uma escondia a outra:
1. **Segredo errado e webhook sumido do painel.** O segredo gravado em 03/10 não era o que o provedor
   usava, e depois das 00:51 de 04/10 não havia webhook configurado em nenhuma aplicação. Foi refeito em
   *App-Checkout-Transparente-Foodie → Webhooks → Modo de teste*: URL
   `https://api.staging.2.29.42.104.sslip.io/webhooks/mercadopago`, evento **Order (Mercado Pago)** e
   segredo novo gravado. **Não clique em "Salvar configurações" nem em "Redefinir" nessa tela.** Cada
   clique gera outro segredo, e todo webhook volta a dar 401.
2. **Id em minúsculas no manifesto (PR #35).** Com o segredo certo, só o manifesto com o `data.id` na
   **caixa original** reproduz o `v1` recebido. A **PR #37** (`8ab5d33`) corrigiu isso: a verificação
   aceita a caixa original e também minúsculas (a forma da documentação).
3. **Dois segredos, um por aplicação.** A order é criada com as credenciais do vendedor de teste, cuja
   aplicação (**TestApp-51fff93c**, nº `6605070341049080`) assina as notificações automáticas com **o
   segredo dela**. O "Simular" da aplicação principal usa o outro segredo. O Mercado Pago espelha na
   TestApp o webhook configurado na principal, mas o segredo da TestApp só aparece depois de salvar a
   configuração na conta do vendedor de teste (*TestApp-51fff93c → Webhooks → Modo de produção*). A
   **PR #42** (`38d5492`) faz o `MERCADOPAGO_WEBHOOK_SECRET` aceitar **vários segredos separados por
   vírgula**. O staging guarda os dois desde 05/10 às 21:15 UTC (o `.env` anterior ficou com backup na
   VPS como `.env.antes-segredo-testapp-*`). **O `gravar-segredo-webhook.bat` grava um valor só:** se for
   usado, ele apaga o segundo segredo, e as notificações automáticas voltam a dar 401.

**Endurecimento (05/10):** o `WebhookVerifier` passou a **falhar fechado** — sem
`MERCADOPAGO_WEBHOOK_SECRET` a notificação é recusada (**401**), em vez de aceita sem conferência. O
staging já tem o segredo (04/10), então nada muda por lá; o que muda é que um ambiente sem a chave deixa
de aceitar notificação de qualquer origem.

**Para não se perder:** as credenciais de teste são do **vendedor de teste**
`TESTUSER4062510080958592865` (User ID `3588446200`), não da conta principal. É por isso que as orders
são `ORDTST…`. O resultado do teste depende do **primeiro nome do cliente**: `APRO` aprova, `OTHE`
recusa e assim por diante.

**Falta para fechar:**
1. ~~**Pix e cartão novos, do começo ao fim, sem reenvio manual**~~: **feitos em 05/10**. Pix: pedido #23.
   Cartão: pedido **#26** (Mastercard de teste, titular APRO), aprovado na própria cobrança às 21:41:53
   UTC, com a notificação automática em **200** às 21:41:54. Esse teste revelou dois defeitos, corrigidos na
   **PR #46** (`0273c0d`): o cartão aprovado na hora ficava sem `confirmed_at` e sem a conferência de
   valor, e um aviso antigo ("Pedido cancelado.") escondia o "Pagamento aprovado". O registro do #26 foi
   gravado antes da correção e continua sem `confirmed_at`.
2. ~~**Estorno pelo admin**~~: **feito em 05/10**. Até a **PR #48** (`b7fe4bf`), o estorno só mudava o
   registro no Foodie: o pedido #23 ficou `refunded` aqui e continuou pago no Mercado Pago, e segue assim,
   porque foi estornado antes da correção. Agora o estorno de pagamento online chama
   `POST /v1/orders/{id}/refund` **antes** de marcar `refunded`, e o webhook registra estorno feito no
   painel do Mercado Pago. Prova: o pedido **#26** (cartão) foi estornado pelo admin às 22:31:50 UTC.
   Ficou `refunded` no Foodie e **`refunded` no Mercado Pago** (R$ 57,80), e o webhook seguinte (22:31:52,
   **200**) não reverteu duas vezes. Ainda faltam os prints para o cartão `1nguT9bv`.
3. **Credenciais de teste expostas (02/10, 04/10 e 05/10): não serão trocadas no staging.** Decisão de
   14/10: **todas as credenciais serão trocadas na ida para produção**, que vem em breve. Fica como
   item da prontidão de produção (§4), não como pendência do staging. O `.env.bak` da PR #23 continua no
   histórico do GitHub — por isso nenhuma credencial de teste pode ser reaproveitada em produção.
4. **Decidir o 3DS** (cartão `PCLXrYCa`) e conferir se a conta tem **chave Pix registrada** (o provedor
   exige para produção). O 3DS é a **verificação extra do banco emissor** na compra com cartão (código
   por SMS ou confirmação no app do banco). Hoje, quando o provedor pede essa verificação (status
   `CALL`), o Foodie não mostra o desafio ao cliente e o pagamento fica sem desfecho. **Decidido em
   14/10: mostrar o desafio na tela do cartão** (em desenho).
5. **Produção ainda não existe.** A URL de produção no painel está vazia e não há credencial de produção
   na VPS. A decisão comercial foi tomada em 05/10: o dinheiro é da loja. A **conta de recebimento por
   loja** está implementada (§4): cada loja conecta a própria conta, e a Foodie não tem conta global
   (`MERCADOPAGO_ACCESS_TOKEN` e `MERCADOPAGO_PUBLIC_KEY` foram removidos). Falta o teste de ponta a
   ponta no staging.
6. **Risco para produção: bloqueadores do navegador quebram o formulário do cartão.** Em 05/10, no
   Firefox, o Card Payment Brick só abriu depois de desligar **o escudo do Firefox e o uBlock Origin**.
   Os dois bloqueiam `secure-fields.mercadopago.com`, e o SDK quebra sem avisar. Clientes reais com
   Firefox no modo rígido, Brave ou bloqueadores vão esbarrar nisso. O Pix não é afetado. Desde a PR #44,
   a tela explica o bloqueio depois de 15 s. Detalhes e opções: `PAGAMENTOS_MODO_TESTE.md` §7.
7. Limpeza menor: o `.env` do staging ainda tem `MERCADOPAGO_SANDBOX` e `MERCADOPAGO_NOTIFICATION_URL`,
   que nenhum código lê desde 03/10.

> **Correção de duas informações antigas.** "Geração automática de pedidos
> recorrentes: job pendente" e "desconto de campanha no checkout: follow-up"
> **não valem mais**. Ambos estão implementados: `RecurringOrderRunner`
> (`@Scheduled`, a cada 60s) e `OrderService` gravando `campaign_discount_cents`.
> O `PENDENCIAS_IMPLEMENTACAO_2026-09-28.md` já registra isso; o que falta é
> homologação funcional no staging, não implementação.

## 4. O que está pendente (backlog vivo)

### Prioridade alta — antes de operação comercial
*(do `PENDENCIAS_IMPLEMENTACAO_2026-09-28.md`)*

- **Cobrança real da assinatura** — hoje cria transação, não cobra provedor.
  **Servidor implementado e no ar** (PR #46, migration `V069`): cobrança Pix por ciclo na conta Mercado
  Pago da Foodie (credenciais por ambiente), webhook idempotente com roteamento próprio, renovação e
  carência. O **trial é de 15 dias** (`SUBSCRIPTIONS_TRIAL_DAYS`): não é cobrado enquanto corre e a
  **primeira cobrança sai no fim dele**. **Telas no ar desde a PR #69** (migration `V072`): a loja vê e
  paga a assinatura em `/painel/assinatura`, por Pix ou cartão (Card Payment Brick, com a verificação
  3DS na tela), e o admin vê a aba **Assinatura** na ficha da loja, só leitura. O cartão só aparece com
  `SUBSCRIPTIONS_ACCOUNT_PUBLIC_KEY` configurada (no staging, `(a confirmar)`). Falta o **roteiro
  funcional no staging**.
  **Estado em 03/11:** as três assinaturas do staging estavam `expired` e `subscription_charges`
  estava vazia. O Compose não repassava `SUBSCRIPTIONS_*`; a correção está na branch
  `fix/assinatura-p0` (§0.1). Depois do deploy, reativar as três no painel e conferir as cobranças.
  Spec `docs/superpowers/specs/2026-10-15-assinatura-cobranca-real-design.md`,
  plano `docs/superpowers/plans/2026-10-15-assinatura-cobranca-real.md`.
- **Pix/cartão online direto para a loja**: a cobrança, o webhook e o estorno foram provados no staging
  em 05/10 (ver "Pagamentos online"), mas com uma conta só, a da plataforma. A **conta de recebimento
  por loja está implementada** (vinculação OAuth da conta Mercado Pago de cada restaurante, usada na
  cobrança, na consulta, no webhook, no estorno e no checkout) desde 06/10 — **antes da migração do
  repositório**, então os PRs daquela numeração não existem mais; o código está no `main` desde `aeb7cc1`.
  **Pendente: o teste de ponta a ponta no staging** (Pix, cartão e estorno com a conta da loja
  conectada, e webhook sem reenvio manual); até lá, não está provado. A flag
  `PAYMENTS_ALLOW_DIRECT_ONLINE_CHARGES` está **ligada no staging** e desligada por padrão no código.
  **Em produção ela não pode ser ligada com a conta global**, porque a Foodie passaria a receber dinheiro
  de pedido.
- **Acerto do passivo antigo de carteira** — `ledger_entries` e `payout_requests`

#### Decorrências da decisão de 05/10 (valores são da loja)
- ~~**Estorno pela loja**~~: **implementado em 06/10** (spec `docs/superpowers/specs/2026-10-06-estorno-pela-loja-design.md`).
  A loja estorna os próprios pedidos e decide os pedidos de reembolso em **Pedidos**. Para isso precisa da
  permissão `payments.manage`, e pedido de outra loja dá 404. O admin age **só como suporte**: precisa de
  `support.act`, informa um motivo de 10 a 255 caracteres, e a ação vai para a trilha da loja, que recebe um
  aviso. Um estorno direto também fecha o pedido de reembolso que estiver aberto. O cliente só pode pedir
  reembolso de pedido pago.
  **Estorno automático (PR #57, 06/10):** um pedido pago online que é cancelado, recusado ou expira é
  estornado pela conta da loja antes de mudar de status; um pagamento aprovado depois do cancelamento
  também é estornado. **Provado no staging em 06/10:**
  - #33: Pix cancelado pelo cliente, estornado automaticamente;
  - #32: estornado pela loja; ele tinha expirado com o código antigo e ficado pago;
  - nos dois, a order ficou `refunded` no Mercado Pago, consultada com o token da loja.
- **Entrega e gorjeta** (era "quem financia", decisão contratual): **são da loja**. **Implementado em 07/10/2026**:
  o razão não credita mais frete/gorjeta ao entregador; a carteira de repasse (saque, métodos e solicitações) saiu
  da API e da interface, e o entregador passou a ver um **extrato informativo** em `/painel/ganhos`, calculado dos
  pedidos (`/me/earnings`). A loja remunera o entregador fora da plataforma.
- **Cashback** (era "quem paga"): **é da loja**. **Implementado em 07/10/2026**: as regras globais foram desativadas
  (migration `V060`) e o fallback global saiu do cálculo; só a loja cria regras e o admin só lê
  (`/admin/rewards/cashback-rules`). Fora de escopo: a contrapartida contábil do cashback no razão.
- **Entregador da loja e despacho pela loja** (decisão de 08/10/2026): o entregador é **exclusivo de uma loja**
  (`users.restaurant_id`). **Implementado e publicado em 08/10/2026 (PR #16, `57edf31`, migration `V061`)**: a loja
  cadastra, aprova e suspende os entregadores em **Equipe** (`/restaurant/couriers`, permissão `couriers.manage`),
  atribui/troca/remove o entregador do pedido (`orders.dispatch`) e cancela o pedido depois do aceite, com motivo e
  estorno automático (`orders.cancel`). O admin não cadastra nem aprova mais; como suporte, atribui só entregador da
  loja do pedido e liga a uma loja quem ficou sem loja (`PATCH /admin/couriers/{id}/restaurant`, com motivo).
  A migração `V061` liga cada entregador antigo à loja de **todas** as entregas dele; quem entregou para mais de
  uma loja (ou nunca entregou) fica sem loja até o suporte ligá-lo. No staging havia **um** entregador, o Entregador
  Demo (#3), e ele estava sem loja (entregou para três); em **10/10** o suporte o ligou à Cozinha Demo, com motivo,
  para o roteiro de telas da parte C.
- **Revisão de lógica do backend (08/10/2026) — os cinco itens estão mesclados e publicados.**
  - **A) entrega, gorjeta e cashback são da loja** — PR #15 (`6a81d74`, 07/10).
  - **B) pagamento online** (nova tentativa depois de recusa, sem confirmação manual de pagamento online, sem troca
    para comprovante com cobrança viva, webhook sem regressão de status, loja confirma dinheiro na retirada e no
    local; a loja vê e pode aceitar o pedido antes do pagamento) — PR #17 (`823bbe7`, 08/10).
    **Pendente de prova:** a nova tentativa com o Mercado Pago de verdade — cartão `OTHE` recusado e, em seguida,
    `APRO` no mesmo pedido (o próprio PR registra que isso não foi testado).
  - **C) expiração por tarefa agendada**, não dentro das leituras; o pedido agendado expira 15 min depois do
    horário marcado — PR #18 (`58105f7`, 08/10). Efeito colateral aceito: até 1 minuto de atraso para aparecer
    expirado (antes era imediato na primeira leitura).
  - **D) cashback sobre subtotal menos descontos** (sem gorjeta, frete e taxa de serviço; só se a loja tiver regra),
    **pontos revertidos no estorno** e **cupom recuperando o uso** de pedido morto — PR #19 (`fe49bf9`, 08/10),
    migration `V062`. A base dos **pontos** de fidelidade continua sendo o total: a decisão de 08/10 foi só sobre o
    cashback.
  - **E) indicação vira cupom de desconto da loja**, com valores definidos por ela — PR #20 (`5614257`, 08/10),
    migration `V063`, spec `docs/superpowers/specs/2026-10-08-indicacao-cupom-da-loja-design.md`. O programa é
    **da loja e opcional**: quem indica e quem é indicado ganham cupons pessoais, válidos só naquela loja; o crédito
    em dinheiro da plataforma deixou de existir.
- **Área do entregador (roteiro de 08/10, partes A a D, nessa ordem):**
  - **A) dia a dia na rua** — PR #21 (`a2ce5a9`, 09/10), migration `V064`: área `/entregas` pensada para o
    celular, rota por link do Maps/Waze, Ligar e WhatsApp, localização só durante a entrega (409 fora dela) e
    telefone de contato obrigatório no checkout de entrega.
  - **B) confiança na entrega** — PR #22 (`e416ac9`, 09/10), migration `V065`: código de confirmação opcional por
    loja (padrão desligado, só o cliente vê, 5 erros travam) e falha de entrega com motivo padronizado.
  - **C) motivação** — PR #23 (`a3cf53f`, 09/10), migration `V066`, **publicada**: o cliente avalia o entregador de
    1 a 5 depois da entrega; o entregador vê a própria reputação (média só a partir de 5 avaliações, sem dados do
    cliente); a loja vê a nota na Equipe; meta semanal de entregas e gráfico de ganhos por dia (7 ou 30 dias).
    **Roteiro de telas no staging em 10/10** (celular, claro e escuro): passou de ponta a ponta com o pedido #35.
    Os ajustes achados (contraste no escuro, Perfil centralizado, "Entregas hoje" pela data de criação, pedido
    entregue escondido na lista do cliente, prazo de avaliação na tela) foram corrigidos na PR #24 (`3f7f4ba`),
    publicada e conferida nas telas em 10/10.
  - **D) gestão pela loja** — PR #25 (`91e7887`, 10/10), migration `V067`, **publicada** (especificação:
    `docs/superpowers/specs/2026-10-10-entregador-gestao-loja-design.md`): "Estou disponível" abre um
    turno (registro de jornada na `courier_shifts`) e a posição só é compartilhada em turno ou em entrega; o quadro
    da loja sugere o entregador disponível mais perto (linha reta), sem atribuição automática; a página
    "Entregadores" mostra o mapa (Leaflet + OpenStreetMap) e a lista; a Equipe mostra as horas em turno.
    **Roteiro de telas no staging em 10/10** (celular, claro e escuro): passou de ponta a ponta com o pedido #45 —
    turno com GPS negado ("Sem localização" e "Sem sinal" para a loja), posição simulada no navegador ("Disponível",
    111 m, "Mais perto"), mapa e popup, atribuição em um toque, quadro fora do ar (volta o seletor simples), encerrar
    com entrega em mãos, 409 depois de entregar e horas na Equipe. A Cozinha Demo ganhou endereço de teste pelo admin
    (Praça do Ferreira). Ajustes achados, corrigidos na PR #26 (`6d81dc8`): o reenvio do entregador
    parado saía a cada 60 s (não 30 s); o aviso "Cadastre o endereço da loja" levava a Configurações, onde a loja não
    tem esse campo (só o suporte cadastra); e a entrega em dinheiro (parte A) usava `window.prompt`/`confirm`.
    **Conferidos nas telas do staging em 11/10** com o pedido #46 (dinheiro na entrega, R$ 25,89): o valor em
    dinheiro é pedido na própria tela, recusa valor menor que o total e conclui com "Troco de R$ 4,11", sem chamar
    `prompt`/`confirm`/`alert`; parado em turno, a posição saiu a cada 30 s (12:53:11 → 12:54:41 UTC, todas 200), e
    parado em entrega, a cada 15 s; o aviso novo da loja sem endereço ("Peça ao suporte Foodie") está no JavaScript
    servido, mas não foi visto na tela, porque a Cozinha Demo tem endereço. Achado do mesmo roteiro: o campo do
    dinheiro vinha preenchido com o total, e o toque no meio do número misturava o que se digitava ("25,2089").
    Corrigido na PR #27 (publicada em `35afad4`): o campo vem vazio, com a dica "0,00" e os atalhos "Valor exato" e
    "Troco para" (quando o cliente informou). **Conferido nas telas do staging em 11/10** com o pedido #47 (R$ 41,90,
    troco para R$ 50): vazio pede o valor, digitar 45 dá "Troco: R$ 3,10", os atalhos preenchem 41,90 e 50,00, e a
    entrega conclui com "Troco de R$ 8,10" (pago, R$ 50,00 recebidos), sem janela nativa. Também do roteiro: ao abrir
    os Pedidos, o despacho mostrava por alguns segundos o seletor simples, antes de o quadro carregar; a PR #29
    (publicada em `9acd727`) acrescenta o aviso "Carregando entregadores…" nesse intervalo (o seletor continua
    usável). **Conferido no staging em 11/10** com o pedido #48 (cancelado depois, como teste): o aviso aparece de
    1,1 s a 2,1 s e depois o quadro, sem o seletor simples sem aviso. A Cozinha Demo não tem telefone cadastrado (a retirada mostra "Telefone não informado").
    **Não verificado nas telas:** nome de entregador com HTML no popup do mapa (o código monta o popup como texto).
- **LGPD mínima (04/11/2026, branch `feat/lgpd`, migration `V078`)** — páginas públicas
  `/paginas/termos`, `/paginas/privacidade` e `/paginas/reembolso` com links nos rodapés; aceite
  obrigatório no cadastro (`acceptTerms`, versão gravada em `users.terms_version`) e aviso no login
  social/SMS; **baixar meus dados** (`GET /me/data-export`) e **excluir conta** pelo cliente
  (`POST /me/delete-account`, anonimização que mantém os pedidos para a loja). Spec
  `docs/superpowers/specs/2026-11-04-lgpd-minimo-design.md`. **Falta:** revisão jurídica do rascunho
  dos textos (editáveis em Conteúdo → Páginas) e indicar o encarregado/canal do titular
  `(a confirmar com o dono)`.
- **Ensaio de restauração (04/11/2026), completo:** os arquivos do R2 conferem (SHA-256 e
  cabeçalho `age`), o dump do mesmo dia restaurou num MariaDB descartável com os números do staging
  e o dono decifrou o `.age` do R2 com a chave privada (`MariaDB dump`). Repetir todo mês
  (`RUNBOOK_VPS.md` §5).
- **A receita da Foodie é só a assinatura.** A cobrança real da assinatura (item acima) passa a ser o
  único fluxo de dinheiro da plataforma.
- **Recebimento livre por restaurante** — confirmação de pagamento na entrega
- **Prontidão de publicação** — SMTP real, revisão de origem/CSRF, ensaio de restauração,
  teste de carga na VPS, e **trocar todas as credenciais** (Mercado Pago, segredos de webhook,
  senhas de teste) na ida para produção (decisão de 14/10). **Feito em 20/10:** o **backup externo**
  diário e cifrado no Cloudflare R2 (PR #66: banco, uploads e configuração, cifrados com `age`,
  timer às 06:00 UTC, aviso pelo Healthchecks.io e retenção de 7 dias) e a **observabilidade** pelo
  Sentry na API e no site (PR #65), com um painel no admin (PR #67).
  **Estado em 03/11:** o código do SMTP existe (`SmtpMailService`, `MAIL_PROVIDER=smtp`) e a PR #93
  passou a repassar `MAIL_*` e `SPRING_MAIL_*` pelo Compose; falta configurar um provedor real e
  testar o link de verificação/recuperação. A **origem/CSRF** foi implementada nas PRs #96 e #97
  (`OriginCheckFilter` + domínio base na lista) e validada no staging. O ensaio de restauração do
  R2 foi feito em 04/11. O teste de carga na VPS, a troca de credenciais e o ambiente de produção (domínio, conta
  Mercado Pago e chave Pix) continuam pendentes.
  **Estado em 16/11:** o **teste de carga está feito** (B9: níveis 1 e 4 passaram, o nível 2 foi aceito pelo
  dono com 2 núcleos, e o nível 3 rompeu em ~650–700 clientes sem cair). O **ambiente de produção está
  preparado no repositório** (PR #150, §0.3). Continuam pendentes: domínio, aplicação de produção do
  Mercado Pago, chave Pix, troca de todas as credenciais e e-mail real.

### Prioridade média — produto e governança
- Contrato dos módulos (hoje habilitados manualmente)
- Fronteira do super-admin — **parcial em 03/11/2026:** saíram as rotas de escrita do admin
  para disponibilidade (`PATCH /admin/restaurants/{id}/availability`) e tags da loja
  (`/admin/restaurants/{id}/tags`); o extrato individual do restaurante saiu do admin
  (`/admin/finance/ledger` só aceita `party=admin`) e a tela de Operação aponta para o modo
  suporte. Também saíram as **escritas de perfil/turnos/incentivos de entregador** do admin;
  ficaram as leituras para suporte, o vínculo à loja e a suspensão. **Falta:** revisar os
  relatórios de produtos/clientes que ainda expõem dados individuais.
- Carteira do cliente como meio de pagamento
- Apple Sign In
- Documentação de operação consolidada

### Infra e higiene — verificado em 30/09/2026

O que documentos anteriores traziam sem lastro, agora checado na VPS:

- **Onde vive o código.** `/home/deploy/foodie-platform` é **cópia, não
  clone** (não há `.git`). O que foi implantado é o **conteúdo da pasta
  `platform/`**, então o deploy fica em `.../foodie-platform/deploy` — **não**
  em `.../platform/deploy`. Todo comando nesse caminho errado falha.
- **Não existe** legado para remover: o pacote legado saiu da VPS em 25/09 e o
  scaffold `production` foi removido em 30/09. Esse scaffold **não era de
  terceiros nem tinha dados**: era um andaime criado pelo
  `/root/bootstrap-production.sh` em 15/09 — o mesmo script que criou o usuário
  `deploy` e endureceu SSH/ufw — com Postgres + pgbouncer + Redis em rede
  interna, banco `platform` com **zero tabelas** e Redis com **zero chaves**,
  sem conexões desde a subida (`RUNBOOK_VPS.md` §8).
- **Firewall não tem nada redundante.** `ufw` ativo com 22, 80, 443 — as três
  regras necessárias. O item "limpeza de regras redundantes" **não se aplica**.
- **SSH do root está desabilitado** (`PermitRootLogin no`,
  `PasswordAuthentication no`). O root tem senha (alterada em 16/09), usável só
  pelo console da Hetzner: rotacionar é higiene opcional.
- **Disco: 21%** (7,3 GB de 38 GB) depois da limpeza de **03/10** — ver §5.1. A limpeza anterior
  (30/09) tinha levado de 79% para 43%: 13 GB recuperados, quase tudo cache de build
  (`RUNBOOK_VPS.md` §6). Cada ciclo de deploys volta a encher — 18,84 GB de cache foram recuperados
  em 03/10 —, então **repita a limpeza quando passar de ~70%**.
- **Deploy versionado (resolvido em 30/09).** O procedimento era ad hoc: o que
  existia na VPS era `/home/deploy/releases/<sha>/` com backup e pacote, sem
  script. Agora há `platform/deploy/release.ps1` (no PC) e
  `platform/deploy/deploy.sh` (na VPS), com backup, snapshot, `rsync --delete`,
  conferência de `/ready` e do `schemaVersion`, rollback automático de código e
  registro em `/home/deploy/foodie-platform/.deployed`.
- **Plano da VPS** (CX23) — `(a confirmar)` no console da Hetzner; os recursos
  (4 GB / 40 GB) são compatíveis.

### Decisões de negócio em aberto
- ~~Quem opera: marca própria ou cliente?~~ **Decidido em 07/11: marca própria** (a Foodie opera a plataforma e liga clientes a restaurantes).
- ~~Conta da empresa que mantém o sistema (recebe a assinatura)~~ **Decidido em 07/11: a conta Mercado Pago do Werner.**
- Licença do pacote comercial e do kit visual de terceiros (Figma)
- Tokens do Mapbox configurados?

## 5. Próximo passo único

**Próximo passo único (22/12): registrar o domínio e pedir a marca (D9, B1).** O nome está escolhido e já está no
staging. O e-mail real (C1), o `MAIL_FROM`, a aplicação de produção do Mercado Pago (B3) e a produção no ar (B6)
esperam o domínio. A ordem completa está no plano de ataque do `CHECKLIST_LANCAMENTO.md`.
Rápidos, em paralelo: ligar os alertas de segurança no GitHub (G1, G2), reiniciar a VPS (B12), terminar de
conferir a marca (B14: e-mail real e app da cozinha) e publicar o botão de cancelar assinatura (§0.4).

**(Histórico) Deploy de 03/11** (`f4dd4c8`, schema `077`, 21:10 UTC, pelo
**botão do GitHub**). De 23/10 a 03/11 entraram as correções do **webhook** (ts em segundos e diagnóstico,
PRs #82 e #83), a **chave do 3DS por ambiente** e o alerta `FoodieWebhookRejected` (PR #84), os ajustes do
roteiro de telas (PR #85), o card da cozinha (PR #86), a **observação por item/pedido** (PR #87), o **tempo
estimado** (PR #88), o **chat do pedido nas três pontas** (PR #89), o Pix sem QR liberando o cartão (PR #90),
a conclusão de retirada/balcão no painel (PR #91), o backfill da assinatura (PR #92), a **P0 da assinatura**
e a fronteira do super-admin (PR #93), a **importação CSV** (PR #95) e o **Origin/CSRF** (PRs #96 e #97).
Desde a PR #49 o **deploy exige a `Verificação` verde**.

**(Histórico) Próximo passo de 16/11, noite: fechar a tarefa 9 do plano da produção e preparar a criação dela.**
O reinício da VPS (tarefa 10) e a árvore da produção (tarefa 11, passo 1) estão feitos (§0.3).
1. Ler a conferência de 24 h do staging (17/11 às 14:00). Como a VPS reiniciou às 19:45 UTC, a janela
   começou aí. Se a API reiniciar por memória, subir `API_MEMORY` do staging para `768m`.
2. Do lado do Werner, os pré-requisitos da produção, que são os 9 campos que o `conferir-env.sh` aponta:
   domínio e DNS (B1), aplicação de produção do Mercado Pago (B3), chave Pix (B4), credenciais da assinatura
   (B5), e-mail real (C1), `WEBPUSH_SUBJECT` e os nomes e preços dos planos. Ele cola os valores direto no
   `.env` da VPS, nunca no chat.
3. Com eles em mãos, as Partes C e D do plano (`docs/superpowers/plans/2026-11-16-ambiente-producao.md`):
   criar a produção, ligar o acesso no Caddy de borda, monitoramento, backup e a primeira transação real
   (F1).

**(Histórico) Próximo passo de 03/11, fechado em 07/11 (§0.1): fechar a P0 da assinatura no staging.** O código já está no ar, mas o
`deploy/.env` está com `SUBSCRIPTIONS_ALLOW_REAL_CHARGES=false` e os tokens vazios. Falta preencher
`SUBSCRIPTIONS_*` (valores com o Werner), reativar as três assinaturas no painel e conferir a geração das
três cobranças Pix. Só depois disso o roteiro funcional da assinatura e as demais homologações de dinheiro
fazem sentido. Em paralelo, a P1.5 operacional (SMTP real, restauração do R2, carga na VPS e rotação de
credenciais) e a P2 (produto) seguem no backlog.

**Cardápio sem login (06/11/2026):** o item 2 da revisão de UX (`docs/REVISAO_UX_CLIENTE.md`) está
implementado na branch `feat/cardapio-sem-login` (spec `docs/superpowers/specs/2026-11-05-cardapio-sem-login-design.md`):
o visitante vê o cardápio, informa o CEP e monta o carrinho, e o login só vem antes do pagamento. Falta PR,
deploy no staging e a conferência no celular, no staging `(a confirmar)`.

**Roteiro do pagamento ainda pendente:** não há registro de que o fechamento do pagamento tenha sido
repetido depois de 15/10 `(a confirmar com o dono do produto)`. Como as PRs #54, #57, #58, #64 e a rodada
de 21/10 mexeram em pagamento, 3DS, login, sessão e acesso, o roteiro deve rodar sobre o `f4dd4c8`.

**Roteiro do 3DS no staging (14/10, cartão `PCLXrYCa`):**
- passaram: `APRO-CHOK` aprovado depois de duas recusas no mesmo pedido (#58); `OTHE-CHNO` recusado com
  `3ds_challenge_failed` e, no mesmo pedido, `APRO-AUTH` aprovado sem verificação (#59); prazo vencido com a
  verificação aberta → pedido cancelado e "Nada foi cobrado" (#60);
- **falhou: desistir → Pix** (#60). O Mercado Pago recusou o cancelamento com **HTTP 422** durante a verificação, e a
  regra 8 da spec de 14/10 respondia 409 — o cliente ficava preso. **Corrigido na PR #40:** sem a confirmação do
  cancelamento, a cobrança vira `cancelled`/`abandoned` e o cliente segue com outro cartão ou Pix; o estorno automático
  de cobrança anterior paga segura o risco. **Falta só a prova no staging.** O cancelamento do prazo vencido também
  leva 422 (a order segue viva no Mercado Pago; um pagamento atrasado é estornado pelo webhook);
- achados: `APRO` puro cai na verificação e é recusado (para "cartão comum" use `APRO-AUTH`); o código do simulador
  vem em cinza e não aceita digitação; o formulário do Mercado Pago deu "Ocorreu um erro" e travou até trocar de aba
  (#59, nenhuma chamada chegou à API) — **corrigido na PR #41**; o Pix criado de forma assíncrona voltou sem QR
  (#61, a API de Orders pode devolver a order sem o QR) e também bloqueava a cobrança no cartão — **corrigido na PR #41**.

**Roteiro de fechamento do pagamento no staging (ainda pendente).** As duas correções (PRs #40 e #41) já estão
mescladas, no ar e com CI verde; falta repetir o caminho real e tirar os prints (cartão `PCLXrYCa`):
`APRO-CHOK` → "Usar outro cartão ou Pix" → Pix (o QR agora é gravado mesmo chegando depois, #61); `APRO-AUTH` aprova
sem verificação; conferir o formulário do cartão destravado depois de "Ocorreu um erro". Depois disso, o pagamento
com a **conta da loja conectada** é o que resta na fila do dinheiro. Em paralelo, a **cobrança real da
assinatura** (servidor) está **no ar desde a PR #46** (§4); o **trial é de 15 dias** e a primeira cobrança sai no fim dele.

**Decisões que nenhum código resolve:**
- **Conta da empresa** que mantém o sistema: em discussão. O estorno e o chargeback são da loja (14/10) —
  cartão `FWyJELEC`; falta o contrato com as lojas.
- As credenciais de teste **não** serão trocadas no staging: serão todas trocadas na ida para produção (14/10).

**Roteiro do pagamento com a conta da loja** (cartão `1nguT9bv`): nova tentativa (#51), Pix (#52), estorno
automático na expiração (#51) e estorno pela loja (#52) passaram em 11/10; os achados viraram as PRs #31 e #33.
Os pedidos de 14/10 (#58 a #60) repetiram cartão e nova tentativa com a conta da loja conectada. Falta conferir de
novo o estorno pela loja com o **diálogo de motivo** e tirar os prints para o cartão `(a confirmar se ainda é
exigido depois do roteiro do 3DS)`.

**Depois da P0:** o **roteiro funcional da assinatura** no staging (servidor no ar desde a PR #46 e telas
desde a PR #69, §4) e a prontidão de produção (SMTP real, revisão
de CSRF/origem, carga na VPS e troca de credenciais).

**Histórico do E48 (encerrado em 01/10):** entregue e publicado (`4760fd3`, schema `054`), com
`admin_audit_log` vazia na VPS e nenhum papel de admin restrito — todos os admins recebem `support.*`.
Teste manual local: busca, ficha, pausa, diálogo de motivo, cardápio, trilha e visão da loja.

**Follow-ups do E48 — resolvidos em 01/10 e no ar desde então** (a numeração de PR abaixo é a do
repositório **antigo**, que foi apagado na migração; os commits identificam):
- **Reload de `/painel/suporte` caía em `/painel`** (PR #1, `6642f0e`). Causa: no StrictMode o
  efeito de montagem do `AppProvider` roda duas vezes; a chamada de `refresh()` descartada liberava
  o `initializing` com `user=null`, o painel mandava para `/entrar` e este devolvia para `/painel`.
  Só afetava o modo dev; não tinha relação com `permissions`.
- **Polimento** (PR #2, `0aed20e`): diálogo de motivo mostra a ação, guarda rascunho, fecha com Esc,
  prende e devolve o foco; exclusões do cardápio em modo suporte sem `confirm` duplo; lista, detalhe
  e ficha com `approval` legível; busca escapa `%`/`_` no `LIKE`.
- ~~Fica de fora: o restante do `CatalogManager` (compartilhado com a loja) segue só em português.~~
  **Sem efeito desde 01/10/2026:** a camada de tradução toda saiu — a plataforma é só em português,
  então não existe mais texto "de fora".

**Ambiente local:** a imagem Docker da API não se atualiza sozinha — depois de cada merge:
`docker compose --profile java up -d --build api-java` no `platform/` do checkout principal, depois de
`git checkout main && git pull` (a `main` local estava em `9acd727` em 11/10).

O admin compartilhava 4 abas operacionais com o restaurante (`pedidos`,
`catalogo`, `horarios`, `operacao`); elas saíram do menu, mas a API ainda
aceita escrita do admin nesses dados. No modelo descentralizado, o admin **não
opera** a loja — ele **observa e apoia**. O modo suporte redesenha essas 4 áreas
como um painel unificado: busca por restaurante, leitura de estado, intervenção
com justificativa e trilha de auditoria.

**Atenção a dois pontos:**

1. **Registrado como `E48` em 01/10/2026** — cartão completo em
   `PLANO_EPICOS.md` (Onda 5 — Governança, P1). Decisões fechadas e
   especificação aprovada em
   `docs/superpowers/specs/2026-10-01-e48-modo-suporte-design.md`; plano em
   `docs/superpowers/plans/2026-10-01-e48-modo-suporte.md`; implementado na branch.
2. **A correção do menu já está no ar** (`bc02740`, publicado em `e226cb2`):
   as 4 abas saíram do perfil admin e as rotas continuam existindo em
   `app/painel/` para o restaurante. O push também já foi feito.

**Na fila de infraestrutura (situação em 30/09):**

1. ~~Publicar o `aafb220`~~ — **feito**: `e226cb2` está no ar, conferido por
   hash de blobs (`RUNBOOK_VPS.md` §0).
2. ~~Push dos commits~~ — **feito**: `origin/main` está em `2e31862`, igual ao local.
3. ~~Higiene de disco~~ — **feito em 30/09** (79% → 43%) e **repetido em 03/10** (83% → 21%): o
   acúmulo é cache de build do Docker, não dado. Números em §5.1.
4. ~~Decidir o scaffold `/opt/production`~~ — **removido** em 30/09, depois de
   comprovado vazio (0 tabelas, 0 chaves). Config preservado em
   `/home/deploy/production-scaffold-20260930.tar.gz` (`RUNBOOK_VPS.md` §8).
5. ~~Copiar os backups de banco para fora da VPS~~ — **feito em 01/10**: os seis
   dumps (27, 28, três de 30/09 e o do deploy do E48) estão no PC com md5
   conferido (`RUNBOOK_VPS.md` §5). Repetir após cada deploy; backup externo de
   verdade (fora do PC) segue na prontidão de publicação.
6. ~~Versionar `/root/bootstrap-production.sh`~~ — **feito em 01/10**: cópia
   idêntica (md5 `4bf5a197…`) em `platform/deploy/vps/`, com README da revisão
   (sem segredos; a última seção recria o scaffold removido — não rodar como está).

A fila de infraestrutura está zerada. No repositório novo da Axyon os **PRs #1 a #80** estão mesclados e
publicados (`cf8493a`, schema `074`, 22/10), e o staging roda o mesmo commit do `origin/main`.

**O que já foi provado no pagamento (com a conta global da plataforma, em 05/10):** Pix (#23) e cartão
(#26) de ponta a ponta com notificação automática, o estorno pelo admin (#26 ficou `refunded` no Foodie e
no Mercado Pago), o estorno automático no cancelamento/recusa/expiração (06/10) e o estorno feito no painel
do Mercado Pago chegando pelo webhook. **O que não foi provado:** a rodada nova com a **conta da loja
conectada** (Pix, cartão e estorno), que é justamente o próximo passo acima — e a nova tentativa de cobrança
depois de recusa (PR #17). As demais decorrências da decisão de 05/10 seguem em §4.

## 5.1 Higiene da VPS — 03/10/2026

O disco estava em **83%** (30 GB de 38 GB) e o motivo era o Docker, não o produto: **19,4 GB de cache
de build** e 80 imagens acumuladas (20 releases × 4 serviços, uma por PR de webhook). Feito:

- removidas **64 tags** `foodie-staging-*:pre-*` antigas (mantidas as do último release);
- `docker image prune -a` (92 MB) e **`docker builder prune` → 18,84 GB**;
- resultado: **83% → 21%** (7,3 GB usados, 29 GB livres), com API, web, Caddy e banco de pé e
  `/ready` e `/health` em 200.

**Efeito colateral tratado:** o `prune -a` levou junto as imagens de rollback `pre-df503c0` e
`pre-d98219d` (o rollback funcional continua sendo o `docker compose up -d --build` sobre o snapshot
em `/home/deploy/releases/<sha>/`), então as imagens em uso foram **re-tagadas** como
`pre-df503c0` — rollback instantâneo para o release atual sem custo de build. Os backups de banco
seguem em `deploy/backups/` (quatro dumps de 02/10). Repetir a limpeza ao passar de ~70%.

## 6. Estado da árvore de trabalho (22/10)

`origin/main` = **`cf8493a`** (PR #78). O checkout está na branch `docs/estado-atual-2026-10-22` (este documento é
editado aqui; o `.claude/` e os dois `docs/PLANO_APPS_MOBILE_*.md` não são versionados). A `main` local está em
`adb9da2` (PR #36), atrás do `origin/main`. Desde 01/10 as mudanças entram por PR, e desde **07/10 a `main` exige
verificação verde e 1 aprovação**: o PR #12 entrou com o CI vermelho e quebrou o build (cartão `iqIWxDlQ`,
conserto no PR #13).

Os **PRs #1 a #80** do repositório novo (a numeração reiniciou na migração de 06/10) — todos mesclados, e
os últimos publicados **pelo botão do GitHub**:

| Commit | PR | O que é |
| --- | --- | --- |
| `c372a28` | #1 | `docs`: README sem o nome do pacote legado |
| `c31d8eb` | #2 | `docs`: sem nomes comerciais do pacote legado |
| `e73f04e` | #3 | `feat(web)`: novo visual do login e do funil de compra da loja |
| `e6e77ff` | #4 | `fix(api)`: login social e OTP só para clientes; arquivos privados por padrão |
| `aeb7cc1` | #5 | `fix(api)`: PDV, fuso horário, cupons e permissões de admin restrito |
| `10c45c6` | #6 | `fix(api)`: push, rastreio, chat, tipo de pedido, estoque, estorno e vinculação do Mercado Pago |
| `3f49fb4` | #7 | `chore(ci)`: verificação automática no PR e na `main` |
| `91c12cc` | #8 | `chore(deploy)`: trava de espaço em disco e limpeza de tags antigas |
| `077baee` | #9 | `docs(mobile)`: cozinha e entregador como PWA — o Firebase sai do projeto |
| `47cf268` | #10 | `feat(cozinha)`: quadro da cozinha (KDS) no site |
| `99e8c69` | #11 | `ci(deploy)`: botão de publicar no staging pelo GitHub |
| `ba0c1a1` | #12 | `feat(web)`: redesign completo com movimento, telas enxutas e nova cor da marca |
| `19e9986` | #13 | `fix(web)`: destravar a `main` — conflito mal resolvido em `painel/layout.tsx` |
| `60b715b` | #14 | `feat(painel)`: Configurações em seções, gate de CI e avaliação de QA |
| `6a81d74` | #15 | `fix(api,web)`: entrega/gorjeta e cashback passam a ser da loja (`V060`) |
| `57edf31` | #16 | `feat`: entregador exclusivo da loja e despacho pela loja (`V061`) |
| `823bbe7` | #17 | `fix`: pagamento online consistente e recebimento pela loja |
| `58105f7` | #18 | `fix`: expiração de pedidos por tarefa agendada |
| `fe49bf9` | #19 | `fix`: cashback sobre subtotal, pontos no estorno e cupom de pedido morto (`V062`) |
| `5614257` | #20 | `feat`: indicação como cupom da loja (`V063`) |
| `a2ce5a9` | #21 | `feat`: área do entregador — dia a dia na rua, parte A (`V064`) |
| `e416ac9` | #22 | `feat`: área do entregador — confiança na entrega, parte B (`V065`) |
| `a3cf53f` | #23 | `feat`: área do entregador — motivação, parte C (`V066`) |
| `3f7f4ba` | #24 | `fix`: ajustes do roteiro de telas da parte C |
| `91e7887` | #25 | `feat`: área do entregador — gestão pela loja, parte D (`V067`) |
| `6d81dc8` | #26 | `fix`: ajustes do roteiro de telas da parte D |
| `5bdc128` | #27 | `fix`: campo do valor em dinheiro vazio, com atalhos |
| `35afad4` | #28 | `fix`: banco local volta junto com a API (compose local) |
| `9acd727` | #29 | `fix`: aviso "Carregando entregadores…" no despacho da loja |
| `6f5f456` | #30 | `docs`: ESTADO_ATUAL com a PR #29 publicada |
| `59d0fc6` | #31 | `feat(api)`: pagamento online claro e seguro — PR 1 (servidor) |
| `ab595b1` | #32 | `fix(verify)`: checagem de tipos do site sem cache incremental |
| `e5075ee` | #33 | `feat(web)`: pagamento online claro — PR 2 (telas) |
| `5df8bc0` | #34 | `fix(web)`: valor recebido em dinheiro em diálogo do app |
| `648a457` | #35 | `fix(web)`: sem janela nativa no site (mesclada na branch da #33; chegou à `main` pela #37) |
| `adb9da2` | #36 | `fix(web)`: ajustes visuais do cabeçalho, notificações, cardápio e Pix |
| `339190b` | #37 | `fix(web)`: sem janela nativa no site — renomear, estoque, confirmações e avisos |
| `a65f497` | #38 | `fix(web)`: foco do painel de notificações entra ao abrir e volta ao sino |
| `8eb3206` | #39 | `feat(api,web)`: verificação do banco (3DS) na página de pagamento do cartão |
| `3a5bc14` | #40 | `fix(api)`: desistir do 3DS libera nova cobrança sem o cancelamento do Mercado Pago |
| `41a29d9` | #41 | `fix`: Pix sem QR e formulário do cartão travado na página de pagamento |
| `72497ee` | #42 | `feat(web)`: loja do cliente com visual limpo, foto das lojas e pagamento em lista única |
| `5e6c647` | #43 | `fix(web)`: endereço do topo em lista própria e pedidos mais legíveis |
| `a452e3f` | #44 | `fix(web)`: cardápio para de piscar a cada 8 s no poll do catálogo |
| `fd8eb76` | #45 | `feat(web)`: loja do cliente com movimento nas ações |
| `648df32` | #46 | `feat(api)`: cobrança real da assinatura da loja — Pix por ciclo (`V069`) |
| `71e848c` | #48 | `feat(web)`: subir imagem na capa da loja e no banner |
| `f1d3043` | #47 | `feat(api,web)`: trial de 15 dias na assinatura da loja |
| `2b6a67c` | #49 | `ci`: deploy exige `Verificação` verde e o CI do `main` não cancela mais |
| `3212ba7` | #51 | `docs`: plano de testes de contrato e ida-e-volta |
| `f4b76a3` | #52 | `feat(web)`: painel do restaurante redesenhado e animações internas do cliente |
| `71d50ee` | #53 | `fix`: ajustes do painel e banners do cliente |
| `31b1457` | #50 | `fix(painel)`: lista de produtos devolve estoque, combo e janela de horário |
| `5f5959e` | #61 | `fix(web)`: status do pedido em português e cores da marca nas ações do cliente |
| `4b51bcc` | #60 | `fix(carrinho)`: leitura não apaga itens e marca indisponíveis |
| `ffa152a` | #59 | `fix(http)`: limita conexão e leitura dos clientes externos |
| `2805ad7` | #58 | `fix(pagamentos)`: estorna cobrança online com valor divergente |
| `a25fb7e` | #56 | `docs`: análise de causa raiz dos modelos de segurança e pagamento |
| `8722568` | #54 | `fix(api,web)`: segurança e concorrência da revisão de 16/10 (`V070`) |
| `b9c701e` | #57 | `fix(api,web)`: acesso administrativo fail-closed com papel explícito (`V071`) |
| `053ba60` | #55 | `feat(carrinho,painel)`: remover item com um clique e enviar imagem no anúncio |
| `297ec38` | #62 | `feat`: fotos dos pratos no catálogo e visual do admin, entregador e cliente |
| `7e63772` | #63 | `docs`: ESTADO_ATUAL com as PRs #42 a #62 publicadas (19/10) |
| `f71e95a` | #64 | `fix(api)`: melhorias pós-#40 — motivo do provedor, nota interna fora da visão do cliente e 409 sem convite a repetir |
| `372e2d2` | #65 | `feat(observabilidade)`: Sentry na API e no site, sem dados pessoais nos eventos |
| `a012283` | #66 | `feat(backup)`: backup externo diário e cifrado no Cloudflare R2 |
| `0a8e75d` | #67 | `feat(admin)`: painel de observabilidade do Sentry |
| `04ef706` | #68 | `chore(deploy)`: limpeza de disco automática a cada 2 dias |
| `2a50294` | #69 | `feat(assinatura)`: tela da loja e pagamento da assinatura no cartão com 3DS (`V072`); trouxe junto a #70 |
| — | #70 | `fix(seguranca)`: cadastro sem sessão, vínculo do login social e logs (`V073`; mesclada na branch da #69) |
| — | #71 | `fix(seguranca)`: janela de tempo e ids assinados no webhook (mesclada na branch da #69; chegou à `main` pela #77) |
| — | #72 | `fix(seguranca)`: IDOR, XSS, cabeçalhos e dependências (mesclada na branch da #70; chegou à `main` pela #80) |
| — | #73 | `fix(seguranca)`: senha definida só depois de verificar o e-mail (idem, pela #80) |
| — | #74 | `fix(seguranca)`: OAuth sem token na URL, backups, Sentry e SCrypt (empilhada; chegou à `main` pela #79) |
| — | #75 | `fix(seguranca)`: OTP canônico, bloqueio por origem e sessão ociosa (`V074`; empilhada, pela #79) |
| — | #76 | `fix(seguranca)`: métodos offline filtrados pela loja (empilhada, pela #79) |
| `aa5915b` | #77 | `feat(assinatura)`: leva à `main` o restante da branch das telas (a #71) |
| `6160b40` | #80 | `fix(seguranca)`: leva à `main` a #72, a #73, o smoke do cadastro e a auditoria de dependências críticas no CI |
| `9cfa319` | #79 | `fix(seguranca)`: leva à `main` a cadeia empilhada #74 a #76 |
| `cf8493a` | #78 | `fix(seguranca)`: controle de acesso, XSS, cabeçalhos e dependências (sem commits novos: o conteúdo já tinha entrado pela #80) |
| `ef8b2a8` | #81 | `docs`: ESTADO_ATUAL com as PRs #63 a #80 publicadas (22/10) |
| `6681847` | #82 | `fix(pagamentos)`: loga o `ts` recebido quando a janela do webhook recusa |
| `04092ce` | #83 | `fix(pagamentos)`: janela do webhook aceita `ts` em segundos |
| `8e44951` | #84 | `feat(pagamentos)`: chave do 3DS por ambiente e alerta de webhook recusado |
| `57b6469` | #85 | `fix(ux)`: ajustes rápidos do roteiro de telas no staging |
| `a5d4d7e` | #86 | `fix(cozinha)`: itens e nome do cliente no card do quadro |
| `ce25ed5` | #87 | `feat(pedidos)`: observação por item e no pedido (`V075`) |
| `8bf6474` | #88 | `feat(pedidos)`: tempo estimado de preparo e entrega (`V076`) |
| `a6b54f7` | #89 | `feat(chat)`: conversa do pedido entre cliente, loja e entregador |
| `a5aed18` | #90 | `fix(pagamentos)`: Pix sem QR não trava a troca para cartão |
| `1644fa5` | #91 | `fix(painel)`: concluir retirada, balcão e consumo no local pelos Pedidos |
| `a5e3885` | #92 | `fix(assinatura)`: cobrar assinatura sem `next_charge_at` (`V077`) |
| `00f035f` | #93 | `fix(assinatura,admin)`: P0 da assinatura, escritas operacionais do admin e extrato individual; docs do retrato de 03/11 |
| `49864ea` | #95 | `feat(catalogo)`: importação de categorias e produtos por CSV, com dry-run, smoke e contrato |
| `2bc770d` | #96 | `fix(seguranca)`: `OriginCheckFilter` nas escritas com cookie |
| `f4dd4c8` | #97 | `fix(seguranca)`: domínio base em `APP_ALLOWED_ORIGINS` — **é o que está na VPS** (pelo botão do GitHub, 03/11 21:10 UTC) |

**Histórico — repositório antigo, apagado na migração de 06/10** (aqueles PRs não existem mais como PR; os
commits identificam): os de 02/10 a 05/10 foram o **checkout transparente, o Pix com QR, o cartão pelo Brick,
o webhook e o endurecimento dele** (PRs #24 a #35), a **remoção da configuração morta de pagamento** (#36), a
**assinatura do webhook na caixa original** (#37), o `PUBLIC_BASE_URL` no staging (#38), **"descontos são da
loja"** (`V056`, #39), o webhook **falhando fechado** (#40), a **fatura em PDF** (#41) e os **vários segredos
de webhook** (#42, `38d5492` — o último release pelo `release.ps1`, em 05/10).

Os commits de 01/10 a 06/10 (numeração de PR do **repositório antigo**, apagada na migração) estão
registrados nas entradas do diário e nas tabelas das versões anteriores deste documento.

Commits de 30/09:

| Commit | O que é |
| --- | --- |
| `bc02740` | `fix(web)`: remoção das 4 abas operacionais do menu do admin |
| `1219758` | `feat(deploy)`: `release.ps1` + `deploy.sh` com backup, verificação e rollback |
| `67d9ef2` | `docs`: runbook da VPS, estado atual e ideias futuras |
| `e226cb2` | `fix(deploy)`: forçar LF no pacote, recusar CRLF e identificar o scaffold — **no ar** |
| `669f875`, `12bce72`, `2e31862` | `docs`: deploy do `e226cb2`, limpeza de disco, scaffold removido |

Não versionado: nada. O resíduo `docs/Novo(a) Documento de Texto.txt` foi apagado em 01/10.

Ignorados pelo `.gitignore`: `backups/`, `platform/deploy/backups/`, `.env.bak*` e os
**16 pacotes `platform-release-*.tar` da raiz** (~85 MB, um por deploy desde 30/09, podem ser
apagados) e os três da §6 antiga.

Lembrete do `.hermes.md`: **nunca commitar nem dar push sem pedido explícito do
Werner.**

## 7. Como subir o ambiente

### Local (resumo verificado)

1. **Iniciar o Docker Desktop** ← erro comum se esquecer
2. `cd platform`
3. `cp .env.example .env` e preencher `DB_PASSWORD` e `DB_ROOT_PASSWORD`
   (o compose falha rápido sem eles)
4. `docker compose up -d db` — MariaDB local em `127.0.0.1:3307`
5. `docker compose --profile java up -d --build` — API Java em
   `127.0.0.1:4001`; **o Flyway migra na subida**, não há passo separado
6. `pnpm install`
7. `pnpm --filter @foodie/api seed` — exige `DEMO_PASSWORD` no ambiente
8. `pnpm dev` — site Next em `http://127.0.0.1:3001`

### Armadilhas conhecidas (verificadas)

- **Java do PATH é 8** — confirmado: `java -version` → `1.8.0_503`. Os testes
  exigem `JAVA_HOME` apontando para o jdk-21, que existe em
  `C:\Users\werne\tools\jdk-21`.
- **Docker Desktop precisa estar rodando** antes de subir o banco.
- **`platform/.env` é obrigatório** — sem `DB_PASSWORD`/`DB_ROOT_PASSWORD` o
  compose nem sobe.
- **Não existe script `migrate` nem `seed` no `package.json` da raiz.** O seed
  é `pnpm --filter @foodie/api seed`; migration é o Flyway na subida da API.
- **Os `.sh` do repositório estão em modo 644** (sem bit de execução): na VPS,
  `./backup.sh` falha com `Permission denied`. Use `bash backup.sh`. O
  `deploy.sh` aplica `chmod +x` depois de cada release.
- **`core.autocrlf=true`** nesta máquina: o `git archive` grava CRLF no pacote,
  e em Linux os `.sh` morrem (`invalid option name`). Gere pacotes com
  `git -c core.autocrlf=false -c core.eol=lf archive ...` — o `release.ps1` já
  faz isso, e o `deploy.sh` recusa pacotes com CRLF.

### Contas de demonstração

Todas em `@demo.local`, senha definida em `DEMO_PASSWORD`:
`admin@`, `restaurante@`, `restaurante2@`, `doceria@`, `entregador@`,
`cliente@`, `cliente2@`. O seed **não redefine senha** de usuário já existente
(`platform/README.md`).

### VPS

Ver `docs/RUNBOOK_VPS.md`. Dois pontos que já custaram tempo:

- O código implantado é o **conteúdo de `platform/`**, então o deploy fica em
  `/home/deploy/foodie-platform/deploy` — **não** em `.../platform/deploy`.
- A VPS **não é um clone** (sem `.git`): não há `git rev-parse` para descobrir
  o commit no ar. Consulte `/home/deploy/foodie-platform/.deployed` (em 11/10:
  `9acd727`, schema `067`) ou compare hashes de blob (`RUNBOOK_VPS.md` §0).

## 8. Referências

- **O que falta para lançar:** `docs/CHECKLIST_LANCAMENTO.md`
- **Decisão grande:** `docs/PLANO_RECONSTRUCAO_PROPRIA.md`
- **Mapa de épicos:** `docs/PLANO_EPICOS.md`
- **Pendências atuais:** `docs/PENDENCIAS_IMPLEMENTACAO_2026-09-28.md`
- **Avaliação técnica:** `docs/AVALIACAO_E_PLANO_DE_EVOLUCAO.md`
- **Referência funcional:** `docs/REFERENCIA_FUNCIONAL.md`
- **Modelo de negócio:** `docs/PLANO_MODELO_NEGOCIO.md`
- **Operação da VPS:** `docs/RUNBOOK_VPS.md`
- **Ideias futuras:** `docs/IDEIAS_FUTURAS.md`
- **Contexto e regras do projeto:** `.hermes.md`
- **Legado:** removido do repositório, da VPS e do remoto (ver §1 e
  `docs/AUDITORIA_LEGADO_2026-10-01.md`). Não há material de consulta do pacote
  comercial; ele existe apenas no histórico do Git.

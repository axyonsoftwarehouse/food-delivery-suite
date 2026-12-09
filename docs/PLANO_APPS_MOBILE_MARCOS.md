# Foodie — marcos dos apps móveis (acompanhamento no Trello)

> **Nota de 09/12/2026:** este plano entrou no repositório no passo 0.3 do plano de ataque
> (`docs/CHECKLIST_LANCAMENTO.md`). Os apps móveis ficam para depois do piloto. Este texto é
> de 15/10, depois da decisão de 07/10 que levou os apps operacionais para PWA
> (`docs/PLANO_APPS_MOBILE.md`); se o app nativo do entregador continua valendo é **`(a confirmar)`**.

Data: 15/10/2026. Público-alvo: equipe de desenvolvimento que já conhece web/backend, mas está começando em mobile.
Leitura de apoio: `docs/PLANO_APPS_MOBILE_NEGOCIO.md` (o plano geral), `docs/ESTADO_ATUAL.md`.
Convenção: o que não estiver confirmado fica marcado como **`(a confirmar)`** — não se preenche lacuna por dedução.

> Este documento é o **plano do plano**: pega os marcos do `PLANO_APPS_MOBILE_NEGOCIO.md` §8 e transforma cada
> entregável num **card de Trello**. Serve para acompanhar o andamento, não para substituir o plano.

---

## 1. Como usar no Trello

**Board:** `Foodie — Apps móveis`

**Listas (colunas)** — uma por marco:

1. `Marco 0 — Preparação`
2. `Marco 1 — Cliente (Android)`
3. `Marco 2 — Cliente (iOS)`
4. `Marco 3 — Entregador`
5. `Marco 4 — Restaurante/cozinha (condicional)`
6. `Transversal` (qualidade, observabilidade, acessibilidade)
7. `Decisões e bloqueios` (o que depende do dono do produto ou de terceiros)
8. `Concluído`

**Cada card** = um entregável. Sugestão de formato do título: `[M1-03] Tela de carrinho`.
Dentro do card, use a **descrição** (objetivo/aceite) e o **checklist** (passos).

**Etiquetas (labels) sugeridas:**

| Label | Uso |
| --- | --- |
| `marco-0` … `marco-4` | a que marco pertence |
| `android` / `ios` | plataforma |
| `app` / `api` / `infra` / `docs` / `design` | disciplina |
| `decisao` | precisa de decisão do dono do produto |
| `bloqueio` | impede outro card de andar |
| `a-confirmar` | fato ainda não confirmado |
| `push` / `pagamento` / `deep-link` | assunto sensível |

**Definition of Done (vale para todo card "de código"):**

- [ ] Mudança entrou por **PR** na `main` (protegida), com **CI `Verificação` verde** e **1 aprovação**.
- [ ] Sem `any`; `tsc` passando no CI.
- [ ] Tela/fluxo com estados **carregando / vazio / erro / offline** e botão de recarregar.
- [ ] Teste cobrindo o caminho (Jest + RNTL; E2E Maestro quando for fluxo de ponta a ponta).
- [ ] Nada de segredo no diff (o repositório é público).
- [ ] Documentação/runbook atualizados quando mudar a operação.

**Regra de fluxo:** um card só vai para `Concluído` quando o PR estiver mesclado e publicado conforme o marco.
Nunca commitar nem dar push sem pedido explícito (regra do projeto).

---

## 2. Marco 0 — Preparação

Objetivo do marco: **destravar** tudo — contas, projeto, esteira de build e decisões pendentes. Nada é publicado ao público aqui.

### [M0-01] Criar/organizar as contas de loja (Play Console e Apple Developer)
- **Objetivo:** garantir as contas em nome da **Foodie** (titularidade).
- **Checklist:**
  - [ ] Verificar se as contas já existem `(a confirmar se já existem)`.
  - [ ] Play Console (Google) — taxa única `(a confirmar valor)`.
  - [ ] Apple Developer (Apple) — taxa anual `(a confirmar valor)`.
  - [ ] Definir quem fica como titular e quem tem acesso.
- **Aceite:** consigo entrar nas duas contas e ver o perfil da Foodie.
- **Labels:** `marco-0`, `decisao`, `a-confirmar`
- **Estimativa:** P

### [M0-02] Política de privacidade e materiais de loja
- **Objetivo:** ter o que as lojas exigem na revisão.
- **Checklist:**
  - [ ] Política de privacidade (obrigatória, iOS especialmente rígido).
  - [ ] Ícone, nome do app e capturas de tela.
  - [ ] Texto de descrição da loja.
- **Aceite:** pacote de materiais pronto para colar no Play Console / App Store Connect.
- **Labels:** `marco-0`, `docs`, `design`
- **Estimativa:** M

### [M0-03] Projeto Expo novo no monorepo
- **Objetivo:** criar o app do cliente consumindo o cliente de API que já existe.
- **Checklist:**
  - [ ] Criar `platform/apps/mobile-client` (modelo: `platform/apps/kitchen`, que já é Expo + TS).
  - [ ] Consumir `packages/api-client` (gerado do OpenAPI) — sem tipos escritos à mão.
  - [ ] Configurar TypeScript e o script de `tsc` no CI.
- **Aceite:** app sobe em modo dev e faz uma chamada autenticada de teste à API.
- **Depende de:** [M0-06]
- **Labels:** `marco-0`, `app`
- **Estimativa:** M

### [M0-04] Configurar o EAS Build
- **Objetivo:** construir AAB/IPA na nuvem, fora da VPS.
- **Checklist:**
  - [ ] `eas.json` com perfis (`development`, `preview`, `production`).
  - [ ] Chave de assinatura Android (**keystore**) no EAS.
  - [ ] Credenciais Apple (só no Marco 2).
- **Aceite:** `eas build` gera um APK de teste instalável.
- **Labels:** `marco-0`, `infra`
- **Estimativa:** M

### [M0-05] Assistente de build na CI (GitHub Actions)
- **Objetivo:** build reproduzível — lint + `tsc` + testes + EAS.
- **Checklist:**
  - [ ] Job de verificação (lint, `tsc`, testes) rodando no PR.
  - [ ] Job manual de build EAS (botão, como o deploy do Foodie).
- **Aceite:** PR fica vermelho quando a verificação falha; build roda sob demanda.
- **Labels:** `marco-0`, `infra`
- **Estimativa:** M

### [M0-06] Confirmar contrato OpenAPI e auth Bearer
- **Objetivo:** validar que a base de API para mobile está de fato pronta (ela já existe desde 25/09).
- **Checklist:**
  - [ ] `GET /v3/api-docs` (springdoc) respondendo.
  - [ ] Login devolvendo o token no header `X-Foodie-Token`.
  - [ ] `Authorization: Bearer <token>` aceito pelo `MobileSessionFilter`.
- **Aceite:** chamar `/me` com Bearer funciona a partir do app.
- **Labels:** `marco-0`, `api`
- **Estimativa:** P

### [M0-07] Decidir o caminho de push
- **Objetivo:** fechar a decisão em aberto (§5.4 do plano) **antes** do Marco 1.
- **Checklist:**
  - [ ] Comparar **Expo Push** (APNs/FCM) x **Web Push no WebView**.
  - [ ] Considerar o custo de **reintroduzir o Firebase** (removido em 07/10).
  - [ ] Registrar a decisão.
- **Aceite:** decisão escrita; impacto (Firebase sim/não) assumido.
- **Labels:** `marco-0`, `decisao`, `push`, `a-confirmar`
- **Estimativa:** P

### [M0-08] Decidir deep links / universal links
- **Objetivo:** definir se abre pedido/pagamento direto no app.
- **Checklist:**
  - [ ] Android App Links e iOS Universal Links `(a confirmar se é requisito)`.
- **Aceite:** decisão escrita (entra ou não no Marco 1).
- **Labels:** `marco-0`, `decisao`, `deep-link`, `a-confirmar`
- **Estimativa:** P

---

## 3. Marco 1 — App do cliente (Android)

Objetivo do marco: um cliente Android capaz de **pedido completo (criado → pago → acompanhado)**, com notificação,
publicado em **faixa de teste interno** antes da produção.

### [M1-01] Esqueleto de navegação
- **Objetivo:** estrutura de telas por papel.
- **Checklist:**
  - [ ] React Navigation: `native-stack` + `bottom tabs`.
  - [ ] Tema e textos (i18next pt-BR).
- **Aceite:** navego entre as abas vazias sem erro.
- **Labels:** `marco-1`, `app`, `android`
- **Estimativa:** M

### [M1-02] Sessão Bearer (login/logout)
- **Objetivo:** autenticar pelo mesmo backend do site.
- **Checklist:**
  - [ ] Login enviando credenciais e guardando o token em **`expo-secure-store`**.
  - [ ] Renovação/expiração e logout.
  - [ ] Nenhum segredo no bundle.
- **Aceite:** fecho e reabro o app e continuo logado; logout limpa a sessão.
- **Depende de:** [M0-06]
- **Labels:** `marco-1`, `app`, `android`
- **Estimativa:** M

### [M1-03] Camada única de erro por status
- **Objetivo:** nenhuma tela assume caminho feliz.
- **Checklist:**
  - [ ] Traduzir **400/401/403/404/409/503** em mensagens consistentes (mesmo envelope da API).
  - [ ] `timeout` e `retry` controlado (TanStack Query).
- **Aceite:** erro de rede e erro de regra mostram mensagem clara e botão de recarregar.
- **Labels:** `marco-1`, `app`, `android`
- **Estimativa:** M

### [M1-04] Catálogo
- **Objetivo:** navegar restaurantes/categorias/produtos.
- **Checklist:**
  - [ ] Listagem com `FlatList` virtualizada e `expo-image`.
  - [ ] Busca e detalhe do produto.
- **Aceite:** abro um restaurante da minha região e vejo o cardápio.
- **Labels:** `marco-1`, `app`, `android`
- **Estimativa:** G

### [M1-05] Carrinho
- **Objetivo:** montar o carrinho local e cotar o total.
- **Checklist:**
  - [ ] Adicionar/remover itens, complementos, quantidade.
  - [ ] Coerência com a cotação do backend.
- **Aceite:** carrinho reflete o que o site mostraria.
- **Labels:** `marco-1`, `app`, `android`
- **Estimativa:** G

### [M1-06] Checkout
- **Objetivo:** fechar o pedido como no site.
- **Checklist:**
  - [ ] Endereço (zona por CEP), modalidade (entrega/retirada/local), telefone de contato.
  - [ ] Idempotência do checkout (não duplicar pedido em toque repetido).
- **Aceite:** pedido criado sem duplicidade.
- **Labels:** `marco-1`, `app`, `android`
- **Estimativa:** G

### [M1-07] Pagamento (Pix e cartão)
- **Objetivo:** pagar pelo app.
- **Checklist:**
  - [ ] **Pix** por QR (imagem/base64).
  - [ ] **Cartão** tokenizado no cliente.
  - [ ] Tratar recusa e desistência (mesmas regras do site).
- **Aceite:** pedido passa a `paid` pelo app, com webhook refletindo.
- **Depende de:** [M1-06]
- **Labels:** `marco-1`, `app`, `android`, `pagamento`
- **Estimativa:** G

### [M1-08] Pedidos e acompanhamento
- **Objetivo:** ver histórico e estado do pedido.
- **Checklist:**
  - [ ] Lista de pedidos e detalhe.
  - [ ] Acompanhamento por **estado** (o cliente vê o estado, não o entregador no mapa).
- **Aceite:** o estado muda conforme o pedido avança.
- **Labels:** `marco-1`, `app`, `android`
- **Estimativa:** G

### [M1-09] Push (caminho decidido no M0)
- **Objetivo:** notificação confiável além da do navegador.
- **Checklist:**
  - [ ] Implementar o caminho escolhido em [M0-07].
  - [ ] Permissão de notificação e teste de recebimento.
- **Aceite:** recebo notificação de mudança de pedido com o app fechado.
- **Depende de:** [M0-07]
- **Labels:** `marco-1`, `app`, `android`, `push`
- **Estimativa:** G

### [M1-10] Deep links de pedido
- **Objetivo:** abrir pedido/pagamento direto no app (se decidido em [M0-08]).
- **Checklist:**
  - [ ] Android App Links configurados.
- **Aceite:** um link abre a tela certa do app.
- **Depende de:** [M0-08]
- **Labels:** `marco-1`, `app`, `android`, `deep-link`
- **Estimativa:** M

### [M1-11] Publicar em faixa de teste interno
- **Objetivo:** validar antes do público.
- **Checklist:**
  - [ ] Gerar AAB e subir na **faixa de teste interno** do Play Console.
  - [ ] Convidar testadores.
- **Aceite:** um testador instala pelo link e usa o app.
- **Labels:** `marco-1`, `infra`
- **Estimativa:** M

### [M1-12] Aceite do Marco 1
- **Objetivo:** fechar o marco com prova de ponta a ponta.
- **Checklist:**
  - [ ] Pedido **criado → pago → acompanhado** pelo app.
  - [ ] Notificação recebida.
  - [ ] Evidências (prints/registro) anexadas ao card.
- **Aceite:** roteiro completo reproduzido por outra pessoa da equipe.
- **Labels:** `marco-1`, `decisao`
- **Estimativa:** P

---

## 4. Marco 2 — App do cliente (iOS)

Objetivo do marco: **mesmo fluxo do Marco 1 no iPhone**. iOS tende a custar mais (conta, revisão, push).

### [M2-01] Conta Apple e provisioning
- **Objetivo:** credenciais da Apple no EAS.
- **Checklist:**
  - [ ] Certificados e **provisioning profile** no EAS.
- **Aceite:** build IPA gerado.
- **Depende de:** [M0-01], [M0-04]
- **Labels:** `marco-2`, `ios`, `infra`
- **Estimativa:** M

### [M2-02] Ajustes de push (APNs)
- **Objetivo:** push funcionando no iOS.
- **Checklist:**
  - [ ] Configurar **APNs** (ou Expo Push) conforme [M0-07].
- **Aceite:** notificação chega no iPhone com o app fechado.
- **Depende de:** [M1-09]
- **Labels:** `marco-2`, `ios`, `push`
- **Estimativa:** M

### [M2-03] TestFlight
- **Objetivo:** distribuir para teste.
- **Checklist:**
  - [ ] Subir build no **TestFlight** e convidar testadores.
- **Aceite:** testador instala pelo TestFlight.
- **Labels:** `marco-2`, `ios`, `infra`
- **Estimativa:** M

### [M2-04] Aceite do Marco 2
- **Checklist:**
  - [ ] Mesmo roteiro do [M1-12] no iPhone, com prints.
- **Labels:** `marco-2`, `ios`, `decisao`
- **Estimativa:** P

---

## 5. Marco 3 — App do entregador

Objetivo do marco: entregador **aceita, retira e conclui** pelo app, com o estado refletido no painel. Reaproveita as regras de `/entregas`.

### [M3-01] Telas do entregador
- **Objetivo:** trazer `/entregas` para o app.
- **Checklist:**
  - [ ] Entregas do dia, turno, histórico, ganhos (extrato informativo).
  - [ ] Reaproveitar regras do PWA `/entregas`.
- **Aceite:** entregador vê a lista e o detalhe do dia.
- **Labels:** `marco-3`, `app`
- **Estimativa:** G

### [M3-02] Notificação de novo pedido
- **Objetivo:** o entregador é avisado de pedido atribuído.
- **Checklist:**
  - [ ] Push de novo pedido (mesmo caminho de push do cliente).
- **Aceite:** notificação recebida com o app fechado.
- **Labels:** `marco-3`, `app`, `push`
- **Estimativa:** M

### [M3-03] Eventos `picked_up` / `delivered`
- **Objetivo:** registrar retirada e entrega.
- **Checklist:**
  - [ ] Botões "Retirei" e "Entreguei" com as regras atuais (inclui confirmação/código quando houver).
  - [ ] Localização só durante a entrega/turno (a API responde **409** fora disso).
- **Aceite:** o estado do pedido muda no painel.
- **Labels:** `marco-3`, `app`
- **Estimativa:** G

### [M3-04] Aceite do Marco 3
- **Checklist:**
  - [ ] Entregador aceita, retira e conclui pelo app; painel reflete.
  - [ ] Evidências anexadas.
- **Labels:** `marco-3`, `decisao`
- **Estimativa:** P

---

## 6. Marco 4 — Restaurante/cozinha (condicional)

> Só entra **se surgir exigência real** (ex.: impressão ESC/POS ou presença de loja por papel). Não é objetivo hoje — o PWA cobre.

### [M4-01] Avaliar a exigência
- **Objetivo:** decidir se o marco sai do papel.
- **Checklist:**
  - [ ] Confirmar o requisito (ex.: **ESC/POS**).
  - [ ] Avaliar custo de migrar para **Expo bare + módulo nativo**.
- **Aceite:** decisão escrita (entra ou não).
- **Labels:** `marco-4`, `decisao`, `a-confirmar`
- **Estimativa:** P

---

## 7. Transversal (qualidade, observabilidade, acessibilidade)

Cards que atravessam todos os marcos:

### [T-01] Observabilidade com Sentry
- **Objetivo:** correlacionar erro do app com o `X-Request-Id` da API.
- **Checklist:**
  - [ ] Adicionar Sentry ao app (hoje **não há Sentry** em lugar nenhum; seria do zero).
  - [ ] Propagar o `X-Request-Id` da API para os eventos.
- **Aceite:** um erro no app aparece no Sentry com o id da requisição.
- **Labels:** `app`, `infra`
- **Estimativa:** M

### [T-02] Acessibilidade
- **Checklist:**
  - [ ] Rótulos, contraste, foco e leitor de tela em cada tela.
- **Labels:** `app`, `design`
- **Estimativa:** Contínuo

### [T-03] Performance
- **Checklist:**
  - [ ] Listas virtualizadas, `expo-image`, Hermes.
- **Labels:** `app`
- **Estimativa:** Contínuo

### [T-04] Testes e contrato
- **Checklist:**
  - [ ] Jest + RNTL (hooks/componentes), MSW (API mockada), contrato.
  - [ ] E2E Maestro no fluxo de pedido.
- **Labels:** `app`
- **Estimativa:** Contínuo

---

## 8. Decisões e bloqueios (para a lista `Decisões e bloqueios`)

Cards que **travam** outros ou dependem de terceiros/decisão:

- **[B-01]** Contas de loja em nome da Foodie `(a confirmar se já existem)` — bloqueia [M0-04], [M1-11], [M2-01].
- **[B-02]** Caminho de push (Expo/Firebase x Web Push) — bloqueia [M1-09], [M2-02].
- **[B-03]** Push **reintroduz o Firebase** (removido em 07/10) — decisão de custo/arquitetura.
- **[B-04]** Deep links de pagamento — não é requisito hoje (Checkout Transparente); reavaliar se mudar.
- **[B-05]** Política de privacidade — obrigatória para publicar (iOS rígido) `(a confirmar)`.
- **[B-06]** Publicação depende de **revisão humana** das lojas (pode reprovar) — não é deploy imediato como o web.

---

## 9. Riscos (visão rápida, para etiquetar cards)

| Risco | Mitigação | Cards afetados |
| --- | --- | --- |
| Duas bases (site + app) | Começar só por cliente e entregador; PWA cobre a operação | Todos |
| Reprovação na revisão da loja | Política pronta; submeter em faixa de teste antes | [M1-11], [M2-03] |
| Push reaproximar o Firebase | Decidir antes do Marco 1 | [M0-07], [M1-09] |
| iOS mais caro/rigoroso | Android primeiro; iOS como marco próprio | Marco 2 |
| Build competir com o Foodie na VPS | Build na nuvem (EAS); a VPS só serve API | [M0-04], [M0-05] |
| Divergência de canais (site x app) | Um backend e um login; o app é entrada adicional | Todos |

---

## 10. Ordem de execução (resumo)

```
Marco 0 (preparação + decisões)
        │
        ▼
Marco 1 (cliente Android) ──► Marco 2 (cliente iOS)
        │
        ▼
Marco 3 (entregador)

Marco 4 (restaurante/cozinha) → só se houver exigência real
```

**Próximo passo prático:** criar o board com as listas acima e puxar os cards do Marco 0 — começando por
[M0-01] (contas) e [M0-07] (decisão de push), que são os que mais destravam o resto.

# Foodie — plano dos aplicativos móveis

> **Nota de 09/12/2026:** este plano entrou no repositório no passo 0.3 do plano de ataque
> (`docs/CHECKLIST_LANCAMENTO.md`). Os apps móveis ficam para depois do piloto. Este texto é
> de 15/10, depois da decisão de 07/10 que levou os apps operacionais para PWA
> (`docs/PLANO_APPS_MOBILE.md`); se o app nativo do entregador continua valendo é **`(a confirmar)`**.

Data: 15/10/2026. Público-alvo: equipe de desenvolvimento que já conhece web/backend, mas está começando em mobile.
Leitura de apoio: `docs/PLANO_APPS_MOBILE.md` (histórico das decisões de engenharia) e `docs/ESTADO_ATUAL.md`.
Convenção: o que não estiver confirmado fica marcado como **`(a confirmar)`** — não se preenche lacuna por dedução.

---

## 1. Resumo executivo

Hoje o Foodie é 100% web: um site Next.js responsivo, que o navegador permite "instalar" no celular como **PWA**, e toda a operação (cozinha e entregador) acontece dentro do navegador.

> **PWA**, em uma frase: é o próprio site que o navegador deixa "adicionar à tela inicial" e abre como se fosse um app — sem passar por loja. Não é um app nativo.

Já existe **um app Expo em produção interna** — `platform/apps/kitchen` (KDS) — e a base de API para mobile já foi preparada em 25/09/2026 (`MobileSessionFilter` com Bearer + `springdoc-openapi`).

O que falta é **presença nas lojas** (o app aparecer com a marca na Play Store / App Store, poder ser descoberto e instalado de forma "oficial") e uma **camada de notificação mais confiável** do que a do navegador. Para isso vamos construir **dois apps React Native + Expo** — um para o **cliente** e um para o **entregador** — que consomem a **mesma API Java** que o site já consome. O backend **não muda de lugar**: continua na VPS; o app é apenas mais um cliente que faz chamadas HTTP para ela.

O trabalho é incremental e por marcos: **app do cliente (Android) → iOS → app do entregador**. O site/PWA permanece no ar e é o canal de todo mundo; os apps são canais adicionais.

**Em uma frase:** reaproveitamos o backend e a API que já existem e adicionamos dois aplicativos nas lojas — sem reescrever o servidor.

---

## 2. Contexto e decisão

### 2.1 O que já existe (reaproveitável)

Antes de construir, vale saber o que já está pronto e será reaproveitado — quase nada começa do zero:

| Ativo | Onde | Relevância para o app |
| --- | --- | --- |
| App Expo de referência | `platform/apps/kitchen` | Já é React Native + Expo + TS; serve de **modelo de projeto**, build e testes |
| Cliente de API tipado | `packages/api-client` (de `openapi.json`/`schema.d.ts`) | Tipos derivados do backend, sem duplicar à mão |
| OpenAPI da API | `GET /v3/api-docs` (springdoc) | Fonte do cliente TS |
| Auth por token | `MobileSessionFilter` (Bearer) + header `X-Foodie-Token` no login | App usa Bearer; web segue no cookie `foodie_session` |
| Push web | `WebPushSender` + chaves VAPID próprias | Modelo de notificação já em uso no web |
| PWA do entregador | `platform/apps/web/app/entregas/*` | Regras de negócio do entregador já implementadas |
| Deploy | Botão do GitHub / `release.ps1`; Caddy como proxy de borda | Backend já publicado e versionado |

Três termos da tabela que talvez sejam novos:

- **OpenAPI:** um arquivo que descreve todos os endpoints da API de forma padronizada. A partir dele, geramos automaticamente o cliente TS — assim o app não redigita os tipos do backend à mão.
- **Bearer token / cookie de sessão:** são duas formas de "provar que o usuário está logado". O web guarda um **cookie** (`foodie_session`); o app manda um **token** no cabeçalho `Authorization: Bearer <token>`. É o mesmo backend atendendo os dois.
- **Caddy:** o servidor que fica na "borda" e cuida do HTTPS/certificado, encaminhando as requisições para a API.

### 2.2 Não-objetivos

"Não-objetivo" é o que deixamos **de fora de propósito**, para o escopo não crescer sem querer:

- App nativo de **restaurante** e **cozinha** (o PWA cobre).
- Reescrever backend ou regras de negócio.
- Aposentar o site/PWA.
- Impressão **ESC/POS** (exige módulo nativo; fica para uma revisão futura).

---

## 3. Stack e por que cada peça

**Stack** é o conjunto de ferramentas/linguagens do projeto. Cada item abaixo foi escolhido por um motivo concreto — quase sempre para reaproveitar o que o time já domina no web:

| Camada | Escolha | Por quê |
| --- | --- | --- |
| Linguagem | **TypeScript** | Mesma do web (`api-client`); reaproveita validação (`zod`) e o conhecimento do time |
| Framework | **React Native + Expo** | Já usado em `apps/kitchen`; Expo cobre build, assinatura e **OTA** |
| Navegação | **React Navigation** (native-stack + bottom tabs) | Padrão de mercado; o fluxo muda por papel (cliente x entregador) |
| Dados de servidor | **TanStack Query** | Cuida de cache, retry e invalidação; consistente com o padrão web |
| Estado local | **Zustand** | Simples, sem boilerplate |
| Formulários/validação | **zod** | Regras compartilháveis com o backend |
| Armazenamento seguro | **expo-secure-store** | Token de sessão fora do bundle/armazenamento comum |
| Textos | **i18next** (pt-BR) | Alinhado ao idioma único do produto |
| Erros | camada única que traduz 400/401/403/404/409/503 | Nenhuma tela assume caminho feliz; mesmo envelope de erro da API |
| Testes | **Jest + RNTL** (unidade) e **Maestro** (E2E) | Qualidade mínima antes de publicar |
| Build/distribuição | **EAS Build** | Build fora da VPS; assinatura e envio às lojas |
| Observabilidade | **Sentry** + `X-Request-Id` da API | Correlação de erro app ↔ backend |

> **Boilerplate**, em uma frase: a "massa de código repetitivo" que toda tela/feature exigiria. Escolhas como Zustand e TanStack Query justamente reduzem esse trabalho manual.

**Expo "managed" x "bare":** começamos no fluxo **managed** (sem código nativo próprio). Só migramos para **bare / config plugin** se um requisito exigir módulo nativo (ex.: ESC/POS) — evitando custo e complexidade sem necessidade.

- **Managed:** o Expo cuida do código nativo por você; você escreve só JavaScript/TypeScript.
- **Bare:** você passa a ter o projeto nativo (Android/iOS) na mão, podendo adicionar código nativo — em troca de mais manutenção.

---

## 4. Arquitetura do app

**Arquitetura** é como as partes do app se organizam. Aqui, a ideia central é o app ser um **cliente fino**: ele não duplica regra de negócio, apenas **apresenta telas** e **chama a API** — quem decide "o que pode e o que não pode" continua sendo o backend.

```
┌──────────────────── App (React Native + Expo) ────────────────────┐
│  Telas (React Navigation)                                         │
│  Hooks de dados (TanStack Query) ──► api-client (tipos OpenAPI)   │
│  Estado local (Zustand)                                           │
│  Sessão (expo-secure-store)  │  Push (Expo/APNs/FCM)              │
└───────────────────────────────┬───────────────────────────────────┘
                                 │ HTTPS (Bearer token)
                        ┌────────┴─────────┐
                        │  API Java (VPS)  │  ← mesmo backend do site
                        │  + Caddy (TLS)   │
                        └──────────────────┘
```

- **Monorepo:** o app entra como novo projeto em `platform/apps/` (ex.: `apps/mobile-client`), consumindo `packages/api-client`. *Monorepo* = vários projetos (site, apps, pacotes) no mesmo repositório, compartilhando código.
- **Contrato:** o `api-client` é **gerado do OpenAPI** (`OpenApiDumpTest` regera o spec quando a API não está no ar) — sem tipos manuais.
- **Sem estado de sessão no servidor:** a API é **stateless** (não guarda "quem está logado" no servidor); o app autentica por **token Bearer** e renova como o web.

---

## 5. Integração com a API existente

O app não cria endpoints novos: ele usa os mesmos do site. O que muda é o "combinado" de autenticação.

1. **Login:** o app envia credenciais, recebe o token no header `X-Foodie-Token` e passa a enviar `Authorization: Bearer <token>` em cada chamada. O web continua no cookie — **um backend, dois modelos de sessão**.
2. **Pedidos/pagamento:** os fluxos do site (`/orders/*`, `/orders/{id}/payment/online*`) são os mesmos. O cartão é tokenizado no cliente; o **Pix** vem por QR (imagem/base64). *Tokenizar* = trocar os dados do cartão por um "código temporário", evitando trafegar o número do cartão.
3. **Webhook/pagamento:** a cobrança é do Checkout Transparente via Orders; a URL de retorno do app (`MOBILE_PAYMENT_RETURN_URL`) **perdeu efeito** e não é mais usada — deep link de pagamento não é requisito hoje.
4. **Push:** no web é **Web Push/VAPID**. No app, avaliar:
   - **Expo Push** (usa APNs no iOS e FCM no Android) — mais simples, porém **reintroduz dependência de Firebase**, removida em 07/10;
   - ou **Web Push** dentro do WebView, se o app for majoritariamente web.
   `(a confirmar qual caminho compensa — depende do nível de notificação nativa desejado.)`
5. **Deep links / universal links:** necessários para abrir pedido/pagamento direto no app; planejar (Android App Links e iOS Universal Links) `(a confirmar)`.

> **Push** = a notificação que "acorda" o celular mesmo com o app fechado. **Webhook** = um aviso que o serviço de pagamento envia para o nosso backend quando algo acontece (ex.: pagamento aprovado).

---

## 6. O que roda onde

Dúvida comum de quem vem de web: "onde o app roda?". A tabela separa o que fica no **aparelho**, o que fica no **servidor** e o que é **serviço de terceiro**:

| Componente | Onde roda | Observação |
| --- | --- | --- |
| App cliente/entregador | **No aparelho** | Instalado pela loja; roda por conta própria |
| API Java + banco | **VPS (já existe)** | Nada novo de servidor por causa do app |
| Site/PWA | **VPS (já existe)** | Canal permanente; não é substituído |
| Build (AAB/IPA) | **Nuvem (EAS)** | Fora da VPS, que também roda o Foodie |
| Publicação | **Play Console / App Store Connect** | Revisão humana de cada versão |
| Atualizações OTA (`expo-updates`) | Pode ser self-hosted na VPS | Só JS/assets; **mudança nativa não passa por OTA** |

**Ponto-chave:** a VPS **não entrega o app ao celular**. A distribuição é da loja (ou, no Android, de um arquivo baixado). A VPS continua sendo o **lado servidor** (API, site, automação).

---

## 7. Distribuição e ciclo nas lojas (o que quem vem da web precisa saber)

No web, publicar é "dar deploy" e pronto. Em app de loja existe um **ciclo próprio** — cada item abaixo é um conceito novo para quem só fez web:

- **Android** empacota em **AAB** (Play) ou **APK** (instalação direta). Assinatura por **keystore**.
  - *AAB* = formato que a Play Store usa para gerar o app final; *APK* = arquivo que se instala direto; *keystore* = "senha/certificado" que assina o app.
- **iOS** empacota em **IPA**, distribuído via **App Store**, com **provisioning profile** e certificados da conta Apple; testes por **TestFlight**.
  - *IPA* = o "APK do iPhone"; *provisioning profile* = autorização da Apple para o app rodar; *TestFlight* = canal de teste do iOS.
- **Contas:** **Play Console** (taxa única, 25 dólares) e **Apple Developer** (taxa anual, 99 dólares); titular = **Foodie** `(a confirmar)`.
- **Revisão:** cada versão passa por revisão da loja (dias, podendo reprovar). Diferente do deploy web, que é imediato.
- **OTA (`expo-updates`):** corrige tela/lógica **sem** passar de novo pela revisão; **não** serve para mudar código nativo (nesse caso, nova versão na loja).
- **Como "aparece" o app:** ícone, nome, capturas e **política de privacidade** obrigatória (iOS especialmente rígido) `(a confirmar)`.

---

## 8. Marcos (com entregáveis técnicos)

**Marcos** são entregas independentes e verificáveis — cada um é publicado e validado antes do próximo começar.

### Marco 0 — Preparação
- Contas **Play Console** e **Apple Developer** em nome da Foodie `(a confirmar se já existem)`.
- Projeto Expo novo no monorepo + `EAS` configurado; **assistente de build** na CI (GitHub Actions).
- **Política de privacidade** e materiais de loja.
- Confirmar contrato **OpenAPI** e auth Bearer (já existem).

### Marco 1 — App do cliente (Android)
- Telas: catálogo, carrinho, checkout, pagamento (Pix/cartão), pedidos e acompanhamento.
- Sessão Bearer em `expo-secure-store`; tratamento de erro por status.
- Push definido (ver §5.4) e deep links de pedido.
- Publicação em **faixa de teste interno** na Play Console antes de produção.
- **Aceite:** pedido completo (criado → pago → acompanhado) pelo app, com notificação recebida.

### Marco 2 — App do cliente (iOS)
- Conta Apple, provisioning, TestFlight e ajustes de push (APNs).
- **Aceite:** mesmo fluxo do Marco 1 no iPhone.

### Marco 3 — App do entregador
- Telas derivadas de `/entregas`: entregas do dia, turno, histórico, ganhos.
- Notificação de novo pedido; eventos `picked_up`/`delivered`.
- **Aceite:** entregador aceita, retira e conclui pelo app, com estado refletido no painel.

### Marco 4 — Restaurante/cozinha (condicional)
- Só se surgir exigência (ex.: **ESC/POS** ou presença de loja por papel). Estimula migração para **Expo bare + módulo nativo**.

**Ordem:** cliente → entregador; Android → iOS. Cada marco é publicado e validado isoladamente.

---

## 9. Qualidade e testes

Metas de qualidade que valem para todas as telas e chamadas:

- **Contrato tipado ponta a ponta**, sem `any`; `tsc` no CI. *`any`* = tipo "tanto faz" do TypeScript que desliga a checagem; evitamos para o compilador pegar erros.
- Toda tela com estados **carregando/vazio/erro/offline** e botão de recarregar.
- Toda chamada com **timeout** e **retry** controlado (TanStack Query).
- **Testes:** Jest + RNTL (hooks/componentes), MSW (API mockada), contrato e **E2E Maestro** no fluxo de pedido.
  - *Jest* = executor de testes; *RNTL* = testa componentes React Native; *MSW* = simula a API nos testes; *Maestro* = testa o app de ponta a ponta (E2E) como um usuário faria.
- **Acessibilidade:** rótulos, contraste, foco, leitor de tela.
- **Build reproduzível em CI:** lint + `tsc` + testes + EAS.
- **Performance:** listas virtualizadas, `expo-image`, Hermes.

Referência viva: `apps/kitchen` já segue parte desses padrões (testes de componente e domínio).

---

## 10. Custos e recursos

Aqui só damos **faixas relativas** (ordem de grandeza), não valores fechados — os números exatos ficam como `(a confirmar)`:

- **Servidor:** sem custo novo — a VPS já roda o backend. Medir consumo antes de cada publicação.
- **Lojas:** taxa única (Google) + taxa anual (Apple) `(a confirmar valores)`.
- **Build:** EAS tem faixa gratuita e faixas pagas por volume `(a confirmar)`.
- **Esforço (faixas):**
  - App **cliente**: maior bloco (paridade com o site).
  - App **entregador**: médio (reaproveita `/entregas` e o app da cozinha como referência).
  - **iOS** tende a custar mais que Android (conta, revisão, push).
- **Custo recorrente mais subestimado:** manter **duas bases** por papel nativo (site + app) — cada mudança de fluxo é feita duas vezes.

---

## 11. Riscos técnicos e mitigações

**Risco** é o que pode dar errado; **mitigação** é o que fazemos para reduzir a chance ou o impacto.

| Risco | Mitigação |
| --- | --- |
| Duas bases (site + app) | Começar só por cliente e entregador; PWA cobre a operação |
| Reprovação na revisão da loja | Política de privacidade pronta; seguir diretrizes; submeter em faixa de teste antes |
| **Push** reaproximar o Firebase | Decidir Expo push x Web Push no WebView (§5.4) antes do Marco 1 |
| iOS mais caro/rigoroso | Android primeiro; iOS como marco próprio |
| Módulo nativo (ESC/POS) | Fora do escopo; só no Marco 4, via Expo bare |
| Build competir com o Foodie na VPS | Build na nuvem (EAS); VPS só serve API |
| Divergência de canais (site x app) | Um backend e um login; app é entrada adicional |
| Deep link de pagamento | Não é requisito hoje (Checkout Transparente); reavaliar se mudar |

---

## 12. Convivência com web/PWA e dados

- O site/PWA **continua no ar**; nada é desligado.
- Conta, pedidos e pagamentos ficam no **mesmo backend** e são acessíveis pelos dois canais.
- Quem instala o app faz login **uma vez** e enxerga os mesmos dados do site.
- O app do entregador é **opcional**; o PWA `/entregas` continua funcionando.

---

## 13. Perguntas frequentes (técnicas)

**Por que React Native e não nativo (Kotlin/Swift) ou Flutter?**
RN reaproveita TypeScript, o `api-client` do OpenAPI e o app da cozinha que já é Expo. Flutter exigiria Dart do zero; nativo puro dobraria o esforço (duas bases, uma por sistema).

**O app conversa com o mesmo endpoint do site?**
Sim. Autentica por Bearer em vez de cookie; o resto é a mesma API.

**O app precisa de servidor dedicado?**
Não. A API na VPS já atende; o app é só mais um cliente.

**Como atualizar o app sem esperar a loja?**
OTA (`expo-updates`) para mudanças de JS/tela. Módulos nativos exigem nova versão na loja.

**O que é TestFlight / faixa interna?**
Canais de teste: iOS (TestFlight) e Android (faixa de teste interno) antes de liberar ao público.

**Precisamos do Firebase?**
Só se escolhermos push via Expo/FCM. Alternativa: manter Web Push no fluxo web do app. Decisão no Marco 1.

---

## 14. Glossário mobile (para quem vem de web/backend)

- **React Native:** framework que roda React, mas gera **componentes nativos** do aparelho (e não HTML do navegador).
- **Expo:** conjunto de ferramentas que simplifica build, assinatura, OTA e publicação de apps RN.
- **Expo "managed" / "bare":** managed evita código nativo (o Expo cuida); bare permite módulos nativos (com mais custo de manutenção).
- **AAB / APK:** pacotes de app do Android (Play usa AAB; instalação direta usa APK).
- **IPA:** pacote de app do iOS.
- **Keystore / provisioning profile:** credenciais de assinatura (Android / iOS).
- **Play Console / App Store Connect:** os painéis de publicação de cada loja.
- **TestFlight:** distribuição de teste do iOS.
- **OTA (expo-updates):** atualização de JS/assets sem nova revisão de loja.
- **Deep link / universal link:** abrir uma tela específica do app a partir de um link.
- **APNs / FCM:** serviços de push da Apple / do Google.
- **PWA:** site instalável que roda no navegador, sem loja.
- **ESC/POS:** protocolo de impressora térmica de cupom; exige código nativo.

---

## 15. Próximos passos

1. Revisar e **aprovar** este documento e as premissas.
2. Executar o **Marco 0** (contas de loja, política de privacidade, projeto Expo + EAS no monorepo).
3. Construir e publicar o **Marco 1** (app do cliente, Android) em faixa de teste.
4. Seguir para **Marco 2** (iOS) e **Marco 3** (entregador).
5. Rever o **Marco 4** (restaurante/cozinha) só se houver exigência real.

Documentos complementares a produzir: especificação técnica por tela, decisão de push (§5.4), política de privacidade e runbook de publicação nas lojas.

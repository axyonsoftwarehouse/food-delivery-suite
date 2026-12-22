package com.foodie.api.payments;

import com.foodie.api.ApiException;
import com.foodie.api.payments.accounts.MerchantCredentials;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Mercado Pago — Checkout Transparente pela <b>API de Orders</b> ({@code POST /v1/orders}).
 *
 * <p>Esta é a integração da aplicação do Feastly (produto "Checkout Transparente via Orders"). A cobrança
 * antiga ({@code POST /v1/payments}, a "Payments API") é a integração <i>legacy</i> e não é atendida com
 * as credenciais desta aplicação: ela responde {@code 401 Unauthorized use of live credentials} tanto no
 * Pix quanto no cartão — medido em 02/10/2026 com a credencial de teste do painel, enquanto
 * {@code GET /v1/payment_methods} e {@code POST /checkout/preferences} respondem. Pela mesma razão a
 * preferência do Checkout Pro saiu daqui: o produto desta aplicação não é o Pro.
 *
 * <p>O dinheiro anda por aqui, mas <b>os dados do cartão não</b>: o número e o código de segurança viram
 * um {@code token} no navegador (MercadoPago.js + public key) e só o token chega a este serviço.
 *
 * <p>A notificação de mudança de status <b>não</b> se configura nesta classe: a API de Orders recusa
 * {@code notification_url} no corpo da requisição. A URL é registrada no painel do Mercado Pago
 * (Webhooks &gt; Configurar notificações &gt; evento "Order (Mercado Pago)") e chega ao nosso
 * {@code /webhooks/mercadopago}.
 */
@Service
public class MercadoPagoGateway implements PaymentGateway {
    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(MercadoPagoGateway.class);
    private final RestClient client;
    private final String webhookSecret;
    private final long webhookToleranceMillis;
    private final boolean card3ds;

    public MercadoPagoGateway(String baseUrl, String webhookSecret) {
        this(baseUrl, webhookSecret, 300, "on_fraud_risk");
    }

    @Autowired
    public MercadoPagoGateway(@Value("${app.mercadopago.base-url:https://api.mercadopago.com}") String baseUrl,
                              @Value("${app.mercadopago.webhook-secret:}") String webhookSecret,
                              @Value("${app.mercadopago.webhook-tolerance-seconds:300}") long webhookToleranceSeconds,
                              @Value("${app.mercadopago.card-3ds:on_fraud_risk}") String card3ds) {
        this.webhookSecret = webhookSecret;
        this.webhookToleranceMillis = Math.max(1, webhookToleranceSeconds) * 1000;
        // Chave de emergência do 3DS: só `never` desliga. Qualquer outro valor (inclusive erro de digitação)
        // mantém o padrão seguro, para um .env errado não tirar o 3DS sem querer.
        this.card3ds = !"never".equalsIgnoreCase(card3ds == null ? "" : card3ds.trim());
        if (!this.card3ds) {
            logger.warn("3DS do cartão DESLIGADO (MERCADOPAGO_CARD_3DS=never): o chargeback de fraude volta a ser da loja.");
        } else if (card3ds != null && !card3ds.isBlank() && !"on_fraud_risk".equalsIgnoreCase(card3ds.trim())) {
            logger.warn("MERCADOPAGO_CARD_3DS={} não reconhecido; 3DS segue ligado (on_fraud_risk). Use on_fraud_risk ou never.",
                card3ds.trim().replaceAll("[^0-9A-Za-z_-]", "?"));
        }
        // Cobrança/estorno acontecem dentro de transações com locks de pedido/assinatura; sem timeout,
        // uma resposta pendurada do provedor prenderia locks, thread e conexão do pool.
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    /** Ids do provedor entram no path; formato estrito evita path traversal vindo de notificação/painel. */
    private static String providerPathId(String externalId) {
        if (externalId == null || !externalId.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new ApiException(400, "Identificador de cobrança do provedor inválido");
        }
        return externalId;
    }

    /** Cada chamada usa o token da loja (decisão de 05/10/2026: o dinheiro é da loja, não há conta global). */
    private static String token(MerchantCredentials credentials) {
        if (credentials == null || credentials.accessToken() == null || credentials.accessToken().isBlank()) {
            throw new ApiException(409, "A loja não recebe pagamento online: conecte o Mercado Pago");
        }
        return credentials.accessToken();
    }

    @Override
    public String provider() {
        return "mercadopago";
    }

    @Override
    public Charge create(MerchantCredentials credentials, ChargeRequest request) {
        String token = token(credentials);
        try {
            return createOrder(request, request.idempotencyKey(), token);
        } catch (RestClientResponseException error) {
            // Cartão recusado: a API de Orders responde 402 com a order recusada. Isso é resultado de cobrança,
            // não falha do provedor — a tentativa tem de ser gravada (roteiro de 11/10/2026).
            java.util.Optional<Charge> recusa = recusaDoProvedor(error, request);
            if (recusa.isPresent()) return recusa.get();
            // O provedor guarda a chave de idempotência: se a tentativa anterior falhou (um 4xx), o mesmo
            // valor passa a ser recusado com "X-Idempotency-Key already used" e o pedido ficaria **sem
            // cobrança possível** até a chave expirar. Só nesse caso a segunda tentativa usa chave nova —
            // o que é seguro, porque um 409 de chave usada significa que a tentativa anterior não criou
            // ordem nenhuma (se tivesse criado, o provedor repetiria a resposta, não recusaria).
            if (chaveJaUsada(error)) {
                try {
                    return createOrder(request, request.idempotencyKey() + "-r2", token);
                } catch (RestClientResponseException segunda) {
                    java.util.Optional<Charge> recusaSegunda = recusaDoProvedor(segunda, request);
                    if (recusaSegunda.isPresent()) return recusaSegunda.get();
                    throw new ApiException(502, "Mercado Pago recusou a cobrança: " + providerMessage(segunda));
                }
            }
            throw new ApiException(502, "Mercado Pago recusou a cobrança: " + providerMessage(error));
        }
    }

    /**
     * Estorno total da order ({@code POST /v1/orders/{id}/refund}). Sem corpo a API de Orders devolve o
     * valor inteiro; a chave de idempotência evita estornar duas vezes se o admin clicar de novo.
     */
    @Override
    public Charge refund(MerchantCredentials credentials, String externalId, String idempotencyKey) {
        String token = token(credentials);
        String pathId = providerPathId(externalId);
        try {
            Map<String, Object> order = client.post().uri("/v1/orders/" + pathId + "/refund")
                .header("Authorization", "Bearer " + token)
                .header("X-Idempotency-Key", idempotencyKey)
                .retrieve().body(new ParameterizedTypeReference<Map<String, Object>>() {});
            return fromOrder(order == null ? Map.of() : order);
        } catch (RestClientResponseException error) {
            throw new ApiException(502, "Mercado Pago recusou o estorno: " + providerMessage(error));
        }
    }

    /** O provedor avisou que aquela chave de idempotência já foi usada (e a tentativa anterior falhou). */
    static boolean chaveJaUsada(RestClientResponseException error) {
        if (error.getStatusCode().value() != 409) return false;
        String corpo = error.getResponseBodyAsString();
        return corpo != null && corpo.toLowerCase(java.util.Locale.ROOT).contains("idempotency");
    }

    /**
     * A order recusada que veio no 402. O corpo exato está a confirmar no sandbox; aceita a order em
     * {@code data}, na raiz, ou só o {@code errors[].details} ("PAY…: rejected_by_issuer") — neste último caso
     * sem o id da order, que o webhook preenche depois.
     */
    java.util.Optional<Charge> recusaDoProvedor(RestClientResponseException error, ChargeRequest request) {
        if (error.getStatusCode().value() != 402) return java.util.Optional.empty();
        String corpo = error.getResponseBodyAsString();
        if (corpo == null || corpo.isBlank()) return java.util.Optional.empty();
        Map<String, Object> resposta;
        try {
            resposta = new ObjectMapper().readValue(corpo, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ilegivel) {
            return java.util.Optional.empty();
        }
        Map<String, Object> order = nested(resposta, "data");
        if (order == null && resposta.get("id") != null && resposta.get("transactions") != null) order = resposta;
        if (order != null && order.get("id") != null) {
            Charge lida = fromOrder(order);
            return java.util.Optional.of(new Charge(lida.externalId(), lida.externalReference(),
                lida.amountCents() > 0 ? lida.amountCents() : request.amountCents(), "rejected", lida.rawStatus(),
                null, null, null, null));
        }
        String detalhe = null;
        if (resposta.get("errors") instanceof List<?> erros && !erros.isEmpty() && erros.getFirst() instanceof Map<?, ?> erro
            && erro.get("details") instanceof List<?> detalhes && !detalhes.isEmpty()) {
            String texto = String.valueOf(detalhes.getFirst());
            int doisPontos = texto.lastIndexOf(':');
            detalhe = doisPontos >= 0 ? texto.substring(doisPontos + 1).trim() : texto.trim();
        }
        return java.util.Optional.of(new Charge(null, String.valueOf(request.orderId()), request.amountCents(), "rejected",
            detalhe == null || detalhe.isBlank() ? "rejected" : detalhe, null, null, null, null));
    }

    /** Cancela a order ainda não paga ({@code POST /v1/orders/{id}/cancel}) — o Pix em aberto. */
    @Override
    public Charge cancel(MerchantCredentials credentials, String externalId, String idempotencyKey) {
        String token = token(credentials);
        String pathId = providerPathId(externalId);
        try {
            Map<String, Object> order = client.post().uri("/v1/orders/" + pathId + "/cancel")
                .header("Authorization", "Bearer " + token)
                .header("X-Idempotency-Key", idempotencyKey)
                .retrieve().body(new ParameterizedTypeReference<Map<String, Object>>() {});
            Map<String, Object> corpo = order == null ? Map.of() : order;
            Charge lida = fromOrder(corpo);
            // Order cancelada/expirada vale mesmo se o pagamento de dentro ainda não mudou de status.
            String statusOrder = MercadoPagoStatus.normalize(str(corpo.get("status")));
            if ("cancelled".equals(statusOrder) || "expired".equals(statusOrder)) {
                return new Charge(lida.externalId(), lida.externalReference(), lida.amountCents(), statusOrder, lida.rawStatus(),
                    lida.qrCode(), lida.qrCodeBase64(), lida.ticketUrl(), lida.expiresAt());
            }
            return lida;
        } catch (RestClientResponseException error) {
            throw new ApiException(502, "Mercado Pago recusou o cancelamento: " + providerMessage(error));
        }
    }

    /**
     * Cria a order com a cobrança dentro ({@code transactions.payments}), no formato da documentação.
     * Pix: {@code payment_method {id: pix, type: bank_transfer}} com o QR na resposta. Cartão:
     * {@code payment_method {id: <bandeira>, type: credit_card, token, installments}}, com o token que o
     * navegador gerou.
     */
    private Charge createOrder(ChargeRequest request, String idempotencyKey, String token) {
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("type", "online");
        corpo.put("processing_mode", "automatic");
        corpo.put("total_amount", dinheiro(request.amountCents()));
        corpo.put("external_reference", request.externalReference() == null ? String.valueOf(request.orderId()) : request.externalReference());

        Map<String, Object> pagador = new LinkedHashMap<>();
        pagador.put("email", request.payerEmail());
        // O Mercado Pago usa o primeiro nome do pagador no resultado predefinido dos testes (APRO, OTHE…).
        if (request.payerFirstName() != null && !request.payerFirstName().isBlank()) {
            pagador.put("first_name", request.payerFirstName());
        }
        corpo.put("payer", pagador);

        Map<String, Object> meio = new LinkedHashMap<>();
        if ("card".equals(request.method())) {
            if (request.paymentMethodId() != null && !request.paymentMethodId().isBlank()) meio.put("id", request.paymentMethodId());
            meio.put("type", "credit_card");
            meio.put("token", request.cardToken());
            if (request.installments() != null) meio.put("installments", request.installments());
        } else {
            meio.put("id", "pix");
            meio.put("type", "bank_transfer");
        }
        Map<String, Object> pagamento = new LinkedHashMap<>();
        pagamento.put("amount", dinheiro(request.amountCents()));
        pagamento.put("payment_method", meio);
        corpo.put("transactions", Map.of("payments", List.of(pagamento)));
        if ("card".equals(request.method()) && card3ds) {
            // 3DS só quando o banco achar a compra arriscada; com a compra autenticada, o chargeback por fraude
            // passa da loja para a bandeira (spec de 14/10/2026, regra 1). O Pix não tem 3DS. Com
            // MERCADOPAGO_CARD_3DS=never o `config` sai, e o corpo volta ao de antes da #39.
            corpo.put("config", Map.of("online", Map.of("transaction_security",
                Map.of("validation", "on_fraud_risk", "liability_shift", "required"))));
        }

        // Sem `notification_url`: a API de Orders recusa campo extra no corpo
        // (`400 unsupported_properties: additionalProperties '$.notification_url' not allowed`).
        // A notificação de orders se configura no painel do Mercado Pago (Webhooks > Configurar
        // notificações > evento "Order (Mercado Pago)"), apontando para o nosso /webhooks/mercadopago.
        return fromOrder(post("/v1/orders", corpo, idempotencyKey, token));
    }

    /**
     * Consulta a order. Cobranças criadas antes da mudança para a API de Orders guardaram um id de
     * pagamento — para essas, o caminho antigo continua valendo, senão a conciliação de um pedido
     * antigo quebraria.
     */
    @Override
    public Charge fetch(MerchantCredentials credentials, String externalId) {
        String token = token(credentials);
        String pathId = providerPathId(externalId);
        try {
            return fromOrder(get("/v1/orders/" + pathId, token));
        } catch (RestClientResponseException naoEhOrder) {
            // 4xx na order pode ser cobrança da época da Payments API **ou** um id que não existe para a
            // API deles (o teste do painel manda "123456" e o provedor responde 400 "path param order id
            // is invalid"). Vale tentar o caminho antigo antes de concluir que não é nossa.
            if (naoEhOrder.getStatusCode().is4xxClientError()) {
                try {
                    return fromPayment(get("/v1/payments/" + pathId, token));
                } catch (RestClientResponseException naoEhPagamento) {
                    if (naoEhPagamento.getStatusCode().is4xxClientError()) {
                        throw new ApiException(404, "Cobrança não encontrada no provedor: " + externalId
                            + " (" + providerMessage(naoEhPagamento) + ")");
                    }
                    throw new ApiException(502, "Mercado Pago recusou a consulta: " + providerMessage(naoEhPagamento));
                }
            }
            throw new ApiException(502, "Mercado Pago recusou a consulta: " + providerMessage(naoEhOrder));
        }
    }

    /**
     * Primeira mensagem útil que o provedor devolveu. Sem isto o atendimento (e quem está na tela) recebe
     * só "recusou a cobrança (400)" e não descobre que o motivo era, por exemplo, o email do pagador.
     */
    static String providerMessage(RestClientResponseException error) {
        String situacao = "HTTP " + error.getStatusCode().value();
        String corpo = error.getResponseBodyAsString();
        if (corpo == null || corpo.isBlank()) return situacao;
        try {
            Map<String, Object> resposta = new ObjectMapper().readValue(corpo, new TypeReference<Map<String, Object>>() {});
            Object mensagem = resposta.get("message");
            if (mensagem != null && !String.valueOf(mensagem).isBlank()) {
                // A raiz pode trazer só o nome genérico do status ("Unprocessable Entity"): o motivo de verdade
                // vem no `errors[]` da API de Orders (422 do cancelamento durante o 3DS, 14/10/2026).
                String erroOrders = primeiroErro(resposta);
                String detalhe = primeiroDetalhe(resposta);
                if (erroOrders == null) return situacao + " - " + mensagem;
                return situacao + " - " + mensagem + " (" + erroOrders + (detalhe == null ? "" : "; " + detalhe) + ")";
            }
            if (resposta.get("cause") instanceof List<?> causas && !causas.isEmpty() && causas.getFirst() instanceof Map<?, ?> primeira) {
                Object descricao = primeira.get("description");
                if (descricao != null && !String.valueOf(descricao).isBlank()) return situacao + " - " + descricao;
            }
            // A API de Orders erra em `errors[]` (não em `message`/`cause`). Sem isto, um campo recusado
            // virava só "HTTP 400" e o motivo — que estava no corpo — ficava invisível.
            // A API de Orders erra em `errors[]` (não em `message`/`cause`). Sem isto, um campo recusado
            // virava só "HTTP 400" e o motivo — que estava no corpo — ficava invisível.
            String erroOrders = primeiroErro(resposta);
            if (erroOrders == null) return situacao;
            String detalhe = primeiroDetalhe(resposta);
            return situacao + " - " + erroOrders + (detalhe == null ? "" : " (" + detalhe + ")");
        } catch (Exception ignorado) {
            return situacao;
        }
    }

    /** {@code código: mensagem} do primeiro item de {@code errors[]}, só o que existir; nulo sem nenhum dos dois. */
    private static String primeiroErro(Map<String, Object> resposta) {
        if (!(resposta.get("errors") instanceof List<?> erros) || erros.isEmpty() || !(erros.getFirst() instanceof Map<?, ?> erro)) return null;
        String codigo = str(erro.get("code"));
        String texto = str(erro.get("message"));
        boolean temCodigo = codigo != null && !codigo.isBlank();
        boolean temTexto = texto != null && !texto.isBlank();
        if (temCodigo && temTexto) return codigo + ": " + texto;
        if (temCodigo) return codigo;
        return temTexto ? texto : null;
    }

    /** {@code details[0]} do primeiro item de {@code errors[]} (o campo recusado, por exemplo); nulo se faltar. */
    private static String primeiroDetalhe(Map<String, Object> resposta) {
        if (!(resposta.get("errors") instanceof List<?> erros) || erros.isEmpty() || !(erros.getFirst() instanceof Map<?, ?> erro)) return null;
        if (!(erro.get("details") instanceof List<?> detalhes) || detalhes.isEmpty()) return null;
        String detalhe = str(detalhes.getFirst());
        return detalhe == null || detalhe.isBlank() ? null : detalhe;
    }

    @Override
    public java.util.Optional<String> webhookAccountId(WebhookRequest request) {
        Object userId = request.body().get("user_id");
        return userId == null ? java.util.Optional.empty() : java.util.Optional.of(String.valueOf(userId));
    }

    @Override
    public java.util.Optional<String> webhookDeauthorization(WebhookRequest request) {
        Map<String, Object> body = request.body();
        if (!"mp-connect".equals(firstString(body, "type", "topic"))) return java.util.Optional.empty();
        String action = firstString(body, "action");
        if (action == null || !action.contains("deauthorized")) return java.util.Optional.empty();
        String signedId = signedDataId(request);
        String bodyUserId = webhookAccountId(request).orElse(null);
        // type/action/user_id do corpo não são assinados; a conta só é aceita quando o user_id é o
        // mesmo data.id coberto pela assinatura e tem formato numérico de usuário do Mercado Pago.
        if (signedId == null || bodyUserId == null || !signedId.equals(bodyUserId) || !signedId.matches("\\d{1,20}")) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(signedId);
    }

    /**
     * A notificação do Mercado Pago: no Checkout Transparente via Orders o tópico é {@code order} e o id
     * que interessa é o da order; o tópico {@code payment} continua aceito (é o que chega quando a
     * notificação é de um pagamento).
     */
    @Override
    public java.util.Optional<String> webhookChargeId(WebhookRequest request) {
        Map<String, Object> body = request.body();
        String type = firstString(body, "type", "topic");
        if (type != null && !"order".equals(type) && !"payment".equals(type)) return java.util.Optional.empty();
        String bodyId = body.get("data") instanceof Map<?, ?> data && data.get("id") != null ? String.valueOf(data.get("id")) : null;
        String queryId = request.query().get("data.id");
        // A assinatura cobre o id da query quando ele existe. Não deixa o corpo trocar por outro id.
        if (queryId != null && bodyId != null && !queryId.equalsIgnoreCase(bodyId)) return java.util.Optional.empty();
        String id = bodyId != null ? bodyId : queryId;
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,128}")) return java.util.Optional.empty();
        return java.util.Optional.of(id);
    }

    /** Id coberto pela assinatura: a query manda; o corpo é a reserva quando a query não traz data.id. */
    private static String signedDataId(WebhookRequest request) {
        String queryId = request.query().get("data.id");
        if (queryId != null && !queryId.isBlank()) return queryId;
        return request.body().get("data") instanceof Map<?, ?> data && data.get("id") != null ? String.valueOf(data.get("id")) : null;
    }

    @Override
    public boolean verifyWebhook(WebhookRequest request) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            // Falha fechada: sem o segredo não há como conferir a assinatura. Antes disto a notificação era
            // aceita sem segredo (endpoint aberto a qualquer origem); agora recusa e diz o que falta, para
            // não confundir com "segredo trocado".
            logger.warn("Webhook do Mercado Pago recusado (401): MERCADOPAGO_WEBHOOK_SECRET não configurado. "
                + "Configure o segredo do webhook (painel do Mercado Pago > Webhooks) para voltar a aceitar notificações.");
            return false;
        }
        // Qualquer tipo de notificação (order, payment, mp-connect…): o id do corpo é o reserva quando a
        // query não traz `data.id`. Antes só order/payment tinham reserva e a mp-connect assinava "id:".
        String dataId = request.body().get("data") instanceof Map<?, ?> data && data.get("id") != null ? String.valueOf(data.get("id")) : null;
        // O manifesto é assinado sobre o `data.id` da **query string** (`?data.id=...`) — a documentação
        // do provedor é explícita, e o corpo pode trazer um id diferente (o pedido) do que vem na query.
        String idDoManifesto = request.query().getOrDefault("data.id", dataId);
        String requestId = header(request.headers(), "x-request-id");
        String ts = null;
        String v1 = null;
        String signature = header(request.headers(), "x-signature");
        if (signature != null) {
            for (String part : signature.split(",")) {
                String[] pair = part.split("=", 2);
                if (pair.length != 2) continue;
                if ("ts".equals(pair[0].trim())) ts = pair[1].trim();
                else if ("v1".equals(pair[0].trim())) v1 = pair[1].trim();
            }
        }
        long agora = System.currentTimeMillis();
        if (!WebhookVerifier.fresh(ts, agora, webhookToleranceMillis)) {
            // Diagnóstico: a documentação do provedor se contradiz sobre a unidade do `ts` (segundos ou
            // milissegundos). O valor recebido não é segredo e diz qual é a unidade real; vem de fora, então
            // entra no log curto e só com caracteres seguros.
            String tsLog = ts == null ? "AUSENTE" : ts.substring(0, Math.min(20, ts.length())).replaceAll("[^0-9A-Za-z._-]", "?");
            logger.warn("Webhook do Mercado Pago recusado (401): ts ausente, inválido ou fora da janela de {} s "
                    + "(x-signature={} ts={} dígitos={} agora-ms={})",
                webhookToleranceMillis / 1000, signature == null ? "AUSENTE" : "presente",
                tsLog, ts == null ? 0 : ts.length(), agora);
            return false;
        }
        boolean valida = WebhookVerifier.verify(webhookSecret, idDoManifesto, requestId, ts, v1);
        if (!valida) {
            // Notificação recusada é evento de operação: sem isto só se vê "401" e não se sabe se o
            // provedor mudou o formato, se a chave está trocada ou se faltou um header. O manifesto tem
            // apenas ids e horário — o segredo nunca entra no log.
            logger.warn("Webhook do Mercado Pago recusado (401): assinatura={} request-id={} ts={} id-query={} id-corpo={} id-evento={} manifesto={}",
                v1 == null ? "ausente" : v1.substring(0, Math.min(8, v1.length())) + "…",
                requestId == null ? "AUSENTE" : "presente",
                ts, idDoManifesto, dataId, request.body().get("id"),
                WebhookVerifier.manifest(idDoManifesto, requestId, ts));
        }
        return valida;
    }

    private static String firstString(Map<String, Object> body, String... keys) {
        for (String key : keys) {
            Object value = body.get(key);
            if (value != null) return String.valueOf(value);
        }
        return null;
    }

    private static String header(Map<String, String> headers, String name) {
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) return entry.getValue();
        }
        return null;
    }

    /**
     * Converte a order na cobrança do Feastly. Quando existe pagamento dentro da order, é o status dele que
     * vale (o da order é mais grosso); {@code status_detail} fica em {@code raw_status}, que é o que
     * explica a recusa para quem está na tela. O id guardado é o da <b>order</b>, que é o que a
     * notificação e a consulta usam.
     */
    Charge fromOrder(Map<String, Object> order) {
        Map<String, Object> pagamento = primeiroPagamento(order);
        String status = pagamento != null ? str(pagamento.get("status")) : str(order.get("status"));
        String detalhe = pagamento != null ? str(pagamento.get("status_detail")) : str(order.get("status_detail"));
        long centavos = pagamento != null && pagamento.get("amount") != null
            ? amountCents(pagamento.get("amount"))
            : amountCents(order.get("total_amount"));
        Map<String, Object> meio = pagamento == null ? null : nested(pagamento, "payment_method");
        String normalizado = MercadoPagoStatus.normalize(status);
        // A URL do banco só vale enquanto a cobrança espera o desafio: a resposta final ainda pode trazê-la.
        Map<String, Object> seguranca = meio == null ? null : nested(meio, "transaction_security");
        String desafio = "pending".equals(normalizado) && seguranca != null ? str(seguranca.get("url")) : null;
        return new Charge(str(order.get("id")), str(order.get("external_reference")), centavos,
            normalizado, textoOu(detalhe, status),
            meio == null ? null : str(meio.get("qr_code")), meio == null ? null : str(meio.get("qr_code_base64")),
            meio == null ? null : str(meio.get("ticket_url")), prazo(order, pagamento), desafio);
    }

    /**
     * Prazo do Pix. A API de Orders o põe no pagamento ({@code transactions.payments[].date_of_expiration}),
     * conferido numa order real do staging em 07/11/2026; a order não traz o campo. A leitura da order
     * fica como reserva.
     */
    private static Instant prazo(Map<String, Object> order, Map<String, Object> pagamento) {
        Instant doPagamento = pagamento == null ? null : instant(pagamento.get("date_of_expiration"));
        return doPagamento != null ? doPagamento : instant(order.get("date_of_expiration"));
    }

    /** Caminho antigo (Payments API), só para consultar cobrança criada antes desta mudança. */
    private Charge fromPayment(Map<String, Object> payment) {
        String status = str(payment.get("status"));
        return new Charge(str(payment.get("id")), str(payment.get("external_reference")), amountCents(payment.get("transaction_amount")),
            MercadoPagoStatus.normalize(status), textoOu(str(payment.get("status_detail")), status),
            null, null, null, instant(payment.get("date_of_expiration")));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> primeiroPagamento(Map<String, Object> order) {
        Object transacoes = order.get("transactions");
        if (!(transacoes instanceof Map<?, ?> mapa)) return null;
        Object pagamentos = mapa.get("payments");
        if (pagamentos instanceof List<?> lista && !lista.isEmpty() && lista.getFirst() instanceof Map<?, ?> primeiro) {
            return (Map<String, Object>) primeiro;
        }
        return null;
    }

    private Map<String, Object> get(String path, String token) {
        return client.get().uri(path).header("Authorization", "Bearer " + token)
            .retrieve().body(new ParameterizedTypeReference<Map<String, Object>>() {});
    }

    private Map<String, Object> post(String path, Map<String, Object> body, String idempotencyKey, String token) {
        return client.post().uri(path)
            .header("Authorization", "Bearer " + token)
            .header("X-Idempotency-Key", idempotencyKey == null || idempotencyKey.isBlank() ? UUID.randomUUID().toString() : idempotencyKey)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve().body(new ParameterizedTypeReference<Map<String, Object>>() {});
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> nested(Map<String, Object> source, String... path) {
        Object current = source;
        for (String key : path) {
            if (!(current instanceof Map<?, ?> map)) return null;
            current = map.get(key);
        }
        return current instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }

    private static String textoOu(String preferido, String alternativa) {
        return preferido == null || preferido.isBlank() ? alternativa : preferido;
    }

    /** O Mercado Pago espera o valor como texto com duas casas ("50.00"). */
    static String dinheiro(long centavos) {
        return String.format(java.util.Locale.ROOT, "%.2f", centavos / 100.0);
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static long amountCents(Object value) {
        if (value instanceof Number number) return Math.round(number.doubleValue() * 100);
        if (value instanceof String text) {
            try { return Math.round(Double.parseDouble(text) * 100); } catch (NumberFormatException ignored) { return 0; }
        }
        return 0;
    }

    private static Instant instant(Object value) {
        if (value == null) return null;
        try { return OffsetDateTime.parse(String.valueOf(value)).toInstant(); } catch (RuntimeException error) { return null; }
    }
}

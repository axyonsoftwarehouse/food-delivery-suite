package com.foodie.api.payments;

import com.foodie.api.ApiException;
import com.foodie.api.auth.User;
import com.foodie.api.payments.accounts.MerchantCredentials;
import com.foodie.api.payments.accounts.PaymentAccountService;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OnlinePaymentService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(OnlinePaymentService.class);
    private static final Set<String> METHODS = Set.of("pix", "card");
    /** Valores aceitos pela coluna status de order_payments. */
    private static final Set<String> STATUSES = Set.of("pending", "paid", "cancelled", "refunded", "rejected", "expired");
    /** Pedidos que não vão mais ser preparados: pagamento que chega depois é devolvido na hora. */
    private static final Set<String> DEAD_ORDER = Set.of("cancelled", "rejected", "expired");
    private static final Set<String> CLOSED_ORDER = Set.of("delivered", "rejected", "cancelled", "expired", "failed");
    /** Cobrança que não vai mais ser paga: o cliente pode tentar de novo (outro cartão, novo Pix). */
    private static final Set<String> RETRYABLE = Set.of("rejected", "expired", "cancelled");
    /** TLDs reservados (RFC 6761/2606) e de rede interna: o Mercado Pago recusa como email do pagador. */
    private static final Set<String> TLDS_RESERVADOS = Set.of("local", "localhost", "test", "invalid", "example", "internal", "lan", "home");

    private final JdbcTemplate jdbc;
    private final PaymentGatewayRegistry gateways;
    private final com.foodie.api.finance.LedgerService ledger;
    private final PaymentAccountService accounts;
    private final com.foodie.api.orders.PaymentService orderPayments;
    private final boolean allowDirectOnlineCharges;

    public OnlinePaymentService(JdbcTemplate jdbc, PaymentGatewayRegistry gateways, com.foodie.api.finance.LedgerService ledger,
                                PaymentAccountService accounts, com.foodie.api.orders.PaymentService orderPayments,
                                @Value("${app.payments.allow-direct-online-charges:false}") boolean allowDirectOnlineCharges) {
        this.jdbc = jdbc;
        this.gateways = gateways;
        this.ledger = ledger;
        this.accounts = accounts;
        this.orderPayments = orderPayments;
        this.allowDirectOnlineCharges = allowDirectOnlineCharges;
    }

    /**
     * Intenção de cobrança online. {@code cardToken} vem do navegador (checkout transparente) e é o
     * único dado do cartão que chega até aqui; {@code installments}, {@code docType} e {@code docNumber}
     * só se aplicam a cartão.
     */
    public record Intent(String method, String provider, String cardToken, Integer installments, String docType, String docNumber, String paymentMethodId) {
        /** Cartão sem a bandeira (o formulário manda a bandeira quando o Mercado Pago a informa). */
        public Intent(String method, String provider, String cardToken, Integer installments, String docType, String docNumber) {
            this(method, provider, cardToken, installments, docType, docNumber, null);
        }

        public static Intent of(String method, String provider) {
            return new Intent(method, provider, null, null, null, null, null);
        }
    }

    /** A cobrança online direta está ligada nesta instalação? É o que o checkout precisa saber para oferecer. */
    public boolean directChargesAllowed() {
        return allowDirectOnlineCharges;
    }

    @Transactional
    public Map<String, Object> startIntent(User actor, long orderId, String method, String provider) {
        return startIntent(actor, orderId, Intent.of(method, provider));
    }

    @Transactional
    public Map<String, Object> startIntent(User actor, long orderId, Intent intent) {
        String method = intent.method();
        String provider = intent.provider();
        if (method == null || !METHODS.contains(method)) throw new ApiException(400, "Forma de pagamento online inválida");
        List<Map<String, Object>> orders = jdbc.queryForList("SELECT id, customer_id, restaurant_id, total_cents, status FROM orders WHERE id = ? FOR UPDATE", orderId);
        if (orders.isEmpty()) throw new ApiException(404, "Pedido não encontrado");
        Map<String, Object> order = orders.getFirst();
        boolean owner = ((Number) order.get("customer_id")).longValue() == actor.id();
        if (!owner && !"admin".equals(actor.role())) throw new ApiException(403, "Acesso não autorizado");
        if (CLOSED_ORDER.contains((String) order.get("status"))) throw new ApiException(409, "Este pedido não aceita mais pagamento");
        long restaurantId = ((Number) order.get("restaurant_id")).longValue();

        List<Map<String, Object>> payments = jdbc.queryForList(
            "SELECT id, modality, status, method, provider, external_id, idempotency_key, qr_code, ticket_url, amount_due_cents, payment_account_id FROM order_payments WHERE order_id = ? FOR UPDATE", orderId);
        if (payments.isEmpty()) throw new ApiException(409, "Pagamento do pedido não encontrado");
        Map<String, Object> payment = payments.getFirst();
        if (!"online".equals(payment.get("modality"))) {
            throw new ApiException(409, "Este pedido não foi criado para pagamento online");
        }
        String paymentStatus = (String) payment.get("status");
        boolean pixAbertoParaCartao = false;
        if ("paid".equals(paymentStatus)) throw new ApiException(409, "Este pedido já está pago");
        boolean temCodigo = payment.get("qr_code") != null || payment.get("ticket_url") != null;
        // Pix criado no provedor e ainda sem QR (criação assíncrona do Mercado Pago, spec de 14/10/2026
        // "Pix sem QR", regras 5 e 7): é um Pix vivo como o que já tem código.
        boolean pixSendoGerado = !temCodigo && "pix".equals(payment.get("method")) && payment.get("external_id") != null;
        if ("pending".equals(paymentStatus) && (temCodigo || pixSendoGerado)) {
            // Pix pedindo Pix: devolve o QR que já existe — ou confere se ele já chegou, nunca cria outro. Pix
            // aberto pedindo cartão: cancela o Pix antes de cobrar, senão o cliente pode pagar os dois (spec de
            // 11/10/2026, regra 5).
            if (!"card".equals(method)) {
                if (pixSendoGerado) conferir(orderId, payment);
                return detail(orderId);
            }
            pixAbertoParaCartao = true;
        }
        if (!allowDirectOnlineCharges) {
            throw new ApiException(409, "Novas cobranças online exigem recebimento direto pelo restaurante");
        }
        // Cobrança já criada e ainda viva, sem QR nem link (provedor não devolveu): devolve o que está
        // guardado, em vez de cobrar de novo. Recusada, expirada ou cancelada abre uma nova tentativa
        // (revisão de 08/10/2026: antes o "Tente outro cartão" da tela nunca cobrava de novo).
        String previousCharge = (String) payment.get("external_id");
        String previousKey = (String) payment.get("idempotency_key");
        // A recusa (402) pode vir sem o id da order: a chave usada basta para abrir a nova tentativa.
        // Pix aberto trocado por cartão: o Pix será encerrado adiante e a cobrança do cartão é uma nova tentativa.
        boolean retry = pixAbertoParaCartao || RETRYABLE.contains(paymentStatus) && (previousCharge != null || previousKey != null);
        if (previousCharge != null && !retry) return detail(orderId);

        long due = ((Number) payment.get("amount_due_cents")).longValue();
        String payerEmail = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, ((Number) order.get("customer_id")).longValue());
        String payerFirstName = primeiroNome(jdbc.queryForObject("SELECT name FROM users WHERE id = ?", String.class, ((Number) order.get("customer_id")).longValue()));
        if (!emailValido(payerEmail)) {
            throw new ApiException(400, "O Mercado Pago recusa o email do cliente para cobrança online (endereço de demonstração ou inválido): "
                + (payerEmail == null || payerEmail.isBlank() ? "sem email cadastrado" : payerEmail));
        }
        // A nova tentativa deriva a chave da cobrança que falhou: clique duplo na mesma tentativa continua
        // idempotente no provedor, e cada falha nova abre uma chave nova.
        String retrySuffix = previousCharge != null ? previousCharge : previousKey == null ? null : "k" + Integer.toHexString(previousKey.hashCode());
        String idempotencyKey = "order-" + orderId + "-" + payment.get("id") + (retry ? "-retry-" + retrySuffix : "");

        if ("card".equals(method)) {
            if (intent.cardToken() == null || intent.cardToken().isBlank()) {
                throw new ApiException(400, "Pagamento com cartão exige o token do cartão — o formulário do checkout gera esse token no navegador");
            }
            if (intent.docType() == null || intent.docNumber() == null || intent.docNumber().isBlank()) {
                throw new ApiException(400, "Pagamento com cartão exige o CPF (ou CNPJ) do titular");
            }
        }

        // Só aqui, depois de todas as validações: cancelar o Pix no provedor não se desfaz com o rollback.
        if (pixAbertoParaCartao && "paid".equals(trocarPixPorCartao(orderId, payment))) {
            return detail(orderId);
        }
        MerchantCredentials credentials = accounts.credentialsFor(restaurantId)
            .orElseThrow(() -> new ApiException(409, "Esta loja não recebe pagamento online: o Mercado Pago dela não está conectado"));
        PaymentGateway gateway = gateways.resolve(provider);
        PaymentGateway.Charge charge = gateway.create(credentials, new PaymentGateway.ChargeRequest(
            orderId, due, method, "Pedido #" + orderId, payerEmail, idempotencyKey,
            intent.cardToken(), intent.installments(), intent.docType(), intent.docNumber(),
            intent.paymentMethodId(), payerFirstName));

        String status = charge.status() == null || !STATUSES.contains(charge.status()) ? "pending" : charge.status();
        // Cartão pode voltar aprovado na própria cobrança. Aí o webhook que chega depois encontra "pago" e
        // não faz nada — então a conferência de valor e o confirmed_at do webhook têm de acontecer aqui.
        String note = null;
        if ("paid".equals(status) && charge.amountCents() != due) {
            refundAmountMismatch(gateway, credentials, charge, due);
            status = "rejected";
            note = mismatchNote(charge.amountCents(), due);
        }
        jdbc.update("UPDATE order_payments SET provider = ?, method = ?, external_id = COALESCE(?, external_id), idempotency_key = ?, status = ?, raw_status = ?,"
                + " qr_code = ?, qr_code_base64 = ?, ticket_url = ?, expires_at = ?, note = ?,"
                + " confirmed_at = IF(? = 'paid', NOW(), confirmed_at), payment_account_id = ?, provider_user_id = ?, challenge_url = ? WHERE order_id = ?",
            gateway.provider(), method, charge.externalId(), idempotencyKey, status, charge.rawStatus(),
            charge.qrCode(), charge.qrCodeBase64(), charge.ticketUrl(),
            charge.expiresAt() == null ? null : Timestamp.from(charge.expiresAt()), note, status,
            credentials.accountId(), credentials.providerUserId(), "pending".equals(status) ? charge.challengeUrl() : null, orderId);
        return detail(orderId);
    }

    @Transactional
    public Map<String, Object> handleWebhook(String provider, String paymentId, String providerUserId) {
        // Sem conta conhecida não há token para consultar: a notificação não é de uma loja nossa.
        if (providerUserId == null) return Map.of("ok", true, "ignored", true);
        List<MerchantCredentials> sellers = accounts.credentialsForProviderUser(providerUserId);
        if (sellers.isEmpty()) {
            // Pix pago depois de a loja desconectar: o Feastly não tem mais token para consultar a cobrança.
            log.warn("Webhook do Mercado Pago ignorado: conta {} sem loja conectada (loja desconectou ou trocou de conta?) — conferir no painel do Mercado Pago", providerUserId);
            return Map.of("ok", true, "ignored", true);
        }
        PaymentGateway gateway = gateways.resolve(provider);
        PaymentGateway.Charge charge;
        try {
            charge = gateway.fetch(sellers.getFirst(), paymentId);
        } catch (ApiException naoEncontrado) {
            // Notificação sobre algo que não é nosso — o próprio painel do Mercado Pago testa o webhook
            // com um pedido fictício ("123456"). Responder erro faria o provedor reenviar para sempre e
            // marcaria a integração como quebrada na tela dele: aqui a resposta certa é 200, ignorando.
            if (naoEncontrado.status() == 404) return Map.of("ok", true, "ignored", true);
            throw naoEncontrado;
        }
        if (charge.externalReference() == null) return Map.of("ok", true, "ignored", true);
        long orderId;
        try { orderId = Long.parseLong(charge.externalReference()); } catch (NumberFormatException error) { return Map.of("ok", true, "ignored", true); }

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT p.status, p.amount_due_cents, p.external_id, o.restaurant_id, o.status AS order_status FROM order_payments p JOIN orders o ON o.id = p.order_id WHERE p.order_id = ? FOR UPDATE", orderId);
        if (rows.isEmpty()) return Map.of("ok", true, "ignored", true);
        Map<String, Object> row = rows.getFirst();
        long restaurantId = ((Number) row.get("restaurant_id")).longValue();
        // Uma conta só mexe nos pedidos das lojas que ela atende.
        if (sellers.stream().noneMatch(seller -> seller.restaurantId() == restaurantId)) {
            log.warn("Webhook do Mercado Pago ignorado: conta {} não atende a loja {} do pedido #{}", providerUserId, restaurantId, orderId);
            return Map.of("ok", true, "ignored", true);
        }
        // Depois de uma nova tentativa, o aviso atrasado de uma cobrança anterior não mexe na atual. Se essa
        // cobrança anterior aparece PAGA, o cliente pagou duas vezes: devolve a anterior na hora, pela conta
        // que recebeu (spec de 11/10/2026, regra 7). Falha no estorno sobe: o provedor reenvia o aviso.
        Object currentCharge = row.get("external_id");
        if (currentCharge != null && charge.externalId() != null && !currentCharge.equals(charge.externalId())) {
            if (!"paid".equals(charge.status())) return Map.of("ok", true, "ignored", true);
            gateways.resolve(provider).refund(sellers.getFirst(), charge.externalId(), "refund-dup-" + charge.externalId());
            log.warn("Pedido #{}: cobrança anterior {} foi paga depois da atual {} e foi estornada automaticamente",
                orderId, charge.externalId(), currentCharge);
            return Map.of("ok", true, "orderId", orderId, "refundedDuplicate", charge.externalId());
        }
        String current = (String) row.get("status");
        if ("refunded".equals(current)) return Map.of("ok", true, "already", current);
        if ("paid".equals(current)) {
            // Pago só muda por estorno feito no próprio provedor (painel do Mercado Pago). O estorno feito
            // pelo admin já marca `refunded` antes, então a notificação dele cai no "already" acima.
            if (!"refunded".equals(charge.status())) return Map.of("ok", true, "already", current);
            jdbc.update("UPDATE order_payments SET status = 'refunded', raw_status = ?, note = ?, refunded_at = NOW() WHERE order_id = ? AND status = 'paid'",
                charge.rawStatus(), "Estornado no Mercado Pago", orderId);
            orderPayments.reverseOrderValues(orderId);
            return Map.of("ok", true, "orderId", orderId, "status", "refunded");
        }

        // Só "pago" muda um pagamento que já saiu de pendente: um "pending" atrasado não reabre o que foi
        // cancelado (pedido morto), recusado ou expirado.
        if (!"paid".equals(charge.status()) && !"pending".equals(current)) return Map.of("ok", true, "already", current);
        long due = ((Number) row.get("amount_due_cents")).longValue();
        String next = charge.status();
        String note = null;
        if ("paid".equals(next) && charge.amountCents() != due) {
            refundAmountMismatch(gateway, sellers.getFirst(), charge, due);
            next = "rejected";
            note = mismatchNote(charge.amountCents(), due);
        }
        jdbc.update("UPDATE order_payments SET status = ?, raw_status = ?, external_id = ?, note = ?, confirmed_at = IF(? = 'paid', NOW(), confirmed_at),"
                + " challenge_url = IF(? = 'pending', COALESCE(?, challenge_url), NULL),"
                + " qr_code = COALESCE(?, qr_code), qr_code_base64 = COALESCE(?, qr_code_base64),"
                + " ticket_url = COALESCE(?, ticket_url), expires_at = COALESCE(?, expires_at) WHERE order_id = ?",
            next, charge.rawStatus(), charge.externalId(), note, next, next, charge.challengeUrl(),
            charge.qrCode(), charge.qrCodeBase64(), charge.ticketUrl(),
            charge.expiresAt() == null ? null : Timestamp.from(charge.expiresAt()), orderId);
        // Pagamento aprovado depois de o pedido morrer (Pix pago após cancelar, recusar ou expirar): registra
        // como pago e devolve na mesma transação. Se o estorno falhar, a exceção desfaz tudo e o webhook
        // responde erro (não-2xx) — o Mercado Pago reenvia e tentamos de novo.
        if ("paid".equals(next) && row.get("order_status") instanceof String orderStatus && DEAD_ORDER.contains(orderStatus)) {
            try {
                orderPayments.refundIfPaidOnline(null, orderId, "Estorno automático: pagamento aprovado após o cancelamento do pedido");
            } catch (RuntimeException e) {
                log.error("Pedido #{} foi pago depois de cancelado e o estorno automático falhou ({}) — estornar manualmente pelo painel do Mercado Pago da loja", orderId, e.getMessage());
                throw e;
            }
        }
        return Map.of("ok", true, "orderId", orderId, "status", next);
    }

    /**
     * Confere na hora a cobrança pendente do cliente (spec de 14/10/2026, regra 7): a página do banco avisou
     * que o desafio terminou, e o cliente não precisa esperar o webhook. Sem cobrança pendente, ou com falha
     * no provedor, devolve o que está gravado — a atualização da página e o webhook continuam valendo.
     */
    @Transactional
    public Map<String, Object> refresh(User actor, long orderId) {
        Map<String, Object> row = pagamentoDoCliente(actor, orderId);
        if ("pending".equals(row.get("status")) && "placed".equals(row.get("order_status"))) conferir(orderId, row);
        return detail(orderId);
    }

    /**
     * Consulta no provedor a cobrança pendente de {@code row} e grava o que mudou (status e, no Pix, o QR que
     * chegou depois). Sem cobrança, sem conta ou com falha no provedor, não muda nada: a atualização da página
     * e o webhook continuam valendo.
     */
    private void conferir(long orderId, Map<String, Object> row) {
        if (!(row.get("external_id") instanceof String charge) || row.get("payment_account_id") == null) return;
        MerchantCredentials credentials = accounts.credentialsForAccount(((Number) row.get("payment_account_id")).longValue()).orElse(null);
        if (credentials == null) return;
        PaymentGateway gateway = gateways.resolve((String) row.get("provider"));
        PaymentGateway.Charge atual;
        try {
            atual = gateway.fetch(credentials, charge);
        } catch (RuntimeException falha) {
            log.warn("Pedido #{}: a cobrança {} não pôde ser conferida ({})", orderId, charge, falha.getMessage());
            return;
        }
        if (atual != null) gravarResultado(orderId, ((Number) row.get("amount_due_cents")).longValue(), atual, gateway, credentials);
    }

    /**
     * O cliente desiste da verificação do banco: tenta cancelar a order no provedor e libera uma nova
     * cobrança, de cartão ou Pix. Se o cancelamento falhar ou vier ainda pendente (a chave de idempotência é
     * fixa e o provedor pode repetir uma resposta antiga), confere a cobrança antes de decidir: pago ou
     * recusado pelo banco é gravado (nada foi cobrado na recusa; a tela volta ao formulário com o motivo);
     * cancelado ou expirado libera a nova cobrança.
     * <p>
     * Sem confirmação do provedor — durante o 3DS o Mercado Pago recusa o cancelamento com HTTP 422 (#60 no
     * staging, 14/10/2026) — a cobrança é dada como abandonada e a nova cobrança é liberada mesmo assim (spec
     * de 14/10/2026, desistência sem cancelamento). O {@code external_id} fica o da abandonada: se ela for
     * paga depois de outra cobrança, o webhook a estorna como anterior; se for paga sem outra, o pedido fica
     * pago. Só a conta da loja sem credencial ainda é 409: sem token, nem esse estorno seria possível.
     */
    @Transactional
    public Map<String, Object> abandonChallenge(User actor, long orderId) {
        Map<String, Object> row = pagamentoDoCliente(actor, orderId);
        if (!"pending".equals(row.get("status")) || !"card".equals(row.get("method")) || row.get("challenge_url") == null
            || !(row.get("external_id") instanceof String charge) || row.get("payment_account_id") == null) {
            throw new ApiException(409, "Não há verificação do banco em andamento.");
        }
        MerchantCredentials credentials = accounts.credentialsForAccount(((Number) row.get("payment_account_id")).longValue())
            .orElseThrow(() -> new ApiException(409, "Não foi possível cancelar a verificação. Conclua na página do banco ou fale com a loja."));
        PaymentGateway gateway = gateways.resolve((String) row.get("provider"));
        PaymentGateway.Charge resposta;
        String motivo = null;
        try {
            resposta = gateway.cancel(credentials, charge, "cancel-" + charge);
        } catch (RuntimeException falha) {
            // A order paga não se cancela: confere antes de desistir, para não perder um pagamento que entrou.
            log.warn("Pedido #{}: a cobrança {} não foi cancelada na desistência do 3DS ({})", orderId, charge, falha.getMessage());
            motivo = falha.getMessage();
            resposta = consultarSemFalhar(gateway, credentials, charge, orderId);
        }
        if (resposta != null && "pending".equals(resposta.status())) {
            resposta = consultarSemFalhar(gateway, credentials, charge, orderId);
        }
        if (resposta != null && ("cancelled".equals(resposta.status()) || "expired".equals(resposta.status()))) {
            jdbc.update("UPDATE order_payments SET status = 'cancelled', raw_status = 'cancelled', challenge_url = NULL WHERE order_id = ? AND status = 'pending'",
                orderId);
            return detail(orderId);
        }
        if (resposta != null && ("paid".equals(resposta.status()) || "rejected".equals(resposta.status()))) {
            gravarResultado(orderId, ((Number) row.get("amount_due_cents")).longValue(), resposta, gateway, credentials);
            return detail(orderId);
        }
        if (motivo == null) motivo = resposta == null ? "cobrança não pôde ser consultada" : "cobrança ainda " + resposta.rawStatus();
        log.warn("Pedido #{}: desistência do 3DS sem cancelamento no provedor; cobrança {} dada como abandonada ({})", orderId, charge, motivo);
        String nota = "Desistência da verificação; cobrança não cancelada no Mercado Pago: " + motivo;
        jdbc.update("UPDATE order_payments SET status = 'cancelled', raw_status = 'abandoned', challenge_url = NULL, note = ?"
                + " WHERE order_id = ? AND status = 'pending'",
            nota.length() > 255 ? nota.substring(0, 255) : nota, orderId);
        return detail(orderId);
    }

    private PaymentGateway.Charge consultarSemFalhar(PaymentGateway gateway, MerchantCredentials credentials, String charge, long orderId) {
        try {
            return gateway.fetch(credentials, charge);
        } catch (RuntimeException falha) {
            log.warn("Pedido #{}: a cobrança {} não pôde ser consultada na desistência do 3DS ({})", orderId, charge, falha.getMessage());
            return null;
        }
    }

    /** Pagamento do pedido, travado para atualização. Só o cliente dono do pedido: os outros recebem 404. */
    private Map<String, Object> pagamentoDoCliente(User actor, long orderId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT p.status, p.method, p.provider, p.external_id, p.payment_account_id, p.amount_due_cents, p.challenge_url,"
                + " o.customer_id, o.status AS order_status FROM order_payments p JOIN orders o ON o.id = p.order_id"
                + " WHERE p.order_id = ? FOR UPDATE", orderId);
        if (rows.isEmpty() || !(rows.getFirst().get("customer_id") instanceof Number dono) || dono.longValue() != actor.id()) {
            throw new ApiException(404, "Pedido não encontrado");
        }
        return rows.getFirst();
    }

    /** Grava o que o provedor disse de uma cobrança ainda pendente, com a mesma conferência de valor do webhook. */
    private void gravarResultado(long orderId, long due, PaymentGateway.Charge charge, PaymentGateway gateway, MerchantCredentials credentials) {
        String next = charge.status() == null || !STATUSES.contains(charge.status()) ? "pending" : charge.status();
        String note = null;
        if ("paid".equals(next) && charge.amountCents() != due) {
            refundAmountMismatch(gateway, credentials, charge, due);
            next = "rejected";
            note = mismatchNote(charge.amountCents(), due);
        }
        // O QR do Pix pode chegar depois da criação (criação assíncrona do Mercado Pago, spec de 14/10/2026
        // "Pix sem QR", regra 4). COALESCE: uma resposta sem QR não apaga o que já foi gravado.
        jdbc.update("UPDATE order_payments SET status = ?, raw_status = ?, note = COALESCE(?, note), confirmed_at = IF(? = 'paid', NOW(), confirmed_at),"
                + " challenge_url = IF(? = 'pending', COALESCE(?, challenge_url), NULL),"
                + " qr_code = COALESCE(?, qr_code), qr_code_base64 = COALESCE(?, qr_code_base64),"
                + " ticket_url = COALESCE(?, ticket_url), expires_at = COALESCE(?, expires_at)"
                + " WHERE order_id = ? AND status = 'pending'",
            next, charge.rawStatus(), note, next, next, charge.challengeUrl(),
            charge.qrCode(), charge.qrCodeBase64(), charge.ticketUrl(),
            charge.expiresAt() == null ? null : Timestamp.from(charge.expiresAt()), orderId);
    }

    /** Nunca deixa dinheiro retido: cobrança paga com valor diferente do pedido é estornada na hora. */
    private void refundAmountMismatch(PaymentGateway gateway, MerchantCredentials credentials, PaymentGateway.Charge charge, long due) {
        String externalId = charge.externalId();
        if (externalId == null || externalId.isBlank()) {
            throw new ApiException(502, "Cobrança paga sem identificador no provedor: reconciliação manual necessária");
        }
        gateway.refund(credentials, externalId, "refund-mismatch-" + externalId);
        log.warn("Cobrança {} paga com valor divergente ({} vs pedido {}); estornada", externalId, charge.amountCents(), due);
    }

    private static String mismatchNote(long paid, long due) {
        return "Valor divergente: provedor " + paid + " vs pedido " + due + "; cobrança estornada";
    }

    /**
     * Encerra o Pix em aberto antes da cobrança no cartão. Consulta primeiro: se o cliente acabou de pagar o
     * Pix, grava o pagamento e não cobra o cartão. Se o provedor não cancelar, não cobra nada.
     * @return "paid" quando o Pix já estava pago; "cancelled" quando foi cancelado.
     */
    private String trocarPixPorCartao(long orderId, Map<String, Object> payment) {
        String pix = (String) payment.get("external_id");
        String mensagem = "Não foi possível cancelar o Pix gerado; tente de novo em instantes";
        // O Pix só se cancela pela conta que o criou (a loja pode ter trocado de conta desde então).
        Object contaDoPix = payment.get("payment_account_id");
        MerchantCredentials credentials = contaDoPix == null ? null
            : accounts.credentialsForAccount(((Number) contaDoPix).longValue()).orElse(null);
        if (credentials == null) {
            log.warn("Pedido #{}: sem credenciais da conta que gerou o Pix {} na troca para cartão", orderId, pix);
            throw new ApiException(409, mensagem);
        }
        PaymentGateway gateway = gateways.resolve((String) payment.get("provider"));
        PaymentGateway.Charge atual;
        try {
            atual = gateway.fetch(credentials, pix);
        } catch (RuntimeException falha) {
            log.warn("Pedido #{}: o Pix {} não pôde ser consultado na troca para cartão ({})", orderId, pix, falha.getMessage());
            throw new ApiException(409, mensagem);
        }
        if (atual == null) {
            log.warn("Pedido #{}: o Pix {} não pôde ser consultado na troca para cartão", orderId, pix);
            throw new ApiException(409, mensagem);
        }
        long due = ((Number) payment.get("amount_due_cents")).longValue();
        if ("cancelled".equals(atual.status()) || "expired".equals(atual.status())) {
            // Pix já morto no provedor: não há o que cancelar, o cartão pode ser cobrado.
            jdbc.update("UPDATE order_payments SET status = 'cancelled', raw_status = 'cancelled' WHERE order_id = ? AND status = 'pending'", orderId);
            return "cancelled";
        }
        if ("paid".equals(atual.status()) && atual.amountCents() == due) {
            jdbc.update("UPDATE order_payments SET status = 'paid', raw_status = ?, confirmed_at = NOW() WHERE order_id = ? AND status = 'pending'",
                atual.rawStatus(), orderId);
            return "paid";
        }
        if ("paid".equals(atual.status()) && atual.amountCents() != due) {
            refundAmountMismatch(gateway, credentials, atual, due);
            jdbc.update("UPDATE order_payments SET status = 'rejected', raw_status = 'amount_mismatch', note = ? WHERE order_id = ? AND status = 'pending'",
                mismatchNote(atual.amountCents(), due), orderId);
            return "paid";
        }
        // O cliente nunca viu o código deste Pix, então não tem como tê-lo pago: se o provedor não cancelar
        // (o #99 de 23/10 ficou em processing sem QR e o Mercado Pago respondeu cannot_cancel_order), o Pix é
        // dado como abandonado e o cartão é cobrado, como na desistência do 3DS. Se ele for pago mesmo assim,
        // o webhook o estorna como cobrança anterior.
        boolean semCodigo = payment.get("qr_code") == null && payment.get("ticket_url") == null;
        PaymentGateway.Charge cancelada;
        try {
            cancelada = gateway.cancel(credentials, pix, "cancel-" + pix);
        } catch (RuntimeException falha) {
            log.warn("Pedido #{}: o Pix {} não foi cancelado na troca para cartão ({})", orderId, pix, falha.getMessage());
            if (semCodigo) return abandonarPixSemCodigo(orderId, pix, falha.getMessage());
            throw new ApiException(409, mensagem);
        }
        // O provedor respondeu sem erro mas o Pix segue vivo: cobrar o cartão agora permitiria pagar os dois.
        if (cancelada == null || !("cancelled".equals(cancelada.status()) || "expired".equals(cancelada.status()))) {
            String situacao = cancelada == null ? "sem resposta" : cancelada.status() + "/" + cancelada.rawStatus();
            log.warn("Pedido #{}: o Pix {} continua {} após o pedido de cancelamento na troca para cartão", orderId, pix, situacao);
            if (semCodigo) return abandonarPixSemCodigo(orderId, pix, "Pix ainda " + situacao);
            throw new ApiException(409, mensagem);
        }
        jdbc.update("UPDATE order_payments SET status = 'cancelled', raw_status = 'cancelled' WHERE order_id = ? AND status = 'pending'", orderId);
        return "cancelled";
    }

    private String abandonarPixSemCodigo(long orderId, String pix, String motivo) {
        log.warn("Pedido #{}: Pix {} sem código e sem cancelamento no provedor dado como abandonado na troca para cartão ({})", orderId, pix, motivo);
        String nota = "Troca para cartão; Pix sem código não cancelado no Mercado Pago: " + motivo;
        jdbc.update("UPDATE order_payments SET status = 'cancelled', raw_status = 'abandoned', note = ? WHERE order_id = ? AND status = 'pending'",
            nota.length() > 255 ? nota.substring(0, 255) : nota, orderId);
        return "cancelled";
    }

    /**
     * O Mercado Pago recusa o email do pagador quando o domínio não é entregável — o caso concreto do
     * dado de demonstração: {@code cliente@demo.local} voltou "payer.email must be a valid email".
     * Barrar antes evita um 502 sem explicação na tela do cliente.
     */
    /** Primeiro nome do pagador — o Mercado Pago usa esse campo nos resultados predefinidos de teste. */
    public static String primeiroNome(String nome) {
        if (nome == null) return null;
        String limpo = nome.trim();
        if (limpo.isEmpty()) return null;
        int espaco = limpo.indexOf(' ');
        return espaco > 0 ? limpo.substring(0, espaco) : limpo;
    }

    public static boolean emailValido(String email) {
        if (email == null || email.isBlank()) return false;
        String[] partes = email.trim().split("@", -1);
        if (partes.length != 2 || partes[0].isBlank() || partes[1].isBlank()) return false;
        String dominio = partes[1].toLowerCase(java.util.Locale.ROOT);
        if (!dominio.contains(".") || dominio.startsWith(".") || dominio.endsWith(".")) return false;
        String tld = dominio.substring(dominio.lastIndexOf('.') + 1);
        return !TLDS_RESERVADOS.contains(tld);
    }

    public Map<String, Object> detail(long orderId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id, order_id, modality, provider, method, status, raw_status, amount_due_cents, amount_received_cents, change_cents, qr_code, qr_code_base64, ticket_url, external_id, expires_at, note, confirmed_at, "
                + PaymentDisplay.PAY_DEADLINE_COLUMN + " FROM order_payments WHERE order_id = ?", orderId);
        if (rows.isEmpty()) return null;
        Map<String, Object> value = new LinkedHashMap<>(rows.getFirst());
        // Só o cliente chega aqui (cobrança, conferência, desistência): a nota interna — texto do provedor,
        // valor divergente — é para a loja e o admin, que a leem no detalhe do pedido.
        value.remove("note");
        value.remove("qr_code_base64");
        value.put("has_qr_image", rows.getFirst().get("qr_code_base64") != null);
        Map<String, Object> image = new LinkedHashMap<>();
        image.put("id", value.get("id"));
        image.put("qr_code", value.get("qr_code"));
        image.put("qr_code_base64", rows.getFirst().get("qr_code_base64"));
        image.put("ticket_url", value.get("ticket_url"));
        value.put("image", image);
        value.put("rejection_message", "rejected".equals(value.get("status")) ? PaymentDisplay.rejectionMessage((String) value.get("raw_status")) : null);
        return value;
    }
}

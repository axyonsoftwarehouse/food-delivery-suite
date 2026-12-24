package com.foodie.api.orders;

import com.foodie.api.ApiException;
import com.foodie.api.admin.AdminAuditService;
import com.foodie.api.admin.AdminPermissionService;
import com.foodie.api.admin.AdminPermissions;
import com.foodie.api.admin.ReportPeriod;
import com.foodie.api.permissions.PermissionService;
import com.foodie.api.permissions.Permissions;
import com.foodie.api.support.SupportActionService;
import com.foodie.api.auth.AuthService;
import com.foodie.api.auth.User;
import com.foodie.api.payments.OnlinePaymentService;
import com.foodie.api.payments.PaymentGatewayRegistry;
import com.foodie.api.payments.accounts.PaymentAccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {
    private final AuthService auth;
    private final PaymentService payments;
    private final OnlinePaymentService online;
    private final PaymentGatewayRegistry gateways;
    private final PaymentAccountService accounts;
    private final PermissionService permissions;
    private final AdminPermissionService adminPermissions;
    private final SupportActionService support;
    private final AdminAuditService audit;

    public PaymentController(AuthService auth, PaymentService payments, OnlinePaymentService online, PaymentGatewayRegistry gateways, PaymentAccountService accounts,
                             PermissionService permissions, AdminPermissionService adminPermissions, SupportActionService support, AdminAuditService audit) {
        this.permissions = permissions;
        this.adminPermissions = adminPermissions;
        this.support = support;
        this.audit = audit;
        this.auth = auth;
        this.payments = payments;
        this.online = online;
        this.gateways = gateways;
        this.accounts = accounts;
    }

    @PostMapping("/orders/{id}/payment/online")
    public Map<String, Object> startOnline(@CookieValue(value = "foodie_session", required = false) String token,
                                           @PathVariable @Positive long id,
                                           @Valid @RequestBody OnlineRequest body) {
        User actor = auth.requireUser(token, "customer", "admin");
        adminPermissions.requireIfAdmin(actor, AdminPermissions.ORDERS_MANAGE);
        return online.startIntent(actor, id, new OnlinePaymentService.Intent(
            body.method(), body.provider(), body.cardToken(), body.installments(), body.docType(), body.docNumber(), body.paymentMethodId()));
    }

    /** A página do banco (3DS) avisou que terminou: confere na hora, sem esperar o webhook (spec de 14/10/2026). */
    @PostMapping("/orders/{id}/payment/online/refresh")
    public Map<String, Object> refreshOnline(@CookieValue(value = "foodie_session", required = false) String token,
                                             @PathVariable @Positive long id) {
        return online.refresh(auth.requireUser(token, "customer"), id);
    }

    /** O cliente desiste da verificação do banco (3DS) e volta para Cartão ou Pix (spec de 14/10/2026). */
    @PostMapping("/orders/{id}/payment/online/abandon")
    public Map<String, Object> abandonChallenge(@CookieValue(value = "foodie_session", required = false) String token,
                                                @PathVariable @Positive long id) {
        return online.abandonChallenge(auth.requireUser(token, "customer"), id);
    }

    /** O que o checkout precisa para a loja do carrinho: a public key DELA (não é segredo) e se cobra online. */
    @GetMapping("/payments/public-config")
    public Map<String, Object> publicConfig(@CookieValue(value = "foodie_session", required = false) String token,
                                            @RequestParam(required = false) Long restaurantId) {
        auth.requireUser(token);
        String publicKey = restaurantId == null ? "" : accounts.publicKeyFor(restaurantId).orElse("");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("provider", gateways.defaultProvider());
        result.put("publicKey", publicKey);
        result.put("cardTransparent", !publicKey.isBlank());
        // Sem conta conectada a loja não recebe online: não oferecer "pagar agora" (a cobrança daria 409).
        result.put("onlineCharges", online.directChargesAllowed() && !publicKey.isBlank());
        return result;
    }

    @GetMapping("/payments/providers")
    public Map<String, Object> providers(@CookieValue(value = "foodie_session", required = false) String token) {
        auth.requireUser(token);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("default", gateways.defaultProvider());
        result.put("providers", gateways.providers());
        return result;
    }

    @PatchMapping("/orders/{id}/payment")
    public Map<String, Object> confirm(@CookieValue(value = "foodie_session", required = false) String token,
                                       @PathVariable @Positive long id,
                                       @Valid @RequestBody ConfirmRequest body) {
        User actor = auth.requireUser(token, "courier", "admin", "restaurant", "kitchen");
        adminPermissions.requireIfAdmin(actor, AdminPermissions.ORDERS_MANAGE);
        if ("restaurant".equals(actor.role()) || "kitchen".equals(actor.role())) permissions.require(actor, Permissions.PAYMENTS_MANAGE);
        return payments.confirm(actor, id, body.amountReceivedCents(), body.note());
    }

    /**
     * Estorno do pagamento. A loja estorna os próprios pedidos (decisão de 05/10/2026: os valores são
     * dela); o admin só como suporte — em nome da loja, com motivo, trilha e aviso.
     */
    @PostMapping("/orders/{id}/payment/refund")
    public Map<String, Object> refund(@CookieValue(value = "foodie_session", required = false) String token,
                                      @PathVariable @Positive long id,
                                      @Valid @RequestBody RefundRequest body) {
        User actor = auth.requireUser(token, "restaurant", "admin");
        if ("restaurant".equals(actor.role())) {
            permissions.require(actor, Permissions.PAYMENTS_MANAGE);
            Map<String, Object> result = payments.refund(actor, id, body.note());
            audit.record(actor, "order.refund", "order", id, "Pedido #" + id + " estornado pela loja");
            return result;
        }
        adminPermissions.require(actor, AdminPermissions.SUPPORT_ACT);
        String reason = SupportActionService.normalizeReason(body.note());
        return support.act(actor, payments.restaurantOf(id), "order.refund", "order", id, "Pedido #" + id + " estornado", reason,
            () -> payments.refund(actor, id, reason));
    }

    @GetMapping("/admin/payments")
    public Map<String, Object> reconciliation(@CookieValue(value = "foodie_session", required = false) String token,
                                              @RequestParam(required = false) String from,
                                              @RequestParam(required = false) String to) {
        adminPermissions.require(auth.requireUser(token, "admin"), AdminPermissions.FINANCE_VIEW);
        String end = parseDate(to == null || to.isBlank() ? LocalDate.now(ReportPeriod.PLATFORM_ZONE).toString() : to);
        String start = parseDate(from == null || from.isBlank() ? end : from);
        if (start.compareTo(end) > 0) throw new ApiException(400, "Período inválido");
        return payments.reconciliation(start, end);
    }

    private static String parseDate(String value) {
        try { return LocalDate.parse(value).toString(); }
        catch (DateTimeParseException error) { throw new ApiException(400, "Data inválida (use AAAA-MM-DD)"); }
    }

    public record ConfirmRequest(@NotNull @Min(0) @Max(100_000_000) Long amountReceivedCents, @Size(max = 255) String note) {}
    public record RefundRequest(@Size(max = 255) String note) {}
    public record OnlineRequest(@NotBlank @Pattern(regexp = "pix|card") String method, @Size(max = 40) String provider,
                                @Size(max = 255) String cardToken, @Min(1) @Max(24) Integer installments,
                                @Pattern(regexp = "CPF|CNPJ") String docType, @Size(max = 20) String docNumber,
                                @Size(max = 40) String paymentMethodId) {}
}

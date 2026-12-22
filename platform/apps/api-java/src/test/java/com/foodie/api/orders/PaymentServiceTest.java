package com.foodie.api.orders;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.foodie.api.ApiException;
import com.foodie.api.auth.User;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;

class PaymentServiceTest {
    private final JdbcTemplate jdbc = Mockito.mock(JdbcTemplate.class);
    private final com.foodie.api.finance.LedgerService ledger = Mockito.mock(com.foodie.api.finance.LedgerService.class);
    private final com.foodie.api.rewards.RewardsService rewards = Mockito.mock(com.foodie.api.rewards.RewardsService.class);
    private final com.foodie.api.payments.PaymentGatewayRegistry gateways = Mockito.mock(com.foodie.api.payments.PaymentGatewayRegistry.class);
    private final com.foodie.api.payments.PaymentGateway gateway = Mockito.mock(com.foodie.api.payments.PaymentGateway.class);
    private final com.foodie.api.payments.accounts.PaymentAccountService accounts = Mockito.mock(com.foodie.api.payments.accounts.PaymentAccountService.class);
    private final PaymentService service = new PaymentService(jdbc, ledger, rewards, gateways, accounts, false);
    private final PaymentService withOnline = new PaymentService(jdbc, ledger, rewards, gateways, accounts, true);
    private final User admin = new User(1, "Admin", "admin@demo.local", "admin", null);
    private final User courier = new User(5, "Entregador", "entregador@demo.local", "courier", null);

    private final User owner = new User(5, "Dona", "dona@cantina.com.br", "restaurant", 3L);

    private Map<String, Object> linhaComDesafio() {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("id", 11L); row.put("modality", "online"); row.put("method", "card"); row.put("status", "pending");
        row.put("raw_status", "pending_challenge"); row.put("challenge_url", "https://acs.banco.exemplo/desafio/abc");
        return row;
    }

    @Test
    void customerSeesTheBankChallengeWhileItIsOpen() {
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.contains("AS pay_deadline"), any(Object[].class))).thenReturn(List.of(linhaComDesafio()));

        assertEquals("https://acs.banco.exemplo/desafio/abc", service.detail(1, true).get("challenge_url"));
    }

    @Test
    void storeAndAdminDoNotSeeTheBankChallenge() {
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.contains("AS pay_deadline"), any(Object[].class))).thenReturn(List.of(linhaComDesafio()));

        assertFalse(service.detail(1, false).containsKey("challenge_url"));
        assertFalse(service.detail(1).containsKey("challenge_url"));
    }

    @Test
    void onlyStoreAndAdminSeeTheInternalNote() {
        Map<String, Object> row = linhaComDesafio();
        row.put("note", "Valor divergente: provedor 900 vs pedido 1000");
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.contains("AS pay_deadline"), any(Object[].class))).thenAnswer(i -> List.of(new java.util.HashMap<>(row)));

        assertFalse(service.detail(1, true).containsKey("note"));
        assertEquals("Valor divergente: provedor 900 vs pedido 1000", service.detail(1, false).get("note"));
    }

    @Test
    void finishedPaymentDoesNotShowTheChallenge() {
        Map<String, Object> row = linhaComDesafio();
        row.put("status", "rejected");
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.contains("AS pay_deadline"), any(Object[].class))).thenReturn(List.of(row));

        assertFalse(service.detail(1, true).containsKey("challenge_url"));
    }

    @Test
    void storeRefundsItsOwnOrder() {
        storedPayment("paid", "cash", 1000, 5L);
        when(jdbc.queryForList(eq("SELECT restaurant_id FROM orders WHERE id = ?"), eq(Long.class), eq(1L))).thenReturn(List.of(3L));
        when(jdbc.queryForList(eq("SELECT status FROM orders WHERE id = ?"), eq(String.class), eq(1L))).thenReturn(List.of("delivered"));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        assertEquals("refunded", service.refund(owner, 1, "cliente desistiu").get("status"));
        verify(ledger).reverseOrder(1);
        // Revisão de 08/10/2026: os pontos de fidelidade do pedido também voltam.
        verify(rewards).reverseOrder(1);
    }

    @Test
    void directRefundClosesTheOpenCustomerRequest() {
        storedPayment("paid", "cash", 1000, 5L);
        when(jdbc.queryForList(eq("SELECT restaurant_id FROM orders WHERE id = ?"), eq(Long.class), eq(1L))).thenReturn(List.of(3L));
        when(jdbc.queryForList(eq("SELECT status FROM orders WHERE id = ?"), eq(String.class), eq(1L))).thenReturn(List.of("delivered"));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        service.refund(owner, 1, "cliente desistiu");

        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("UPDATE refunds SET status = 'approved'"), eq(5L), eq("Pagamento estornado diretamente"), eq(1L));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("WHERE order_id = ? AND status = 'requested'"), eq(5L), eq("Pagamento estornado diretamente"), eq(1L));
    }

    @Test
    void storeCannotRefundAnotherStoresOrder() {
        when(jdbc.queryForList(eq("SELECT restaurant_id FROM orders WHERE id = ?"), eq(Long.class), eq(1L))).thenReturn(List.of(4L));
        assertEquals(404, assertThrows(ApiException.class, () -> service.refund(owner, 1, "x")).status());
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
    }

    @Test
    void restaurantOfMissingOrderIs404() {
        when(jdbc.queryForList(eq("SELECT restaurant_id FROM orders WHERE id = ?"), eq(Long.class), eq(9L))).thenReturn(List.of());
        assertEquals(404, assertThrows(ApiException.class, () -> service.restaurantOf(9)).status());
    }

    private void storedPayment(String status, String method, long due, Long courierId) {
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("status", status);
        row.put("method", method);
        row.put("amount_due_cents", due);
        row.put("courier_id", courierId);
        row.put("restaurant_id", 3L);
        row.put("modality", "on_delivery");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(row));
        // Estorno manual só vale depois da entrega; os testes de estorno partem de um pedido entregue.
        when(jdbc.queryForList(eq("SELECT status FROM orders WHERE id = ?"), eq(String.class), anyLong())).thenReturn(List.of("delivered"));
    }

    private void storedPayment(String status, String method, long due, Long courierId, String modality, long restaurantId) {
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("status", status);
        row.put("method", method);
        row.put("amount_due_cents", due);
        row.put("courier_id", courierId);
        row.put("restaurant_id", restaurantId);
        row.put("modality", modality);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(row));
        // Estorno manual só vale depois da entrega; os testes de estorno partem de um pedido entregue.
        when(jdbc.queryForList(eq("SELECT status FROM orders WHERE id = ?"), eq(String.class), anyLong())).thenReturn(List.of("delivered"));
    }

    @Test
    void manualRefundOnlyAfterDelivery() {
        // Roteiro de 11/10: o #52 foi estornado pela loja e continuou "Novo pedido" com "Aceitar".
        storedPayment("paid", "pix", 4190, null, "online", 3L);
        when(jdbc.queryForList(eq("SELECT restaurant_id FROM orders WHERE id = ?"), eq(Long.class), eq(1L))).thenReturn(List.of(3L));
        when(jdbc.queryForList(eq("SELECT status FROM orders WHERE id = ?"), eq(String.class), eq(1L))).thenReturn(List.of("placed"));

        ApiException erro = assertThrows(ApiException.class, () -> withOnline.refund(owner, 1, "teste"));

        assertEquals(409, erro.status());
        assertEquals("Para devolver antes da entrega, recuse ou cancele o pedido", erro.getMessage());
        verify(gateway, Mockito.never()).refund(any(), anyString(), anyString());
    }

    @Test
    void manualRefundAllowedForOrdersClosedWithoutReturn() {
        // Pedido concluído (retirada/mesa) ou com falha na entrega não tem Recusar/Cancelar: só o estorno devolve.
        for (String encerrado : List.of("completed", "failed")) {
            storedPayment("paid", "cash", 1000, 5L);
            when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
            when(jdbc.queryForList(eq("SELECT restaurant_id FROM orders WHERE id = ?"), eq(Long.class), eq(1L))).thenReturn(List.of(3L));
            when(jdbc.queryForList(eq("SELECT status FROM orders WHERE id = ?"), eq(String.class), eq(1L))).thenReturn(List.of(encerrado));

            assertEquals("refunded", withOnline.refund(owner, 1, "teste").get("status"), encerrado);
        }
    }

    @Test
    void cancellingAPendingPixAlsoCancelsItAtTheProvider() {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("modality", "online"); row.put("status", "pending"); row.put("provider", "mercadopago");
        row.put("external_id", "ORDPIX1"); row.put("payment_account_id", 9L);
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.startsWith("SELECT modality, status, provider, external_id, payment_account_id"), any(Object[].class))).thenReturn(List.of(row));
        com.foodie.api.payments.accounts.MerchantCredentials loja = new com.foodie.api.payments.accounts.MerchantCredentials(9, 3, "token", "pk", "3588446200");
        when(accounts.credentialsForAccount(9L)).thenReturn(java.util.Optional.of(loja));
        when(gateways.resolve("mercadopago")).thenReturn(gateway);

        withOnline.cancelPending(1);

        verify(gateway).cancel(loja, "ORDPIX1", "cancel-ORDPIX1");
        verify(jdbc).update("UPDATE order_payments SET status = 'cancelled', raw_status = IF(modality = 'online', 'cancelled', raw_status),"
            + " challenge_url = NULL WHERE order_id = ? AND status = 'pending'", 1L);
    }

    @Test
    void providerFailureDoesNotStopTheLocalCancellation() {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("modality", "online"); row.put("status", "pending"); row.put("provider", "mercadopago");
        row.put("external_id", "ORDPIX1"); row.put("payment_account_id", 9L);
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.startsWith("SELECT modality, status, provider, external_id, payment_account_id"), any(Object[].class))).thenReturn(List.of(row));
        when(accounts.credentialsForAccount(9L)).thenReturn(java.util.Optional.of(new com.foodie.api.payments.accounts.MerchantCredentials(9, 3, "token", "pk", "3588446200")));
        when(gateways.resolve("mercadopago")).thenReturn(gateway);
        // #60 no staging (14/10): o Mercado Pago recusou o cancelamento durante o 3DS com HTTP 422.
        when(gateway.cancel(any(), anyString(), anyString())).thenThrow(new ApiException(502, "Mercado Pago recusou o cancelamento: HTTP 500"));

        assertDoesNotThrow(() -> withOnline.cancelPending(1));

        verify(jdbc).update("UPDATE order_payments SET status = 'cancelled', raw_status = IF(modality = 'online', 'cancelled', raw_status),"
            + " challenge_url = NULL WHERE order_id = ? AND status = 'pending'", 1L);
    }

    @Test
    void awaitsOnlinePaymentOnlyForUnpaidOnline() {
        for (Object[] caso : new Object[][] { {"online", "pending", true}, {"online", "rejected", true}, {"online", "paid", false}, {"on_delivery", "pending", false}, {"offline", "pending", false} }) {
            Map<String, Object> row = new java.util.HashMap<>();
            row.put("modality", caso[0]); row.put("status", caso[1]);
            when(jdbc.queryForList(eq("SELECT modality, status FROM order_payments WHERE order_id = ?"), eq(1L))).thenReturn(List.of(row));
            assertEquals(caso[2], service.awaitingOnlinePayment(1), caso[0] + "/" + caso[1]);
        }
    }

    @Test
    void detailCarriesTheDeadlineAndTheReasonInPortuguese() {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("id", 11L); row.put("status", "rejected"); row.put("raw_status", "rejected_by_issuer");
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.contains("AS pay_deadline"), any(Object[].class))).thenReturn(List.of(row));

        Map<String, Object> detail = service.detail(1);

        assertEquals("O banco emissor não autorizou.", detail.get("rejection_message"));
    }

    @Test
    void manualConfirmationIsOnlyForPaymentOnDelivery() {
        // Revisão de 08/10/2026: entregador ou admin marcavam como pago um Pix/cartão online pendente sem
        // dinheiro no provedor. Online é confirmado pelo provedor; comprovante, pela verificação da loja.
        for (String modality : List.of("online", "offline")) {
            storedPayment("pending", "pix", 1000, 5L, modality, 3L);
            ApiException error = assertThrows(ApiException.class, () -> service.confirm(courier, 1, 1000, null));
            assertEquals(409, error.status(), modality);
        }
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
    }

    @Test
    void storeConfirmsPaymentOfItsOwnOrder() {
        // Retirada e consumo no local não têm entregador: quem recebe o dinheiro é a loja.
        storedPayment("pending", "cash", 1000, null, "on_delivery", 3L);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        assertEquals("paid", service.confirm(owner, 1, 1000, null).get("status"));
    }

    @Test
    void storeCannotConfirmAnotherStoresPayment() {
        storedPayment("pending", "cash", 1000, null, "on_delivery", 4L);
        assertEquals(404, assertThrows(ApiException.class, () -> service.confirm(owner, 1, 1000, null)).status());
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsInvalidMethodAndChange() {
        assertEquals(400, assertThrows(ApiException.class, () -> service.create(1, "bitcoin", "on_delivery", 1000, null)).status());
        assertEquals(400, assertThrows(ApiException.class, () -> service.create(1, "card", "on_delivery", 1000, 2000)).status());
        assertEquals(400, assertThrows(ApiException.class, () -> service.create(1, "cash", "on_delivery", 1000, 500)).status());
        assertEquals(409, assertThrows(ApiException.class, () -> service.create(1, "cash", "online", 1000, null)).status());
        assertEquals(409, assertThrows(ApiException.class, () -> service.create(1, "pix", "online", 1000, 1000)).status());
        assertEquals(400, assertThrows(ApiException.class, () -> service.create(1, "pix", "nonsense", 1000, null)).status());
    }

    @Test
    void rejectsNewOnlineCharges() {
        assertEquals(409, assertThrows(ApiException.class, () -> service.create(1, "pix", "online", 1000, null)).status());
        assertEquals(409, assertThrows(ApiException.class, () -> service.create(1, "card", "online", 1000, null)).status());
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
    }

    @Test
    void createsOnlineChargeOnlyWhenAllowed() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        assertDoesNotThrow(() -> withOnline.create(1, "pix", "online", 1000, null));
        assertDoesNotThrow(() -> withOnline.create(1, "card", "online", 1000, null));
        verify(jdbc, Mockito.times(2)).update(anyString(), any(Object[].class));
    }

    @Test
    void onlineStillRejectsCash() {
        assertEquals(400, assertThrows(ApiException.class, () -> withOnline.create(1, "cash", "online", 1000, null)).status());
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
    }

    @Test
    void confirmsCashAndComputesChange() {
        storedPayment("pending", "cash", 1000, 5L);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        Map<String, Object> result = service.confirm(courier, 1, 1500, null);

        assertEquals("paid", result.get("status"));
        assertEquals(500L, result.get("changeCents"));
        verify(jdbc).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsSecondConfirmation() {
        storedPayment("paid", "cash", 1000, 5L);
        assertEquals(409, assertThrows(ApiException.class, () -> service.confirm(admin, 1, 1000, null)).status());
    }

    @Test
    void rejectsCourierNotAssignedToOrder() {
        storedPayment("pending", "cash", 1000, 9L);
        assertEquals(403, assertThrows(ApiException.class, () -> service.confirm(courier, 1, 1000, null)).status());
    }

    @Test
    void rejectsCardPaymentWithDivergentAmount() {
        storedPayment("pending", "card", 1000, 5L);
        assertEquals(400, assertThrows(ApiException.class, () -> service.confirm(courier, 1, 1200, null)).status());
    }

    @Test
    void refundRequiresAdminAndPaidStatus() {
        assertEquals(403, assertThrows(ApiException.class, () -> service.refund(courier, 1, null)).status());
        storedPayment("paid", "cash", 1000, 5L);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        assertEquals(409, assertThrows(ApiException.class, () -> service.refund(admin, 1, "cliente reclamou")).status());
    }

    private void storedOnlinePayment() {
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("status", "paid");
        row.put("method", "pix");
        row.put("modality", "online");
        row.put("provider", "mercadopago");
        row.put("external_id", "ORDTST01ABC");
        row.put("payment_account_id", 9L);
        row.put("provider_user_id", "3588446200");
        row.put("amount_received_cents", null);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(row));
        // Estorno manual só vale depois da entrega; os testes de estorno partem de um pedido entregue.
        when(jdbc.queryForList(eq("SELECT status FROM orders WHERE id = ?"), eq(String.class), anyLong())).thenReturn(List.of("delivered"));
    }

    @Test
    void onlineRefundGoesThroughTheProviderBeforeMarkingRefunded() {
        // 05/10/2026, pedido #23: o estorno do admin marcou `refunded` no Feastly e a order continuou
        // `processed/accredited` no Mercado Pago — o dinheiro não voltava para o cliente.
        storedOnlinePayment();
        when(accounts.credentialsForAccount(9L)).thenReturn(java.util.Optional.of(new com.foodie.api.payments.accounts.MerchantCredentials(9, 3, "t", "pk", "3588446200")));
        when(gateways.resolve("mercadopago")).thenReturn(gateway);
        when(gateway.refund(any(), eq("ORDTST01ABC"), eq("refund-order-1"))).thenReturn(
            new com.foodie.api.payments.PaymentGateway.Charge("ORDTST01ABC", "1", 1000, "refunded", "refunded", null, null, null, null));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        Map<String, Object> result = service.refund(admin, 1, "pedido de teste");

        org.mockito.InOrder ordem = Mockito.inOrder(gateway, jdbc, ledger);
        ordem.verify(gateway).refund(any(), eq("ORDTST01ABC"), eq("refund-order-1"));
        ordem.verify(jdbc).update(org.mockito.ArgumentMatchers.contains("status = 'refunded'"), eq("pedido de teste"), eq("refunded"), eq(1L), eq(1L));
        ordem.verify(ledger).reverseOrder(1);
        assertEquals("refunded", result.get("status"));
        assertEquals("refunded", result.get("providerStatus"));
    }

    @Test
    void providerRefusalLeavesThePaymentPaid() {
        storedOnlinePayment();
        when(accounts.credentialsForAccount(9L)).thenReturn(java.util.Optional.of(new com.foodie.api.payments.accounts.MerchantCredentials(9, 3, "t", "pk", "3588446200")));
        when(gateways.resolve("mercadopago")).thenReturn(gateway);
        when(gateway.refund(any(), anyString(), anyString())).thenThrow(new ApiException(502, "Mercado Pago recusou o estorno: HTTP 400"));

        assertEquals(502, assertThrows(ApiException.class, () -> service.refund(admin, 1, "pedido de teste")).status());
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
        verify(ledger, Mockito.never()).reverseOrder(Mockito.anyLong());
    }

    @Test
    void paymentReceivedOnDeliveryRefundsWithoutTheProvider() {
        storedPayment("paid", "cash", 1000, 5L);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        assertEquals("refunded", service.refund(admin, 1, "troco errado").get("status"));
        verify(gateways, Mockito.never()).resolve(any());
        verify(ledger).reverseOrder(1);
    }

    @Test
    void disconnectedStoreCannotRefundThroughTheProvider() {
        storedOnlinePayment();
        when(accounts.credentialsForAccount(9L)).thenReturn(java.util.Optional.empty());
        ApiException erro = assertThrows(ApiException.class, () -> service.refund(admin, 1, "pedido de teste"));
        assertEquals(409, erro.status());
        assertEquals("A loja desconectou o Mercado Pago. Estorne pelo painel do Mercado Pago ou reconecte a conta.", erro.getMessage());
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
    }

    @Test
    void storeThatSwitchedAccountsCannotRefundAnOldCharge() {
        storedOnlinePayment();
        when(accounts.credentialsForAccount(9L)).thenReturn(java.util.Optional.of(new com.foodie.api.payments.accounts.MerchantCredentials(9, 3, "t", "pk", "999")));
        ApiException erro = assertThrows(ApiException.class, () -> service.refund(admin, 1, "pedido de teste"));
        assertEquals(409, erro.status());
        assertEquals("A loja trocou de conta Mercado Pago depois desta cobrança. Estorne pelo painel da conta que recebeu.", erro.getMessage());
    }

    @Test
    void chargeMadeBeforeStoreAccountsIsRefusedClearly() {
        storedOnlinePayment();
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenAnswer(inv -> {
            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("status", "paid"); row.put("method", "pix"); row.put("modality", "online"); row.put("provider", "mercadopago");
            row.put("external_id", "ORDTST01ABC"); row.put("payment_account_id", null); row.put("provider_user_id", null); row.put("amount_received_cents", null);
            return List.of(row);
        });
        assertEquals(409, assertThrows(ApiException.class, () -> service.refund(admin, 1, "pedido de teste")).status());
    }

    @Test
    void automaticRefundSkipsPaymentOnDelivery() {
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("status", "paid"); row.put("modality", "on_delivery"); row.put("method", "cash");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(row));

        assertEquals(false, service.refundIfPaidOnline(1L, 1, "Estorno automático: pedido cancelado pelo cliente"));
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
        verify(gateways, Mockito.never()).resolve(any());
        verify(ledger, Mockito.never()).reverseOrder(Mockito.anyLong());
    }

    @Test
    void automaticRefundSkipsPendingOnlinePayment() {
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("status", "pending"); row.put("modality", "online"); row.put("method", "pix");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(row));

        assertEquals(false, service.refundIfPaidOnline(1L, 1, "Estorno automático: pedido expirado"));
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
        verify(gateways, Mockito.never()).resolve(any());
    }

    @Test
    void automaticRefundSkipsPaymentAlreadyRefundedAtTheProvider() {
        // Nova tentativa depois de o provedor já ter estornado (o webhook marcou `refunded`): não chama o
        // provedor de novo e deixa o cancelamento seguir.
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("status", "refunded"); row.put("modality", "online"); row.put("method", "pix");
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(row));

        assertEquals(false, service.refundIfPaidOnline(8L, 1, "Estorno automático: pedido cancelado pelo cliente"));
        verify(gateways, Mockito.never()).resolve(any());
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
        verify(ledger, Mockito.never()).reverseOrder(Mockito.anyLong());
    }

    @Test
    void automaticRefundSkipsOrderWithoutPayment() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        assertEquals(false, service.refundIfPaidOnline(null, 1, "Estorno automático: pedido expirado sem aceite"));
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
    }

    @Test
    void automaticRefundReturnsPaidOnlineMoneyThroughTheProvider() {
        storedOnlinePayment();
        when(accounts.credentialsForAccount(9L)).thenReturn(java.util.Optional.of(new com.foodie.api.payments.accounts.MerchantCredentials(9, 3, "t", "pk", "3588446200")));
        when(gateways.resolve("mercadopago")).thenReturn(gateway);
        when(gateway.refund(any(), eq("ORDTST01ABC"), eq("refund-order-1"))).thenReturn(
            new com.foodie.api.payments.PaymentGateway.Charge("ORDTST01ABC", "1", 1000, "refunded", "refunded", null, null, null, null));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        assertEquals(true, service.refundIfPaidOnline(7L, 1, "Estorno automático: pedido cancelado pelo cliente"));

        org.mockito.InOrder ordem = Mockito.inOrder(gateway, jdbc, ledger);
        ordem.verify(gateway).refund(any(), eq("ORDTST01ABC"), eq("refund-order-1"));
        ordem.verify(jdbc).update(org.mockito.ArgumentMatchers.contains("status = 'refunded'"), eq("Estorno automático: pedido cancelado pelo cliente"), eq("refunded"), eq(7L), eq(1L));
        ordem.verify(ledger).reverseOrder(1);
    }

    @Test
    void expiryRefundRecordsNoActor() {
        storedOnlinePayment();
        when(accounts.credentialsForAccount(9L)).thenReturn(java.util.Optional.of(new com.foodie.api.payments.accounts.MerchantCredentials(9, 3, "t", "pk", "3588446200")));
        when(gateways.resolve("mercadopago")).thenReturn(gateway);
        when(gateway.refund(any(), anyString(), anyString())).thenReturn(
            new com.foodie.api.payments.PaymentGateway.Charge("ORDTST01ABC", "1", 1000, "refunded", "refunded", null, null, null, null));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        assertEquals(true, service.refundIfPaidOnline(null, 1, "Estorno automático: pedido expirado sem aceite"));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("status = 'refunded'"), eq("Estorno automático: pedido expirado sem aceite"), eq("refunded"), org.mockito.ArgumentMatchers.isNull(), eq(1L));
    }

    @Test
    void automaticRefundFailureSurfaces() {
        storedOnlinePayment();
        when(accounts.credentialsForAccount(9L)).thenReturn(java.util.Optional.empty());

        assertEquals(409, assertThrows(ApiException.class, () -> service.refundIfPaidOnline(7L, 1, "Estorno automático: pedido cancelado pelo cliente")).status());
        verify(jdbc, Mockito.never()).update(anyString(), any(Object[].class));
    }
}

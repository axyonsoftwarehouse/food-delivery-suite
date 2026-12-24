package com.foodie.api.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.foodie.api.ApiException;
import com.foodie.api.admin.AdminAuditService;
import com.foodie.api.admin.AdminPermissionService;
import com.foodie.api.admin.AdminPermissions;
import com.foodie.api.auth.AuthService;
import com.foodie.api.auth.User;
import com.foodie.api.permissions.PermissionService;
import com.foodie.api.permissions.Permissions;
import com.foodie.api.support.SupportActionService;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(OrderExtrasController.class)
class OrderExtrasControllerTest {
    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AuthService auth;

    @MockitoBean
    private AdminPermissionService permissions;

    @MockitoBean
    private PermissionService restaurantPermissions;

    @MockitoBean
    private AdminAuditService audit;

    @MockitoBean
    private JdbcTemplate jdbc;

    @MockitoBean
    private OrderService orders;

    @MockitoBean
    private PaymentService payments;

    @MockitoBean
    private RefundRequestService refunds;

    @MockitoBean
    private SupportActionService support;

    @Test
    void cancelReasonsRequireLogin() throws Exception {
        when(auth.requireUser(null)).thenThrow(new ApiException(401, "Faça login para continuar"));
        mvc.perform(get("/order-cancel-reasons")).andExpect(status().isUnauthorized());
    }

    @Test
    void refundsRequireOrderPermission() throws Exception {
        when(auth.requireUser("s", "admin")).thenReturn(new User(2, "Suporte", "suporte@demo.local", "admin", null));
        doThrow(new ApiException(403, "Acesso não autorizado")).when(permissions).require(any(), eq(AdminPermissions.ORDERS_MANAGE));

        mvc.perform(get("/admin/refunds").cookie(new jakarta.servlet.http.Cookie("foodie_session", "s")))
            .andExpect(status().isForbidden());
    }

    @Test
    void invoiceRendersPdf() throws Exception {
        User customer = new User(7, "Cliente", "cliente@demo.local", "customer", null);
        when(auth.requireUser("s")).thenReturn(customer);
        Map<String, Object> detail = new HashMap<>();
        detail.put("id", 5L);
        detail.put("restaurant_id", 3L);
        detail.put("restaurant_name", "Cozinha Demo");
        detail.put("created_at", "2026-09-27T10:00:00Z");
        detail.put("status", "delivered");
        detail.put("delivery_address_text", "Rua 1");
        detail.put("subtotal_cents", 10000L);
        detail.put("delivery_fee_cents", 500L);
        detail.put("service_fee_cents", 0L);
        detail.put("tip_cents", 0L);
        detail.put("discount_cents", 0L);
        detail.put("total_cents", 10500L);
        detail.put("items", List.of(Map.of("name", "Prato", "quantity", 2, "unit_price_cents", 5000L)));
        when(orders.detail(eq(customer), eq(5L))).thenReturn(detail);

        byte[] pdf = mvc.perform(get("/orders/5/invoice").cookie(new jakarta.servlet.http.Cookie("foodie_session", "s")))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_PDF))
            .andReturn().getResponse().getContentAsByteArray();
        assertTrue(pdf.length > 0);
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));
    }

    @Test
    void invoiceRejectsAnAdminWithoutOrderOrSupportAccess() throws Exception {
        User admin = new User(2, "Restrito", "r@demo.local", "admin", null);
        when(auth.requireUser("s")).thenReturn(admin);
        doThrow(new ApiException(403, "Acesso não autorizado")).when(permissions)
            .requireIfAdmin(admin, AdminPermissions.ORDERS_MANAGE, AdminPermissions.SUPPORT_VIEW);
        mvc.perform(get("/orders/5/invoice").cookie(new jakarta.servlet.http.Cookie("foodie_session", "s")))
            .andExpect(status().isForbidden());
        verify(orders, never()).detail(any(), anyLong());
    }

    @Test
    void invoiceRejectsStaffWithoutOrdersView() throws Exception {
        for (String role : List.of("restaurant", "kitchen")) {
            User staff = new User(8, "Funcionário", "f@demo.local", role, 3L);
            when(auth.requireUser("s")).thenReturn(staff);
            doThrow(new ApiException(403, "Acesso não autorizado")).when(restaurantPermissions)
                .require(staff, Permissions.ORDERS_VIEW);
            mvc.perform(get("/orders/5/invoice").cookie(new jakarta.servlet.http.Cookie("foodie_session", "s")))
                .andExpect(status().isForbidden());
        }
        verify(orders, never()).detail(any(), anyLong());
    }

    @Test
    @SuppressWarnings("unchecked")
    void adminDecidesRefundOnlyAsSupportWithReason() throws Exception {
        User admin = new User(1, "Ana Suporte", "ana@demo.local", "admin", null);
        when(auth.requireUser("s", "admin")).thenReturn(admin);
        when(refunds.restaurantOfRefund(7)).thenReturn(3L);
        when(support.act(any(), anyLong(), anyString(), anyString(), any(), anyString(), any(), any()))
            .thenAnswer(invocation -> ((java.util.function.Supplier<Object>) invocation.getArgument(7)).get());
        when(refunds.decide(admin, 7, "approve", "Loja pediu ao suporte")).thenReturn(Map.of("id", 7L, "status", "approved"));

        mvc.perform(post("/admin/refunds/7/decision").cookie(new jakarta.servlet.http.Cookie("foodie_session", "s"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"approve\",\"note\":\"Loja pediu ao suporte\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("approved"));
        verify(permissions).require(admin, AdminPermissions.SUPPORT_ACT);
        verify(support).act(eq(admin), eq(3L), eq("refund.decide"), eq("refund"), eq(7L), eq("Reembolso #7 aprovado"),
            eq("Loja pediu ao suporte"), any());
    }

    @Test
    void adminDecisionWithShortReasonIs400() throws Exception {
        User admin = new User(1, "Ana Suporte", "ana@demo.local", "admin", null);
        when(auth.requireUser("s", "admin")).thenReturn(admin);
        mvc.perform(post("/admin/refunds/7/decision").cookie(new jakarta.servlet.http.Cookie("foodie_session", "s"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"approve\",\"note\":\"curto\"}"))
            .andExpect(status().isBadRequest());
        verify(refunds, never()).decide(any(), anyLong(), any(), any());
    }

    @Test
    void customerCannotRequestRefundForUnpaidOrder() throws Exception {
        when(auth.requireUser("s", "customer")).thenReturn(new User(9, "Cliente", "c@demo.local", "customer", null));
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.contains("FROM orders WHERE id = ?"), eq(30L)))
            .thenReturn(List.of(Map.of("id", 30L, "customer_id", 9L, "status", "delivered")));
        when(payments.status(30L)).thenReturn("refunded");
        mvc.perform(post("/orders/30/refund-request").cookie(new jakarta.servlet.http.Cookie("foodie_session", "s"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"quero\"}"))
            .andExpect(status().isConflict());
    }
}

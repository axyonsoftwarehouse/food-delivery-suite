package com.foodie.api.restaurant;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.foodie.api.auth.User;
import org.junit.jupiter.api.Test;

/** Quem enxerga a loja com assinatura expirada (22/12/2026): ela mesma e o administrador; o cliente, não. */
class RestaurantVisibilityTest {
    @Test
    void visitanteClienteEEntregadorSeguemARegraDaVitrine() {
        assertEquals(RestaurantVisibility.SELLING, RestaurantVisibility.visibleTo(null));
        assertEquals(RestaurantVisibility.SELLING, RestaurantVisibility.visibleTo(user("customer", null)));
        assertEquals(RestaurantVisibility.SELLING, RestaurantVisibility.visibleTo(user("courier", 7L)));
    }

    @Test
    void aEquipeDaLojaVeTambemAPropriaLoja() {
        String expected = "(" + RestaurantVisibility.SELLING + " OR (r.active = TRUE AND r.id = 7))";
        assertEquals(expected, RestaurantVisibility.visibleTo(user("restaurant", 7L)));
        assertEquals(expected, RestaurantVisibility.visibleTo(user("kitchen", 7L)));
    }

    @Test
    void equipeSemLojaVinculadaNaoGanhaNada() {
        assertEquals(RestaurantVisibility.SELLING, RestaurantVisibility.visibleTo(user("restaurant", null)));
    }

    @Test
    void oAdminVeTodasAsLojasAtivas() {
        assertEquals("r.active = TRUE", RestaurantVisibility.visibleTo(user("admin", null)));
    }

    private static User user(String role, Long restaurantId) {
        return new User(1, "Pessoa", "pessoa@loja.test", role, restaurantId);
    }
}

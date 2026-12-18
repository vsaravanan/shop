package com.saravanjs.shop;

import org.junit.jupiter.api.Test;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.List;
import com.saravanjs.shop.entity.OrderStatus;
import com.saravanjs.shop.repo.OrderItemRepository;
import com.saravanjs.shop.service.ShopService;
import static com.saravanjs.shop.dto.ShopDtos.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shop-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ShopIntegrationTest {
    @Autowired ShopService shop;
    @Autowired OrderItemRepository items;
    @Autowired WebApplicationContext webContext;

    @Test
    void restApiCrudAndValidation() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).build();
        mvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sku":"HTTP","name":"HTTP product","price":25.50}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("HTTP"));
        mvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sku":"","name":"","price":-1}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sku").exists());
        var p = product("HTTP-ITEM", "20.00");
        mvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerName":"Alice","items":[{"productId":%d,"quantity":2}]}
                        """.formatted(p.id())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].id").isNumber())
                .andExpect(jsonPath("$.total").value(40.00));
        mvc.perform(get("/api/orders/999999")).andExpect(status().isNotFound());
    }

    private ProductResponse product(String sku, String price) {
        return shop.createProduct(new ProductRequest(sku, sku, new BigDecimal(price)));
    }

    @Test
    void masterDetailCrudAndCascade() {
        var p = product("CRUD-1", "12.50");
        var p2 = product("CRUD-2", "5.00");
        var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 2))));
        assertThat(order.items()).hasSize(1);
        assertThat(order.items().getFirst().id()).isNotNull();
        assertThat(shop.order(order.id()).total()).isEqualByComparingTo("25.00");

        var item = shop.createItem(order.id(), new ItemRequest(p2.id(), 1));
        assertThat(item.id()).isNotNull();
        assertThat(shop.items(order.id())).hasSize(2);
        shop.updateItem(order.id(), item.id(), new ItemUpdate(3));
        assertThat(shop.item(order.id(), item.id()).subtotal()).isEqualByComparingTo("15.00");

        shop.deleteItem(order.id(), item.id());
        assertThat(items.existsById(item.id())).isFalse();
        shop.updateOrder(order.id(), new OrderUpdate("Bob"));
        assertThat(shop.order(order.id()).customerName()).isEqualTo("Bob");

        var originalId = order.items().getFirst().id();
        shop.deleteOrder(order.id());
        assertThat(items.existsById(originalId)).isFalse();
        assertThatThrownBy(() -> shop.order(order.id())).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void checkoutDeductsStockAndPreservesPrice() {
        var p = product("CHECKOUT", "15.00");
        var stock = shop.createInventory(new InventoryRequest(p.id(), 10));
        var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 3))));
        shop.updateProduct(p.id(), new ProductRequest(p.sku(), "New product name", new BigDecimal("99.00")));
        assertThat(shop.order(order.id()).total()).isEqualByComparingTo("45.00");

        var result = shop.checkout(order.id());
        assertThat(result.status()).isEqualTo(OrderStatus.CHECKED_OUT);
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(7);
        assertThatThrownBy(() -> shop.checkout(order.id())).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> shop.deleteOrder(order.id())).isInstanceOf(ResponseStatusException.class);
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(7);
    }

    @Test
    void insufficientStockRollsBackEntireCheckout() {
        var p1 = product("ROLLBACK-1", "10.00");
        var p2 = product("ROLLBACK-2", "10.00");
        var s1 = shop.createInventory(new InventoryRequest(p1.id(), 10));
        var s2 = shop.createInventory(new InventoryRequest(p2.id(), 1));
        var order = shop.createOrder(new OrderRequest("Test", List.of(
                new ItemRequest(p1.id(), 3), new ItemRequest(p2.id(), 3))));
        assertThatThrownBy(() -> shop.checkout(order.id())).isInstanceOf(ResponseStatusException.class);
        assertThat(shop.inventory(s1.id()).quantity()).isEqualTo(10);
        assertThat(shop.inventory(s2.id()).quantity()).isEqualTo(1);
        assertThat(shop.order(order.id()).status()).isEqualTo(OrderStatus.DRAFT);
    }

    @Test
    void productAndInventoryCrud() {
        var product = product("CATALOG", "11.00");
        var stock = shop.createInventory(new InventoryRequest(product.id(), 5));
        assertThat(shop.products()).extracting(ProductResponse::id).contains(product.id());
        assertThat(shop.inventory()).extracting(InventoryResponse::id).contains(stock.id());
        assertThat(shop.updateInventory(stock.id(), new InventoryUpdate(8)).quantity()).isEqualTo(8);
        assertThat(shop.product(product.id()).sku()).isEqualTo("CATALOG");
        shop.deleteInventory(stock.id());
        shop.deleteProduct(product.id());
        assertThatThrownBy(() -> shop.product(product.id())).isInstanceOf(ResponseStatusException.class);
    }
}


package com.saravanjs.shop;

import com.saravanjs.shop.config.DemoDataInitializer;
import com.saravanjs.shop.entity.ApprovalFlag;
import com.saravanjs.shop.entity.OrderStatus;
import com.saravanjs.shop.repo.InventoryRepository;
import com.saravanjs.shop.repo.OrderItemRepository;
import com.saravanjs.shop.repo.OrderRepository;
import com.saravanjs.shop.repo.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("demo")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shop-demo-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class DemoDataInitializerTest {

    @DynamicPropertySource
    static void demoPasswords(DynamicPropertyRegistry properties) {
        properties.add("shop.maker.password", () -> UUID.randomUUID().toString());
        properties.add("shop.checker.password", () -> UUID.randomUUID().toString());
    }

    @Autowired DemoDataInitializer initializer;
    @Autowired ProductRepository products;
    @Autowired InventoryRepository inventory;
    @Autowired OrderRepository orders;
    @Autowired OrderItemRepository items;
    @Autowired JdbcTemplate jdbc;

    @Test
    void demoSeedsEveryEntityAndStatusAndDoesNotDuplicateData() {
        assertThat(products.count()).isEqualTo(7);
        assertThat(inventory.count()).isEqualTo(6);
        assertThat(orders.count()).isEqualTo(9);
        assertThat(items.count()).isEqualTo(18);
        assertThat(orders.findAll()).extracting(order -> order.getStatus())
                .containsExactlyInAnyOrder(OrderStatus.values());

        assertThat(products.findAll()).extracting(product -> product.getApprovalFlag())
                .contains(ApprovalFlag.DRAFT, ApprovalFlag.APPROVED);
        assertThat(inventory.findAll()).extracting(stock -> stock.getApprovalFlag())
                .contains(ApprovalFlag.DRAFT, ApprovalFlag.APPROVED);

        assertThat(products.findAll()).allSatisfy(product -> {
            assertThat(product.getUpdatedBy()).isIn("kannan", "rakesh");
            assertThat(product.getUpdatedAt()).isNotNull();
        });
        assertThat(items.findAll()).allSatisfy(item -> {
            assertThat(item.getUpdatedBy()).isEqualTo("kannan");
            assertThat(item.getUpdatedAt()).isNotNull();
        });
        assertThat(orders.findAll()).allSatisfy(order -> {
            assertThat(order.getUpdatedBy()).isIn("kannan", "rakesh");
            assertThat(order.getUpdatedAt()).isNotNull();
        });

        assertThat(stock("DEMO-KB-001")).isEqualTo(48);
        assertThat(stock("DEMO-MS-001")).isEqualTo(79);
        assertThat(stock("DEMO-MN-001")).isEqualTo(24);
        assertThat(stock("DEMO-HS-001")).isEqualTo(39);
        assertThat(stock("DEMO-ST-001")).isEqualTo(58);
        assertThat(stock("DEMO-HUB-001")).isEqualTo(30);

        initializer.run(new DefaultApplicationArguments());
        assertThat(products.count()).isEqualTo(7);
        assertThat(inventory.count()).isEqualTo(6);
        assertThat(orders.count()).isEqualTo(9);
        assertThat(items.count()).isEqualTo(18);
        assertThat(stock("DEMO-KB-001")).isEqualTo(48);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private int stock(String sku) {
        return jdbc.queryForObject("""
                select i.quantity from inventory i
                join products p on p.id = i.product_id where p.sku = ?
                """, Integer.class, sku);
    }
}


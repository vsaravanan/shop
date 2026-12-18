package com.saravanjs.shop.config;

import com.saravanjs.shop.entity.OrderStatus;
import com.saravanjs.shop.repo.InventoryRepository;
import com.saravanjs.shop.repo.OrderItemRepository;
import com.saravanjs.shop.repo.OrderRepository;
import com.saravanjs.shop.repo.ProductRepository;
import com.saravanjs.shop.service.ShopService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;

import static com.saravanjs.shop.dto.ShopDtos.*;

/**
 * Opt-in local demo initializer. Uses the same service methods, approval rules,
 * stock adjustments and auditing as real requests. Never seeds a nonempty database.
 */
@Slf4j
@Component
@Profile("demo")
@RequiredArgsConstructor
public class DemoDataInitializer implements ApplicationRunner {

    private final ShopService shop;
    private final ProductRepository products;
    private final InventoryRepository inventory;
    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final UserDetailsService users;
    private final Environment environment;
    private final PlatformTransactionManager transactionManager;

    @Override
    public void run(ApplicationArguments args) {
        var previousContext = SecurityContextHolder.getContext();
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(transaction -> {
                if (products.count() != 0 || inventory.count() != 0
                        || orders.count() != 0 || items.count() != 0) {
                    log.info("Demo data skipped: the database already contains records.");
                    return;
                }

                var keyboard = product("DEMO-KB-001", "Mechanical Keyboard", "89.90", 50, true);
                var mouse = product("DEMO-MS-001", "Wireless Mouse", "39.90", 80, true);
                var monitor = product("DEMO-MN-001", "27-inch Monitor", "249.00", 25, true);
                var headset = product("DEMO-HS-001", "USB Headset", "69.90", 40, true);
                var stand = product("DEMO-ST-001", "Laptop Stand", "49.90", 60, true);
                var hub = product("DEMO-HUB-001", "USB-C Hub", "59.90", 30, false);
                maker();
                shop.createProduct(new ProductRequest("DEMO-PB-001", "Power Bank", new BigDecimal("45.90")));

                order("Demo Customer A", OrderStatus.DRAFT, line(keyboard, 1), line(hub, 1));
                order("Demo Customer B", OrderStatus.APPROVED, line(mouse, 2), line(stand, 1));
                order("Demo Customer C", OrderStatus.PENDING, line(monitor, 1), line(headset, 1));
                order("Demo Customer D", OrderStatus.ON_HOLD, line(keyboard, 2), line(mouse, 1));
                order("Demo Customer E", OrderStatus.PROCESSING, line(monitor, 1), line(stand, 2));
                order("Demo Customer F", OrderStatus.COMPLETED, line(keyboard, 1), line(headset, 1));
                order("Demo Customer G", OrderStatus.CANCELLED, line(mouse, 3), line(stand, 1));
                order("Demo Customer H", OrderStatus.FAILED, line(monitor, 1), line(headset, 2));
                order("Demo Customer I", OrderStatus.REFUNDED, line(keyboard, 1), line(mouse, 1));

                log.info("Demo data populated: {} products, {} inventory records, {} orders, {} items.",
                        products.count(), inventory.count(), orders.count(), items.count());
            });
        } finally {
            SecurityContextHolder.setContext(previousContext);
        }
    }

    private ProductResponse product(String sku, String name, String price, int quantity, boolean approveStock) {
        maker();
        var product = shop.createProduct(new ProductRequest(sku, name, new BigDecimal(price)));
        checker();
        product = shop.approveProduct(product.id());
        maker();
        var stock = shop.createInventory(new InventoryRequest(product.id(), quantity));
        if (approveStock) {
            checker();
            shop.approveInventory(stock.id());
        }
        return product;
    }

    private ItemRequest line(ProductResponse product, int quantity) {
        return new ItemRequest(product.id(), quantity);
    }

    private void order(String customer, OrderStatus target, ItemRequest... lines) {
        maker();
        var draft = shop.createOrder(new OrderRequest(customer, List.of(lines)));
        if (target == OrderStatus.DRAFT) return;

        checker();
        var id = draft.id();
        shop.approveOrder(id);
        switch (target) {
            case APPROVED -> { }
            case PENDING, ON_HOLD -> shop.updateOrderStatus(id, new OrderStatusUpdate(target));
            case PROCESSING -> shop.checkout(id);
            case COMPLETED, CANCELLED, FAILED, REFUNDED -> {
                shop.checkout(id);
                if (target == OrderStatus.REFUNDED) {
                    shop.updateOrderStatus(id, new OrderStatusUpdate(OrderStatus.COMPLETED));
                }
                shop.updateOrderStatus(id, new OrderStatusUpdate(target));
            }
            case DRAFT -> throw new IllegalStateException("Draft is already handled");
        }
    }

    private void maker() {
        actAs("kannan");
    }

    private void checker() {
        actAs("rakesh");
    }

    // Trusted internal startup fixture, not an HTTP login or impersonation endpoint.
    // The configured accounts supply the authorities; no passwords are embedded here.
    private void actAs(String username) {
        if (environment.matchesProfiles("local-noauth")) return;
        var user = users.loadUserByUsername(username);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(context);
    }
}


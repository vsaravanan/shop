package com.saravanjs.shop;

import com.saravanjs.shop.entity.ApprovalFlag;
import com.saravanjs.shop.entity.OrderStatus;
import com.saravanjs.shop.repo.OrderItemRepository;
import com.saravanjs.shop.service.ShopService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.databind.json.JsonMapper;
import static com.saravanjs.shop.dto.ShopDtos.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shop-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ShopIntegrationTest {
    private static final String MAKER_PASSWORD = UUID.randomUUID().toString();
    private static final String CHECKER_PASSWORD = UUID.randomUUID().toString();

    @DynamicPropertySource
    static void demoPasswords(DynamicPropertyRegistry properties) {
        properties.add("shop.maker.password", () -> MAKER_PASSWORD);
        properties.add("shop.checker.password", () -> CHECKER_PASSWORD);
    }
    @Autowired ShopService shop;
    @Autowired JdbcTemplate jdbc;
    @Autowired OrderItemRepository items;
    @Autowired WebApplicationContext webContext;

    @BeforeEach
    void maker() { signIn("kannan", "MAKER"); }

    @AfterEach
    void clear() { SecurityContextHolder.clearContext(); }

    private void checker() { signIn("rakesh", "CHECKER"); }

    private void signIn(String username, String role) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                username, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
        SecurityContextHolder.setContext(context);
    }

    private ProductResponse draftProduct(String sku, String price) {
        maker();
        return shop.createProduct(new ProductRequest(sku, sku, new BigDecimal(price)));
    }

    private ProductResponse product(String sku, String price) {
        var p = draftProduct(sku, price);
        checker();
        var approved = shop.approveProduct(p.id());
        maker();
        return approved;
    }

    private InventoryResponse approvedStock(Long productId, int quantity) {
        maker();
        var stock = shop.createInventory(new InventoryRequest(productId, quantity));
        checker();
        var approved = shop.approveInventory(stock.id());
        maker();
        return approved;
    }

    @Test
    void postmanCollectionRequestsMatchRestApi() throws Exception {
        clear();
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).apply(springSecurity()).build();
        var mapper = JsonMapper.builder().build();
        var collection = mapper.readTree(Files.readString(Path.of("postman/ShoppingCart.postman_collection.json")));
        Map<String, String> variables = new HashMap<>();
        variables.put("runSku", "PM-" + UUID.randomUUID());
        var statusPattern = Pattern.compile("pm\\.response\\.to\\.have\\.status\\((\\d+)\\)");
        var capturePattern = Pattern.compile("pm\\.collectionVariables\\.set\\(\"(\\w+)\", data\\.([\\w.\\[\\]]+)\\);");
        int count = 0;
        for (var folder : collection.path("item")) {
            for (var item : folder.path("item")) {
                var request = item.path("request");
                var name = folder.path("name").asText() + " / " + item.path("name").asText();
                var url = resolvePostman(request.path("url").asText().replace("{{baseUrl}}", ""), variables);
                var builder = request(HttpMethod.valueOf(request.path("method").asText()), url);
                var auth = request.path("auth");
                if ("basic".equals(auth.path("type").asText())) {
                    var username = auth.path("basic").get(0).path("value").asText();
                    builder.with("{{makerUsername}}".equals(username)
                            ? httpBasic("kannan", MAKER_PASSWORD) : httpBasic("rakesh", CHECKER_PASSWORD));
                }
                if (request.has("body")) {
                    builder.contentType(MediaType.APPLICATION_JSON)
                            .content(resolvePostman(request.path("body").path("raw").asText(), variables));
                }
                StringBuilder script = new StringBuilder();
                for (var event : item.path("event")) {
                    if ("test".equals(event.path("listen").asText())) {
                        for (var line : event.path("script").path("exec")) script.append(line.asText()).append('\n');
                    }
                }
                var expected = statusPattern.matcher(script);
                assertThat(expected.find()).as(name + " declares an HTTP status").isTrue();
                var response = mvc.perform(builder).andReturn().getResponse();
                assertThat(response.getStatus()).as(name + ": " + response.getContentAsString())
                        .isEqualTo(Integer.parseInt(expected.group(1)));
                var captures = capturePattern.matcher(script);
                while (captures.find()) {
                    var json = mapper.readTree(response.getContentAsString());
                    var pointer = "/" + captures.group(2).replace(".", "/").replace("[", "/").replace("]", "");
                    assertThat(json.at(pointer).isIntegralNumber()).as(name + " captures " + pointer).isTrue();
                    variables.put(captures.group(1), json.at(pointer).asText());
                }
                count++;
            }
        }
        assertThat(count).isEqualTo(59);
    }

    private static String resolvePostman(String value, Map<String, String> variables) {
        for (var variable : variables.entrySet()) value = value.replace("{{" + variable.getKey() + "}}", variable.getValue());
        value = value.replace("{{$guid}}", UUID.randomUUID().toString());
        assertThat(value).doesNotContain("{{");
        return value;
    }

    @Test
    void swaggerDocumentsApiWithoutRelaxingApiSecurity() throws Exception {
        clear();
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).apply(springSecurity()).build();
        mvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Shopping Cart API"))
                .andExpect(jsonPath("$.components.securitySchemes.basicAuth.scheme").value("basic"))
                .andExpect(jsonPath("$.security[0].basicAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/products'].post['x-required-roles']").value("MAKER"))
                .andExpect(jsonPath("$.paths['/api/orders/{orderId}/approve'].post['x-required-roles']").value("CHECKER"))
                .andExpect(jsonPath("$.paths['/api/orders/{orderId}/items/{itemId}'].delete").exists());
        mvc.perform(get("/api/products")).andExpect(status().isUnauthorized());
    }

    @Test
    void restApiCrudValidationAndRoles() throws Exception {
        var p = product("HTTP-ITEM", "20.00");
        clear();
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).apply(springSecurity()).build();
        mvc.perform(get("/api/products")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/products").with(httpBasic("rakesh", CHECKER_PASSWORD))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sku":"HTTP","name":"HTTP product","price":25.50,"approvalFlag":"APPROVED","updatedBy":"spoofed","updatedAt":"2000-01-01T00:00:00Z"}
                        """))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/products").with(httpBasic("kannan", MAKER_PASSWORD))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sku":"HTTP","name":"HTTP product","price":25.50,"approvalFlag":"APPROVED","updatedBy":"spoofed","updatedAt":"2000-01-01T00:00:00Z"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.approvalFlag").value("DRAFT"))
                .andExpect(jsonPath("$.updatedBy").value("kannan"))
                .andExpect(jsonPath("$.updatedAt").isString())
                .andExpect(jsonPath("$.updatedAt").value(org.hamcrest.Matchers.not("2000-01-01T00:00:00Z")));
        mvc.perform(post("/api/products").with(httpBasic("kannan", MAKER_PASSWORD))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sku":"","name":"","price":-1}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sku").exists());
        mvc.perform(post("/api/orders").with(httpBasic("kannan", MAKER_PASSWORD))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerName":"Alice","items":[{"productId":%d,"quantity":2}]}
                        """.formatted(p.id())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].id").isNumber())
                .andExpect(jsonPath("$.items[0].approvalFlag").doesNotExist())
                .andExpect(jsonPath("$.total").value(40.00));
        mvc.perform(post("/api/products/{id}/approve", p.id()).with(httpBasic("kannan", MAKER_PASSWORD)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/orders/999999").with(httpBasic("rakesh", CHECKER_PASSWORD)))
                .andExpect(status().isNotFound());
    }

    @Test
    void checkerApprovalEndpointsPersistAllFlags() throws Exception {
        var draft = draftProduct("HTTP-APPROVE-PRODUCT", "20.00");
        var p = product("HTTP-APPROVE-ORDER", "20.00");
        var stock = shop.createInventory(new InventoryRequest(p.id(), 3));
        var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 1))));
        clear();
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).apply(springSecurity()).build();
        mvc.perform(post("/api/products/{id}/approve", draft.id()).with(httpBasic("rakesh", CHECKER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalFlag").value("APPROVED"));
        mvc.perform(post("/api/inventory/{id}/approve", stock.id()).with(httpBasic("rakesh", CHECKER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalFlag").value("APPROVED"));
        mvc.perform(post("/api/orders/{id}/approve", order.id()).with(httpBasic("rakesh", CHECKER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalFlag").value("APPROVED"))
                .andExpect(jsonPath("$.items[0].approvalFlag").doesNotExist());
        mvc.perform(post("/api/orders/{id}/checkout", order.id()).with(httpBasic("rakesh", CHECKER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"));
        mvc.perform(patch("/api/orders/{id}/status", order.id()).with(httpBasic("kannan", MAKER_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/orders/{id}/status", order.id()).with(httpBasic("rakesh", CHECKER_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(get("/api/inventory/{id}", stock.id()).with(httpBasic("kannan", MAKER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(2));
    }

    @Test
    void masterDetailCrudAndCascade() {
        var p = product("CRUD-1", "12.50");
        var p2 = product("CRUD-2", "5.00");
        var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 2))));
        assertThat(order.approvalFlag()).isEqualTo(ApprovalFlag.DRAFT);
        assertThat(order.items()).hasSize(1);
        assertThat(shop.order(order.id()).total()).isEqualByComparingTo("25.00");
        var item = shop.createItem(order.id(), new ItemRequest(p2.id(), 1));
        assertThat(item.id()).isNotNull();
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
    void checkerApprovesOrderAndDetailsAndCheckoutDeductsStock() {
        var p = product("CHECKOUT", "15.00");
        var stock = approvedStock(p.id(), 10);
        var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 3))));
        assertThatThrownBy(() -> shop.approveOrder(order.id())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> shop.checkout(order.id())).isInstanceOf(AccessDeniedException.class);
        checker();
        assertThatThrownBy(() -> shop.checkout(order.id())).isInstanceOf(ResponseStatusException.class);
        var approved = shop.approveOrder(order.id());
        assertThat(approved.status()).isEqualTo(OrderStatus.APPROVED);
        assertThat(approved.approvalFlag()).isEqualTo(ApprovalFlag.APPROVED);
        assertThat(shop.order(order.id()).approvalFlag()).isEqualTo(ApprovalFlag.APPROVED);
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(10);

        maker();
        assertThatThrownBy(() -> shop.updateItem(order.id(), order.items().getFirst().id(),
                new ItemUpdate(1))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> shop.deleteOrder(order.id())).isInstanceOf(ResponseStatusException.class);
        checker();
        var result = shop.checkout(order.id());
        assertThat(result.status()).isEqualTo(OrderStatus.PROCESSING);
        assertThat(result.approvalFlag()).isEqualTo(ApprovalFlag.APPROVED);
        assertThat(result.total()).isEqualByComparingTo("45.00");
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(7);
        assertThatThrownBy(() -> shop.checkout(order.id())).isInstanceOf(ResponseStatusException.class);
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(7);
    }

    @Test
    void insufficientStockRollsBackEntireCheckout() {
        var p1 = product("ROLLBACK-1", "10.00");
        var p2 = product("ROLLBACK-2", "10.00");
        var s1 = approvedStock(p1.id(), 10);
        var s2 = approvedStock(p2.id(), 1);
        var order = shop.createOrder(new OrderRequest("Test", List.of(
                new ItemRequest(p1.id(), 3), new ItemRequest(p2.id(), 3))));
        checker();
        shop.approveOrder(order.id());
        assertThatThrownBy(() -> shop.checkout(order.id())).isInstanceOf(ResponseStatusException.class);
        assertThat(shop.inventory(s1.id()).quantity()).isEqualTo(10);
        assertThat(shop.inventory(s2.id()).quantity()).isEqualTo(1);
        assertThat(shop.order(order.id()).status()).isEqualTo(OrderStatus.APPROVED);
    }

    @Test
    void productAndInventoryDraftCrudAndApproval() {
        var p = draftProduct("CATALOG", "11.00");
        assertThat(p.approvalFlag()).isEqualTo(ApprovalFlag.DRAFT);
        assertThatThrownBy(() -> shop.createInventory(new InventoryRequest(p.id(), 5)))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> shop.approveProduct(p.id())).isInstanceOf(AccessDeniedException.class);
        shop.updateProduct(p.id(), new ProductRequest("CATALOG", "Changed draft", new BigDecimal("12.00")));
        assertThat(shop.product(p.id()).price()).isEqualByComparingTo("12.00");
        checker();
        assertThatThrownBy(() -> shop.createProduct(new ProductRequest("INVALID", "Invalid", BigDecimal.ONE)))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(shop.approveProduct(p.id()).approvalFlag()).isEqualTo(ApprovalFlag.APPROVED);
        maker();
        assertThatThrownBy(() -> shop.deleteProduct(p.id())).isInstanceOf(ResponseStatusException.class);
        var stock = shop.createInventory(new InventoryRequest(p.id(), 5));
        assertThat(stock.approvalFlag()).isEqualTo(ApprovalFlag.DRAFT);
        shop.deleteInventory(stock.id());
        var replacement = shop.createInventory(new InventoryRequest(p.id(), 5));
        assertThat(shop.updateInventory(replacement.id(), new InventoryUpdate(8)).quantity()).isEqualTo(8);
        assertThatThrownBy(() -> shop.approveInventory(replacement.id())).isInstanceOf(AccessDeniedException.class);
        checker();
        assertThat(shop.approveInventory(replacement.id()).approvalFlag()).isEqualTo(ApprovalFlag.APPROVED);
        maker();
        assertThatThrownBy(() -> shop.updateInventory(replacement.id(), new InventoryUpdate(9)))
                .isInstanceOf(ResponseStatusException.class);
        var deletable = draftProduct("DELETE", "1.00");
        shop.deleteProduct(deletable.id());
        assertThatThrownBy(() -> shop.product(deletable.id())).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void unapprovedInventoryAndEmptyOrderCannotBeCheckedOut() {
        var p = product("STOCK-DRAFT", "10.00");
        var stock = shop.createInventory(new InventoryRequest(p.id(), 4));
        var empty = shop.createOrder(new OrderRequest("Alice", List.of()));
        var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 1))));
        checker();
        assertThatThrownBy(() -> shop.approveOrder(empty.id())).isInstanceOf(ResponseStatusException.class);
        shop.approveOrder(order.id());
        assertThatThrownBy(() -> shop.checkout(order.id())).isInstanceOf(ResponseStatusException.class);
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(4);
    }
    @Test
    void pendingHoldProcessingCompletedRefundedLifecycle() {
        var p = product("LIFECYCLE", "9.00");
        var stock = approvedStock(p.id(), 10);
        var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 2))));
        checker();
        assertThatThrownBy(() -> shop.updateOrderStatus(order.id(), new OrderStatusUpdate(OrderStatus.APPROVED)))
                .isInstanceOf(ResponseStatusException.class);
        shop.approveOrder(order.id());

        maker();
        assertThatThrownBy(() -> shop.updateOrderStatus(order.id(), new OrderStatusUpdate(OrderStatus.PENDING)))
                .isInstanceOf(AccessDeniedException.class);
        checker();
        assertThat(shop.updateOrderStatus(order.id(), new OrderStatusUpdate(OrderStatus.PENDING)).status())
                .isEqualTo(OrderStatus.PENDING);
        assertThat(shop.updateOrderStatus(order.id(), new OrderStatusUpdate(OrderStatus.ON_HOLD)).status())
                .isEqualTo(OrderStatus.ON_HOLD);
        assertThatThrownBy(() -> shop.checkout(order.id())).isInstanceOf(ResponseStatusException.class);
        shop.updateOrderStatus(order.id(), new OrderStatusUpdate(OrderStatus.PENDING));
        assertThat(shop.checkout(order.id()).status()).isEqualTo(OrderStatus.PROCESSING);
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(8);
        var complete = shop.updateOrderStatus(order.id(), new OrderStatusUpdate(OrderStatus.COMPLETED));
        assertThat(complete.status()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(complete.approvalFlag()).isEqualTo(ApprovalFlag.APPROVED);
        var refunded = shop.updateOrderStatus(order.id(), new OrderStatusUpdate(OrderStatus.REFUNDED));
        assertThat(refunded.status()).isEqualTo(OrderStatus.REFUNDED);
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(8);
        assertThatThrownBy(() -> shop.updateOrderStatus(order.id(), new OrderStatusUpdate(OrderStatus.PROCESSING)))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void cancellationAndFailureReleaseReservedInventoryJustOnce() {
        var p = product("RELEASE", "10.00");
        var stock = approvedStock(p.id(), 7);
        for (var terminal : List.of(OrderStatus.CANCELLED, OrderStatus.FAILED)) {
            maker();
            var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 3))));
            checker();
            shop.approveOrder(order.id());
            shop.updateOrderStatus(order.id(), new OrderStatusUpdate(OrderStatus.PROCESSING));
            assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(4);
            assertThat(shop.updateOrderStatus(order.id(), new OrderStatusUpdate(terminal)).status())
                    .isEqualTo(terminal);
            assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(7);
            assertThatThrownBy(() -> shop.updateOrderStatus(order.id(), new OrderStatusUpdate(terminal)))
                    .isInstanceOf(ResponseStatusException.class);
            assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(7);
        }
        maker();
        var draft = shop.createOrder(new OrderRequest("Draft", List.of(new ItemRequest(p.id(), 1))));
        checker();
        var cancelled = shop.updateOrderStatus(draft.id(), new OrderStatusUpdate(OrderStatus.CANCELLED));
        assertThat(cancelled.approvalFlag()).isEqualTo(ApprovalFlag.DRAFT);
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(7);
        maker();
        assertThatThrownBy(() -> shop.updateOrder(draft.id(), new OrderUpdate("Illegal")))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void updatedByTracksAuthenticatedMakerAndCheckerForEveryEntity() {
        var p = draftProduct("AUDIT", "15.00");
        assertThat(p.updatedBy()).isEqualTo("kannan");
        signIn("maker-two", "MAKER");
        var revised = shop.updateProduct(p.id(), new ProductRequest(p.sku(), "Revised", p.price()));
        assertThat(revised.updatedBy()).isEqualTo("maker-two");
        assertThat(shop.product(p.id()).updatedBy()).isEqualTo("maker-two");
        checker();
        assertThat(shop.approveProduct(p.id()).updatedBy()).isEqualTo("rakesh");
        assertThat(shop.product(p.id()).updatedBy()).isEqualTo("rakesh");

        maker();
        var stock = shop.createInventory(new InventoryRequest(p.id(), 10));
        var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 2))));
        var item = order.items().getFirst();
        assertThat(stock.updatedBy()).isEqualTo("kannan");
        assertThat(order.updatedBy()).isEqualTo("kannan");
        assertThat(item.updatedBy()).isEqualTo("kannan");
        signIn("maker-two", "MAKER");
        assertThat(shop.updateInventory(stock.id(), new InventoryUpdate(12)).updatedBy()).isEqualTo("maker-two");
        assertThat(shop.updateOrder(order.id(), new OrderUpdate("Bob")).updatedBy()).isEqualTo("maker-two");
        assertThat(shop.updateItem(order.id(), item.id(), new ItemUpdate(3)).updatedBy()).isEqualTo("maker-two");

        checker();
        assertThat(shop.approveInventory(stock.id()).updatedBy()).isEqualTo("rakesh");
        var approved = shop.approveOrder(order.id());
        assertThat(approved.updatedBy()).isEqualTo("rakesh");
        assertThat(approved.items().getFirst().updatedBy()).isEqualTo("maker-two");
        assertThat(shop.item(order.id(), item.id()).updatedBy()).isEqualTo("maker-two");
        signIn("checker-two", "CHECKER");
        assertThat(shop.checkout(order.id()).updatedBy()).isEqualTo("checker-two");
        assertThat(shop.inventory(stock.id()).updatedBy()).isEqualTo("checker-two");
        assertThat(shop.inventory(stock.id()).quantity()).isEqualTo(9);
        assertThat(shop.item(order.id(), item.id()).updatedBy()).isEqualTo("maker-two");
    }

    @Test
    void onlyMasterAndIndependentEntitiesHaveApprovalColumn() {
        var tables = jdbc.queryForList("""
                select TABLE_NAME from INFORMATION_SCHEMA.COLUMNS
                where TABLE_SCHEMA = 'PUBLIC' and COLUMN_NAME = 'APPROVAL_FLAG'
                """, String.class);
        assertThat(tables).containsExactlyInAnyOrder("PRODUCTS", "INVENTORY", "ORDERS");
        var auditTables = jdbc.queryForList("""
                select TABLE_NAME from INFORMATION_SCHEMA.COLUMNS
                where TABLE_SCHEMA = 'PUBLIC' and COLUMN_NAME = 'UPDATED_BY'
                """, String.class);
        assertThat(auditTables).containsExactlyInAnyOrder("PRODUCTS", "INVENTORY", "ORDERS", "ITEMS");
        var timestampTables = jdbc.queryForList("""
                select TABLE_NAME from INFORMATION_SCHEMA.COLUMNS
                where TABLE_SCHEMA = 'PUBLIC' and COLUMN_NAME = 'UPDATED_AT'
                """, String.class);
        assertThat(timestampTables).containsExactlyInAnyOrder("PRODUCTS", "INVENTORY", "ORDERS", "ITEMS");
    }
    @Test
    void updatedAtRecordsRowInsertAndModificationWithoutTouchingReadOnlyRows() throws InterruptedException {
        var p = draftProduct("AUDIT-TIME", "15.00");
        assertThat(p.updatedAt()).isNotNull();
        var initialProduct = shop.product(p.id()).updatedAt();
        Thread.sleep(25); // Ensure the timestamp advances even on millisecond-resolution clocks.
        checker();
        var approvedProduct = shop.approveProduct(p.id());
        assertThat(approvedProduct.updatedAt()).isAfter(initialProduct);

        maker();
        var stock = shop.createInventory(new InventoryRequest(p.id(), 10));
        var order = shop.createOrder(new OrderRequest("Alice", List.of(new ItemRequest(p.id(), 2))));
        var item = order.items().getFirst();
        assertThat(stock.updatedAt()).isNotNull();
        assertThat(order.updatedAt()).isNotNull();
        assertThat(item.updatedAt()).isNotNull();
        var itemBefore = shop.item(order.id(), item.id()).updatedAt();

        Thread.sleep(25);
        var modified = shop.updateItem(order.id(), item.id(), new ItemUpdate(3));
        assertThat(modified.updatedAt()).isAfter(itemBefore);
        var itemAfter = shop.item(order.id(), item.id()).updatedAt();
        assertThat(shop.item(order.id(), item.id()).updatedAt()).isEqualTo(itemAfter);

        checker();
        Thread.sleep(25);
        assertThat(shop.approveInventory(stock.id()).updatedAt()).isAfter(stock.updatedAt());
        var approved = shop.approveOrder(order.id());
        assertThat(approved.updatedAt()).isAfter(order.updatedAt());
        assertThat(approved.items().getFirst().updatedAt()).isEqualTo(itemAfter);
        assertThat(shop.item(order.id(), item.id()).updatedAt()).isEqualTo(itemAfter);

        var approvedStockAt = shop.inventory(stock.id()).updatedAt();
        Thread.sleep(25);
        var processed = shop.checkout(order.id());
        assertThat(processed.updatedAt()).isAfter(approved.updatedAt());
        assertThat(shop.inventory(stock.id()).updatedAt()).isAfter(approvedStockAt);
        assertThat(shop.item(order.id(), item.id()).updatedAt()).isEqualTo(itemAfter);
    }

}


package com.saravanjs.shop.service;

import com.saravanjs.shop.entity.*;
import com.saravanjs.shop.repo.*;
import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import static com.saravanjs.shop.dto.ShopDtos.*;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ShopService {
    private final ProductRepository products;
    private final InventoryRepository inventory;
    private final OrderRepository orders;

    public List<ProductResponse> products() {
        return products.findAll().stream().map(ProductResponse::from).toList();
    }

    public ProductResponse product(Long id) {
        return ProductResponse.from(findProduct(id));
    }

    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        return ProductResponse.from(products.save(new Product(request.sku(), request.name(),
                request.price().setScale(2, RoundingMode.UNNECESSARY))));
    }

    @Transactional
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        var product = findProduct(id);
        product.setSku(request.sku());
        product.setName(request.name());
        product.setPrice(request.price().setScale(2, RoundingMode.UNNECESSARY));
        return ProductResponse.from(product); // JPA dirty checking persists the changes.
    }

    @Transactional
    public void deleteProduct(Long id) {
        products.delete(findProduct(id));
    }

    public List<InventoryResponse> inventory() {
        return inventory.findAll().stream().map(InventoryResponse::from).toList();
    }

    public InventoryResponse inventory(Long id) {
        return InventoryResponse.from(inventory.findById(id)
                .orElseThrow(() -> notFound("Inventory", id)));
    }

    @Transactional
    public InventoryResponse createInventory(InventoryRequest request) {
        return InventoryResponse.from(inventory.save(
                new Inventory(findProduct(request.productId()), request.quantity())));
    }

    @Transactional
    public InventoryResponse updateInventory(Long id, InventoryUpdate request) {
        var stock = inventory.lockById(id).orElseThrow(() -> notFound("Inventory", id));
        stock.setQuantity(request.quantity());
        return InventoryResponse.from(stock);
    }

    @Transactional
    public void deleteInventory(Long id) {
        inventory.delete(inventory.lockById(id).orElseThrow(() -> notFound("Inventory", id)));
    }

    public List<OrderResponse> orders() {
        return orders.findAll().stream().map(OrderResponse::from).toList();
    }

    public OrderResponse order(Long id) {
        return OrderResponse.from(findOrder(id));
    }

    @Transactional
    public OrderResponse createOrder(OrderRequest request) {
        var order = new ShopOrder(request.customerName());
        if (request.items() != null) {
            request.items().forEach(item -> add(order, item));
        }
        // Saving only the MASTER automatically persists every DETAIL.
        return OrderResponse.from(orders.saveAndFlush(order));
    }

    @Transactional
    public OrderResponse updateOrder(Long id, OrderUpdate request) {
        var order = draft(id);
        order.setCustomerName(request.customerName());
        return OrderResponse.from(order);
    }

    @Transactional
    public void deleteOrder(Long id) {
        orders.delete(draft(id));
    }

    public List<ItemResponse> items(Long orderId) {
        return findOrder(orderId).getItems().stream().map(ItemResponse::from).toList();
    }

    public ItemResponse item(Long orderId, Long itemId) {
        return ItemResponse.from(findItem(findOrder(orderId), itemId));
    }

    @Transactional
    public ItemResponse createItem(Long orderId, ItemRequest request) {
        var order = draft(orderId);
        add(order, request);
        orders.flush();
        return ItemResponse.from(order.getItems().getLast());
    }

    @Transactional
    public ItemResponse updateItem(Long orderId, Long itemId, ItemUpdate request) {
        var item = findItem(draft(orderId), itemId);
        item.setQuantity(request.quantity());
        return ItemResponse.from(item);
    }

    @Transactional
    public void deleteItem(Long orderId, Long itemId) {
        var order = draft(orderId);
        order.removeItem(findItem(order, itemId)); // orphanRemoval deletes the child row.
    }

    @Transactional
    public OrderResponse checkout(Long id) {
        var order = draft(id);
        if (order.getItems().isEmpty()) throw conflict("Cannot checkout an empty cart");

        // Lock inventory rows in consistent product-ID order to prevent overselling.
        var sortedItems = order.getItems().stream()
                .sorted(Comparator.comparing(item -> item.getProduct().getId())).toList();
        for (var item : sortedItems) {
            var stock = inventory.lockByProductId(item.getProduct().getId())
                    .orElseThrow(() -> conflict("No inventory for product " + item.getProduct().getId()));
            if (stock.getQuantity() < item.getQuantity()) {
                throw conflict("Insufficient stock for product " + item.getProduct().getId());
            }
            stock.setQuantity(stock.getQuantity() - item.getQuantity());
        }
        order.markCheckedOut();
        // One transaction commits all inventory deductions and the status, or rolls all back.
        return OrderResponse.from(order);
    }

    private Product findProduct(Long id) {
        return products.findById(id).orElseThrow(() -> notFound("Product", id));
    }

    private ShopOrder findOrder(Long id) {
        return orders.findById(id).orElseThrow(() -> notFound("Order", id));
    }

    private ShopOrder draft(Long id) {
        var order = orders.lockById(id).orElseThrow(() -> notFound("Order", id));
        if (order.getStatus() != OrderStatus.DRAFT) throw conflict("Only draft orders can be changed");
        return order;
    }

    private void add(ShopOrder order, ItemRequest request) {
        if (order.getItems().stream().anyMatch(i -> i.getProduct().getId().equals(request.productId()))) {
            throw conflict("Product is already in the cart; update the existing item instead");
        }
        order.addItem(findProduct(request.productId()), request.quantity());
    }

    private OrderItem findItem(ShopOrder order, Long id) {
        return order.getItems().stream().filter(i -> i.getId().equals(id)).findFirst()
                .orElseThrow(() -> notFound("Item", id));
    }

    private static ResponseStatusException notFound(String type, Long id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, type + " " + id + " not found");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}


package com.saravanjs.shop.service;

import com.saravanjs.shop.entity.*;
import com.saravanjs.shop.repo.*;
import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
@PreAuthorize("hasAnyRole('MAKER', 'CHECKER')")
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
    @PreAuthorize("hasRole('MAKER')")
    public ProductResponse createProduct(ProductRequest request) {
        return ProductResponse.from(products.saveAndFlush(new Product(request.sku(), request.name(),
                request.price().setScale(2, RoundingMode.UNNECESSARY))));
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        var product = draftProduct(id);
        product.setSku(request.sku());
        product.setName(request.name());
        product.setPrice(request.price().setScale(2, RoundingMode.UNNECESSARY));
        products.flush(); // Flush triggers @LastModifiedBy before building the response.
        return ProductResponse.from(product);
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
    public void deleteProduct(Long id) {
        products.delete(draftProduct(id));
    }

    public List<InventoryResponse> inventory() {
        return inventory.findAll().stream().map(InventoryResponse::from).toList();
    }

    public InventoryResponse inventory(Long id) {
        return InventoryResponse.from(inventory.findById(id)
                .orElseThrow(() -> notFound("Inventory", id)));
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
    public InventoryResponse createInventory(InventoryRequest request) {
        return InventoryResponse.from(inventory.saveAndFlush(
                new Inventory(approvedProduct(request.productId()), request.quantity())));
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
    public InventoryResponse updateInventory(Long id, InventoryUpdate request) {
        var stock = draftInventory(id);
        stock.setQuantity(request.quantity());
        inventory.flush();
        return InventoryResponse.from(stock);
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
    public void deleteInventory(Long id) {
        inventory.delete(draftInventory(id));
    }

    public List<OrderResponse> orders() {
        return orders.findAll().stream().map(OrderResponse::from).toList();
    }

    public OrderResponse order(Long id) {
        return OrderResponse.from(findOrder(id));
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
    public OrderResponse createOrder(OrderRequest request) {
        var order = new ShopOrder(request.customerName());
        if (request.items() != null) {
            request.items().forEach(item -> add(order, item));
        }
        // Saving only the MASTER automatically persists every DETAIL.
        return OrderResponse.from(orders.saveAndFlush(order));
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
    public OrderResponse updateOrder(Long id, OrderUpdate request) {
        var order = draft(id);
        order.setCustomerName(request.customerName());
        orders.flush();
        return OrderResponse.from(order);
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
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
    @PreAuthorize("hasRole('MAKER')")
    public ItemResponse createItem(Long orderId, ItemRequest request) {
        var order = draft(orderId);
        add(order, request);
        orders.flush();
        return ItemResponse.from(order.getItems().getLast());
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
    public ItemResponse updateItem(Long orderId, Long itemId, ItemUpdate request) {
        var item = findItem(draft(orderId), itemId);
        item.setQuantity(request.quantity());
        orders.flush();
        return ItemResponse.from(item);
    }

    @Transactional
    @PreAuthorize("hasRole('MAKER')")
    public void deleteItem(Long orderId, Long itemId) {
        var order = draft(orderId);
        order.removeItem(findItem(order, itemId)); // orphanRemoval deletes the child row.
    }

    @Transactional
    @PreAuthorize("hasRole('CHECKER')")
    public OrderResponse checkout(Long id) {
        return applyTransition(lockOrder(id), OrderStatus.PROCESSING);
    }

    @Transactional
    @PreAuthorize("hasRole('CHECKER')")
    public OrderResponse updateOrderStatus(Long id, OrderStatusUpdate request) {
        return applyTransition(lockOrder(id), request.status());
    }

    private ShopOrder lockOrder(Long id) {
        return orders.lockById(id).orElseThrow(() -> notFound("Order", id));
    }

    private OrderResponse applyTransition(ShopOrder order, OrderStatus target) {
        var current = order.getStatus();
        if (!current.canTransitionTo(target)) {
            throw conflict("Invalid order status transition: " + current + " -> " + target);
        }

        // A checker can cancel an unapproved draft, but all other lifecycle
        // operations must follow the dedicated checker approval step.
        if (current != OrderStatus.DRAFT && order.getApprovalFlag() != ApprovalFlag.APPROVED) {
            throw conflict("Order must be approved before processing");
        }

        if (target == OrderStatus.PROCESSING) {
            adjustStock(order, false);
        } else if (current == OrderStatus.PROCESSING
                && (target == OrderStatus.CANCELLED || target == OrderStatus.FAILED)) {
            adjustStock(order, true);
        }
        order.transitionTo(target);
        orders.flush(); // Audits the order and any inventory rows changed by this transaction.
        return OrderResponse.from(order);
    }

    private void adjustStock(ShopOrder order, boolean release) {
        // Lock inventory rows in consistent product-ID order to prevent overselling.
        var sortedItems = order.getItems().stream()
                .sorted(Comparator.comparing(item -> item.getProduct().getId())).toList();
        for (var item : sortedItems) {
            var stock = inventory.lockByProductId(item.getProduct().getId())
                    .orElseThrow(() -> conflict("No inventory for product " + item.getProduct().getId()));
            if (stock.getApprovalFlag() != ApprovalFlag.APPROVED) {
                throw conflict("Inventory has not been approved for product " + item.getProduct().getId());
            }
            if (release) {
                stock.setQuantity(Math.addExact(stock.getQuantity(), item.getQuantity()));
            } else {
                if (stock.getQuantity() < item.getQuantity()) {
                    throw conflict("Insufficient stock for product " + item.getProduct().getId());
                }
                stock.setQuantity(stock.getQuantity() - item.getQuantity());
            }
        }
        // Stock changes and the order status are committed or rolled back together.
    }

    @Transactional
    @PreAuthorize("hasRole('CHECKER')")
    public ProductResponse approveProduct(Long id) {
        var product = draftProduct(id);
        product.approve();
        products.flush();
        return ProductResponse.from(product);
    }

    @Transactional
    @PreAuthorize("hasRole('CHECKER')")
    public InventoryResponse approveInventory(Long id) {
        var stock = draftInventory(id);
        approvedProduct(stock.getProduct().getId());
        stock.approve();
        inventory.flush();
        return InventoryResponse.from(stock);
    }

    @Transactional
    @PreAuthorize("hasRole('CHECKER')")
    public OrderResponse approveOrder(Long id) {
        var order = draft(id);
        if (order.getItems().isEmpty()) throw conflict("Cannot approve an empty order");
        order.approve(); // The master approval covers all details; item rows have no separate flag.
        orders.flush();
        return OrderResponse.from(order);
    }

    private Product draftProduct(Long id) {
        var product = products.lockById(id).orElseThrow(() -> notFound("Product", id));
        requireDraft(product.getApprovalFlag(), "Product");
        return product;
    }

    private Product approvedProduct(Long id) {
        var product = findProduct(id);
        if (product.getApprovalFlag() != ApprovalFlag.APPROVED) {
            throw conflict("Product " + id + " must be approved first");
        }
        return product;
    }

    private Inventory draftInventory(Long id) {
        var stock = inventory.lockById(id).orElseThrow(() -> notFound("Inventory", id));
        requireDraft(stock.getApprovalFlag(), "Inventory");
        return stock;
    }

    private static void requireDraft(ApprovalFlag flag, String entity) {
        if (flag != ApprovalFlag.DRAFT) throw conflict("Only draft " + entity + " records can be changed");
    }

    private Product findProduct(Long id) {
        return products.findById(id).orElseThrow(() -> notFound("Product", id));
    }

    private ShopOrder findOrder(Long id) {
        return orders.findById(id).orElseThrow(() -> notFound("Order", id));
    }

    private ShopOrder draft(Long id) {
        var order = orders.lockById(id).orElseThrow(() -> notFound("Order", id));
        requireDraft(order.getApprovalFlag(), "Order");
        if (order.getStatus() != OrderStatus.DRAFT) throw conflict("Only draft orders can be changed");
        return order;
    }

    private void add(ShopOrder order, ItemRequest request) {
        if (order.getItems().stream().anyMatch(i -> i.getProduct().getId().equals(request.productId()))) {
            throw conflict("Product is already in the cart; update the existing item instead");
        }
        order.addItem(approvedProduct(request.productId()), request.quantity());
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


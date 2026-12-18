package com.saravanjs.shop.dto;

import com.saravanjs.shop.entity.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class ShopDtos {
    private ShopDtos() {}

    public record ProductRequest(
            @NotBlank @Size(max = 40) String sku,
            @NotBlank @Size(max = 200) String name,
            @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal price) {}

    public record ProductResponse(Long id, String sku, String name, BigDecimal price, ApprovalFlag approvalFlag, String updatedBy, Instant updatedAt) {
        public static ProductResponse from(Product p) {
            return new ProductResponse(p.getId(), p.getSku(), p.getName(), p.getPrice(), p.getApprovalFlag(), p.getUpdatedBy(), p.getUpdatedAt());
        }
    }

    public record InventoryRequest(@NotNull @Positive Long productId,
                                   @NotNull @PositiveOrZero Integer quantity) {}
    public record InventoryUpdate(@NotNull @PositiveOrZero Integer quantity) {}
    public record InventoryResponse(Long id, Long productId, String sku, int quantity, ApprovalFlag approvalFlag, String updatedBy, Instant updatedAt) {
        public static InventoryResponse from(Inventory i) {
            return new InventoryResponse(i.getId(), i.getProduct().getId(), i.getProduct().getSku(), i.getQuantity(), i.getApprovalFlag(), i.getUpdatedBy(), i.getUpdatedAt());
        }
    }

    public record ItemRequest(@NotNull @Positive Long productId,
                              @NotNull @Positive Integer quantity) {}
    public record ItemUpdate(@NotNull @Positive Integer quantity) {}
    public record OrderRequest(@NotBlank @Size(max = 200) String customerName,
                               List<@NotNull @Valid ItemRequest> items) {}
    public record OrderUpdate(@NotBlank @Size(max = 200) String customerName) {}
    public record OrderStatusUpdate(@NotNull OrderStatus status) {}

    public record ItemResponse(Long id, Long productId, String productName,
                               int quantity, BigDecimal unitPrice, BigDecimal subtotal, String updatedBy, Instant updatedAt) {
        public static ItemResponse from(OrderItem i) {
            return new ItemResponse(i.getId(), i.getProduct().getId(), i.getProduct().getName(),
                    i.getQuantity(), i.getUnitPrice(), i.subtotal(), i.getUpdatedBy(), i.getUpdatedAt());
        }
    }

    public record OrderResponse(Long id, String customerName, OrderStatus status, ApprovalFlag approvalFlag, String updatedBy, Instant updatedAt,
                                Instant createdAt, List<ItemResponse> items, BigDecimal total) {
        public static OrderResponse from(ShopOrder o) {
            return new OrderResponse(o.getId(), o.getCustomerName(), o.getStatus(), o.getApprovalFlag(), o.getUpdatedBy(), o.getUpdatedAt(), o.getCreatedAt(),
                    o.getItems().stream().map(ItemResponse::from).toList(), o.total());
        }
    }
}


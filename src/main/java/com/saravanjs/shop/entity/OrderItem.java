package com.saravanjs.shop.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "items", uniqueConstraints =
        @UniqueConstraint(name = "uk_order_product", columnNames = {"order_id", "product_id"}))
public class OrderItem extends AuditableEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_flag", nullable = false, length = 12)
    private ApprovalFlag approvalFlag = ApprovalFlag.DRAFT;

    // DETAIL: foreign keys are owned by the item.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    @Getter(AccessLevel.NONE)
    private ShopOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false)
    @Setter
    private int quantity;

    // Snapshot the price when the item is added, independent of future catalog changes.
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    void detachFromOrder() { this.order = null; }

    OrderItem(ShopOrder order, Product product, int quantity) {
        this.order = order;
        this.product = product;
        this.quantity = quantity;
        this.unitPrice = product.getPrice();
    }

    public BigDecimal subtotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
    void approve() {
        approvalFlag = ApprovalFlag.APPROVED;
    }
}


package com.saravanjs.shop.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "orders")
public class ShopOrder extends AuditableEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_flag", nullable = false, length = 12)
    private ApprovalFlag approvalFlag = ApprovalFlag.DRAFT;

    @Column(nullable = false, length = 200)
    @Setter
    private String customerName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status = OrderStatus.DRAFT;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    // MASTER: one order owns many detail rows.
    // Deleting a draft deletes its items; deleting an item removes its database row.
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Getter(AccessLevel.NONE)
    private List<OrderItem> items = new ArrayList<>();

    public List<OrderItem> getItems() { return Collections.unmodifiableList(items); }
    public void approve() {
        approvalFlag = ApprovalFlag.APPROVED;
        status = OrderStatus.APPROVED;
        items.forEach(OrderItem::approve);
    }

    public void transitionTo(OrderStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new IllegalStateException("Invalid order status transition: " + status + " -> " + target);
        }
        status = target;
    }

    public ShopOrder(String customerName) {
        this.customerName = customerName;
    }

    public void addItem(Product product, int quantity) {
        items.add(new OrderItem(this, product, quantity));
    }

    public void removeItem(OrderItem item) {
        items.remove(item);
        item.detachFromOrder();
    }

    public BigDecimal total() {
        return items.stream()
                .map(OrderItem::subtotal)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }
}


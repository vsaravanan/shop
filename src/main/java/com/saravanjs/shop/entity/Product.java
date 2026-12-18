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
@Table(name = "products")
public class Product extends AuditableEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_flag", nullable = false, length = 12)
    private ApprovalFlag approvalFlag = ApprovalFlag.DRAFT;

    @Column(nullable = false, unique = true, length = 40)
    @Setter
    private String sku;
    @Column(nullable = false, length = 200)
    @Setter
    private String name;
    @Column(nullable = false, precision = 12, scale = 2)
    @Setter
    private BigDecimal price;

    public Product(String sku, String name, BigDecimal price) {
        this.sku = sku;
        this.name = name;
        this.price = price;
    }
    public void approve() {
        approvalFlag = ApprovalFlag.APPROVED;
    }
}


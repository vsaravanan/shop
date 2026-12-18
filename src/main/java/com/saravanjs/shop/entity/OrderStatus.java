package com.saravanjs.shop.entity;

public enum OrderStatus {
    DRAFT,
    APPROVED,
    PENDING,
    ON_HOLD,
    PROCESSING,
    COMPLETED,
    CANCELLED,
    FAILED,
    REFUNDED;

    public boolean canTransitionTo(OrderStatus target) {
        return switch (this) {
            // Approval is handled separately by the maker-checker workflow.
            case DRAFT -> target == CANCELLED;
            case APPROVED -> target == PENDING || target == ON_HOLD || target == PROCESSING
                    || target == CANCELLED || target == FAILED;
            case PENDING -> target == ON_HOLD || target == PROCESSING
                    || target == CANCELLED || target == FAILED;
            case ON_HOLD -> target == PENDING || target == CANCELLED || target == FAILED;
            case PROCESSING -> target == COMPLETED || target == CANCELLED || target == FAILED;
            case COMPLETED -> target == REFUNDED;
            case CANCELLED, FAILED, REFUNDED -> false;
        };
    }
}


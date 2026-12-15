package com.ordex.domain;

import java.util.EnumSet;
import java.util.Set;

/** Estados do pedido e máquina de transições permitidas. */
public enum OrderStatus {
    PENDING, PROCESSING, CONFIRMED, FAILED, CANCELLED;

    public Set<OrderStatus> allowedTargets() {
        return switch (this) {
            case PENDING -> EnumSet.of(PROCESSING, FAILED, CANCELLED);
            case PROCESSING -> EnumSet.of(CONFIRMED, FAILED, CANCELLED);
            case CONFIRMED -> EnumSet.of(CANCELLED);
            case FAILED, CANCELLED -> EnumSet.noneOf(OrderStatus.class);
        };
    }

    public boolean canTransitionTo(OrderStatus target) {
        return allowedTargets().contains(target);
    }

    public boolean isTerminal() {
        return allowedTargets().isEmpty();
    }
}

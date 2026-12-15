package com.ordex.exception;

import com.ordex.domain.OrderStatus;

public class InvalidStatusTransitionException extends RuntimeException {
    public InvalidStatusTransitionException(OrderStatus from, OrderStatus to) {
        super("Transição de status inválida: " + from + " -> " + to);
    }
}

package com.ordex.domain;

import static com.ordex.domain.OrderStatus.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OrderStatusTest {

    @ParameterizedTest
    @CsvSource({"PENDING,PROCESSING", "PENDING,CANCELLED", "PENDING,FAILED", "PROCESSING,CONFIRMED",
            "PROCESSING,FAILED", "PROCESSING,CANCELLED", "CONFIRMED,CANCELLED"})
    void allowsValidTransitions(OrderStatus from, OrderStatus to) {
        assertTrue(from.canTransitionTo(to));
    }

    @ParameterizedTest
    @CsvSource({"PENDING,CONFIRMED", "CONFIRMED,PENDING", "CONFIRMED,PROCESSING", "FAILED,PENDING",
            "FAILED,CANCELLED", "CANCELLED,PENDING", "CANCELLED,CONFIRMED"})
    void rejectsInvalidTransitions(OrderStatus from, OrderStatus to) {
        assertFalse(from.canTransitionTo(to));
    }

    @Test
    void terminalStates() {
        assertTrue(FAILED.isTerminal());
        assertTrue(CANCELLED.isTerminal());
        assertFalse(PENDING.isTerminal());
        assertFalse(CONFIRMED.isTerminal());
    }
}

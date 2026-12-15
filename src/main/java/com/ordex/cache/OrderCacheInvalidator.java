package com.ordex.cache;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;

/** Invalida o cache só depois do commit, evitando recarregar dados ainda não confirmados. */
@ApplicationScoped
public class OrderCacheInvalidator {

    private final OrderCache cache;

    public OrderCacheInvalidator(OrderCache cache) {
        this.cache = cache;
    }

    void onOrderChanged(@Observes(during = TransactionPhase.AFTER_SUCCESS) OrderChanged event) {
        cache.evict(event.orderId());
    }
}

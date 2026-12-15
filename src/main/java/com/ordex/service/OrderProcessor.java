package com.ordex.service;

import com.ordex.cache.OrderChanged;
import com.ordex.domain.OrderStatus;
import com.ordex.entity.Order;
import com.ordex.entity.ProcessedEvent;
import com.ordex.exception.OrderNotFoundException;
import com.ordex.exception.ProcessingFailedException;
import com.ordex.messaging.OrderEvent;
import com.ordex.repository.OrderRepository;
import com.ordex.repository.ProcessedEventRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

/** Processamento transacional e idempotente de um evento de pedido. */
@ApplicationScoped
public class OrderProcessor {

    private static final Logger LOG = Logger.getLogger(OrderProcessor.class);
    /** SKUs com este prefixo simulam falha de processamento (demonstra retry e DLQ). */
    static final String FAILURE_SKU_PREFIX = "FAIL-";

    private final OrderRepository orders;
    private final ProcessedEventRepository processed;
    private final Event<OrderChanged> changed;

    public OrderProcessor(OrderRepository orders, ProcessedEventRepository processed, Event<OrderChanged> changed) {
        this.orders = orders;
        this.processed = processed;
        this.changed = changed;
    }

    /**
     * A marca em processed_events e a mudança de status ocorrem na mesma transação:
     * ou ambas persistem, ou nenhuma (e o retry recomeça limpo).
     */
    @Transactional
    public void handle(OrderEvent event) {
        if (processed.findById(event.eventId()) != null) {
            LOG.infof("Evento %s já processado; ignorando duplicata", event.eventId());
            return;
        }
        // PK em event_id: se duas entregas simultâneas chegarem, só uma sobrevive ao flush.
        processed.persistAndFlush(new ProcessedEvent(event.eventId()));

        Order order = orders.findByIdOptional(event.orderId())
                .orElseThrow(() -> new OrderNotFoundException(event.orderId()));

        if (order.getStatus() != OrderStatus.PENDING) {
            LOG.infof("Pedido %s está %s; nada a processar", order.getId(), order.getStatus());
            return;
        }

        order.changeStatus(OrderStatus.PROCESSING);
        boolean shouldFail = order.getItems().stream().anyMatch(i -> i.getSku().startsWith(FAILURE_SKU_PREFIX));
        if (shouldFail) {
            throw new ProcessingFailedException("Falha simulada ao processar o pedido " + order.getId());
        }
        order.changeStatus(OrderStatus.CONFIRMED);
        changed.fire(new OrderChanged(order.getId()));
        LOG.infof("Pedido %s confirmado", order.getId());
    }

    /** Chamado quando os retries se esgotam. Executa em transação própria. */
    @Transactional
    public void markFailed(java.util.UUID orderId) {
        orders.findByIdOptional(orderId).ifPresent(order -> {
            if (order.getStatus().canTransitionTo(OrderStatus.FAILED)) {
                order.changeStatus(OrderStatus.FAILED);
                changed.fire(new OrderChanged(orderId));
                LOG.warnf("Pedido %s marcado como FAILED", orderId);
            }
        });
    }
}

package com.ordex.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordex.service.OrderProcessingService;
import com.ordex.service.OrderProcessor;
import io.smallrye.common.annotation.Blocking;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;

/**
 * Consome order.created. Retorno normal = ack. Exceção = nack sem requeue, e o RabbitMQ
 * encaminha a mensagem para a DLQ (ordex.order.created.dlq).
 */
@ApplicationScoped
public class OrderEventConsumer {

    private static final Logger LOG = Logger.getLogger(OrderEventConsumer.class);

    private final ObjectMapper mapper;
    private final OrderProcessingService processing;
    private final OrderProcessor processor;

    public OrderEventConsumer(ObjectMapper mapper, OrderProcessingService processing, OrderProcessor processor) {
        this.mapper = mapper;
        this.processing = processing;
        this.processor = processor;
    }

    @Incoming("order-created-in")
    @Blocking
    public void consume(Object payload) {
        OrderEvent event = parse(payload);
        try {
            processing.process(event);
        } catch (RuntimeException e) {
            LOG.errorf(e, "Processamento do evento %s falhou após retries; enviando para DLQ", event.eventId());
            markOrderFailed(event);
            throw e;
        }
    }

    private void markOrderFailed(OrderEvent event) {
        try {
            processor.markFailed(event.orderId());
        } catch (RuntimeException ex) {
            LOG.errorf(ex, "Não foi possível marcar o pedido %s como FAILED", event.orderId());
        }
    }

    private OrderEvent parse(Object payload) {
        String json = payload instanceof byte[] bytes ? new String(bytes, StandardCharsets.UTF_8) : payload.toString();
        try {
            return mapper.readValue(json, OrderEvent.class);
        } catch (Exception e) {
            // Mensagem venenosa: sem retry útil, vai direto para a DLQ.
            throw new IllegalArgumentException("Payload de evento inválido: " + json, e);
        }
    }
}

package com.ordex.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordex.cache.OrderCache;
import com.ordex.cache.OrderChanged;
import com.ordex.domain.OrderStatus;
import com.ordex.dto.*;
import com.ordex.entity.Order;
import com.ordex.entity.OutboxEvent;
import com.ordex.exception.ConflictException;
import com.ordex.exception.OrderNotFoundException;
import com.ordex.mapper.OrderMapper;
import com.ordex.messaging.EventTypes;
import com.ordex.messaging.OrderEvent;
import com.ordex.repository.OrderRepository;
import com.ordex.repository.OutboxRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jboss.logging.Logger;

@ApplicationScoped
@Transactional
public class OrderService {

    private static final Logger LOG = Logger.getLogger(OrderService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final OrderRepository orders;
    private final OutboxRepository outbox;
    private final OrderMapper mapper;
    private final OrderCache cache;
    private final ObjectMapper json;
    private final Event<OrderChanged> changed;

    public OrderService(OrderRepository orders, OutboxRepository outbox, OrderMapper mapper,
                        OrderCache cache, ObjectMapper json, Event<OrderChanged> changed) {
        this.orders = orders;
        this.outbox = outbox;
        this.mapper = mapper;
        this.cache = cache;
        this.json = json;
        this.changed = changed;
    }

    /** Cria o pedido e o evento de outbox na MESMA transação (consistência banco x mensageria). */
    public CreateResult create(CreateOrderRequest request, String idempotencyKey) {
        if (idempotencyKey != null) {
            Optional<Order> existing = orders.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                LOG.infof("Replay da Idempotency-Key; devolvendo pedido %s", existing.get().getId());
                return new CreateResult(mapper.toResponse(existing.get()), false);
            }
        }

        Order order = Order.create(request.customerName(), request.customerEmail(), idempotencyKey);
        request.items().forEach(i -> order.addItem(i.sku(), i.quantity(), i.unitPrice()));

        try {
            orders.persistAndFlush(order);
        } catch (PersistenceException e) {
            // Corrida entre duas requisições com a mesma Idempotency-Key (índice único).
            throw new ConflictException("Já existe uma requisição em andamento com esta Idempotency-Key.");
        }

        outbox.persist(newOutboxEvent(order.getId(), EventTypes.ORDER_CREATED));
        LOG.infof("Pedido %s criado", order.getId());
        return new CreateResult(mapper.toResponse(order), true);
    }

    public OrderResponse findById(UUID id) {
        Optional<OrderResponse> cached = cache.get(id);
        if (cached.isPresent()) {
            return cached.get();
        }
        Order order = orders.findByIdOptional(id).orElseThrow(() -> new OrderNotFoundException(id));
        OrderResponse response = mapper.toResponse(order);
        cache.put(response);
        return response;
    }

    public PageResponse<OrderResponse> list(OrderStatus status, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        long total = orders.countByStatus(status);
        List<OrderResponse> content = orders.listPage(status, safePage, safeSize).stream()
                .map(mapper::toResponse).toList();
        int totalPages = (int) Math.ceil((double) total / safeSize);
        return new PageResponse<>(content, safePage, safeSize, total, totalPages);
    }

    public OrderResponse updateStatus(UUID id, OrderStatus target) {
        Order order = orders.findByIdOptional(id).orElseThrow(() -> new OrderNotFoundException(id));
        order.changeStatus(target); // valida a máquina de estados
        if (target == OrderStatus.CANCELLED) {
            outbox.persist(newOutboxEvent(order.getId(), EventTypes.ORDER_CANCELLED));
        }
        changed.fire(new OrderChanged(id));
        LOG.infof("Pedido %s -> %s", id, target);
        return mapper.toResponse(order);
    }

    public OrderResponse cancel(UUID id) {
        return updateStatus(id, OrderStatus.CANCELLED);
    }

    private OutboxEvent newOutboxEvent(UUID orderId, String type) {
        UUID eventId = UUID.randomUUID();
        OrderEvent event = new OrderEvent(eventId, type, orderId, Instant.now());
        try {
            return OutboxEvent.of(eventId, orderId, type, json.writeValueAsString(event));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Falha ao serializar evento " + type, e);
        }
    }
}

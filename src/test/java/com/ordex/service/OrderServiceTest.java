package com.ordex.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordex.cache.OrderCache;
import com.ordex.cache.OrderChanged;
import com.ordex.domain.OrderStatus;
import com.ordex.dto.*;
import com.ordex.entity.Order;
import com.ordex.entity.OutboxEvent;
import com.ordex.exception.InvalidStatusTransitionException;
import com.ordex.exception.OrderNotFoundException;
import com.ordex.mapper.OrderMapper;
import com.ordex.messaging.EventTypes;
import com.ordex.repository.OrderRepository;
import com.ordex.repository.OutboxRepository;
import jakarta.enterprise.event.Event;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Teste unitário puro (sem Quarkus): todas as dependências são mocks do Mockito. */
class OrderServiceTest {

    private OrderRepository orders;
    private OutboxRepository outbox;
    private OrderCache cache;
    private Event<OrderChanged> changed;
    private OrderService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        orders = mock(OrderRepository.class);
        outbox = mock(OutboxRepository.class);
        cache = mock(OrderCache.class);
        changed = mock(Event.class);
        service = new OrderService(orders, outbox, new OrderMapper(), cache,
                new ObjectMapper().findAndRegisterModules(), changed);
    }

    private CreateOrderRequest request() {
        return new CreateOrderRequest("Ana", "ana@example.com", List.of(
                new OrderItemRequest("SKU-1", 2, new BigDecimal("10.50")),
                new OrderItemRequest("SKU-2", 1, new BigDecimal("4.00"))));
    }

    private Order pendingOrder() {
        Order o = Order.create("Ana", "ana@example.com", null);
        o.addItem("SKU-1", 1, new BigDecimal("10.00"));
        return o;
    }

    @Test
    void createPersistsOrderAndOutboxEventAndComputesTotal() {
        CreateResult result = service.create(request(), null);

        assertTrue(result.created());
        assertEquals(OrderStatus.PENDING, result.order().status());
        assertEquals(new BigDecimal("25.00"), result.order().totalAmount());
        verify(orders).persistAndFlush(any(Order.class));

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).persist(captor.capture());
        assertEquals(EventTypes.ORDER_CREATED, captor.getValue().getEventType());
        assertTrue(captor.getValue().getPayload().contains(result.order().id().toString()));
    }

    @Test
    void createWithKnownIdempotencyKeyReturnsExistingOrderWithoutSideEffects() {
        Order existing = pendingOrder();
        when(orders.findByIdempotencyKey("key-1")).thenReturn(Optional.of(existing));

        CreateResult result = service.create(request(), "key-1");

        assertFalse(result.created());
        assertEquals(existing.getId(), result.order().id());
        verify(orders, never()).persistAndFlush(any(Order.class));
        verifyNoInteractions(outbox);
    }

    @Test
    void findByIdReturnsCachedValueWithoutHittingDatabase() {
        UUID id = UUID.randomUUID();
        OrderResponse cached = new OrderMapper().toResponse(pendingOrder());
        when(cache.get(id)).thenReturn(Optional.of(cached));

        assertSame(cached, service.findById(id));
        verifyNoInteractions(orders);
    }

    @Test
    void findByIdPopulatesCacheOnMiss() {
        Order order = pendingOrder();
        when(cache.get(order.getId())).thenReturn(Optional.empty());
        when(orders.findByIdOptional(order.getId())).thenReturn(Optional.of(order));

        OrderResponse response = service.findById(order.getId());

        assertEquals(order.getId(), response.id());
        verify(cache).put(response);
    }

    @Test
    void findByIdThrowsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(cache.get(id)).thenReturn(Optional.empty());
        when(orders.findByIdOptional(id)).thenReturn(Optional.empty());

        assertThrows(OrderNotFoundException.class, () -> service.findById(id));
    }

    @Test
    void cancelPendingOrderEmitsEventAndInvalidatesCache() {
        Order order = pendingOrder();
        when(orders.findByIdOptional(order.getId())).thenReturn(Optional.of(order));

        OrderResponse response = service.cancel(order.getId());

        assertEquals(OrderStatus.CANCELLED, response.status());
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).persist(captor.capture());
        assertEquals(EventTypes.ORDER_CANCELLED, captor.getValue().getEventType());
        verify(changed).fire(new OrderChanged(order.getId()));
    }

    @Test
    void cancelFailedOrderIsRejected() {
        Order order = pendingOrder();
        order.changeStatus(OrderStatus.FAILED);
        when(orders.findByIdOptional(order.getId())).thenReturn(Optional.of(order));

        assertThrows(InvalidStatusTransitionException.class, () -> service.cancel(order.getId()));
        verifyNoInteractions(outbox);
    }

    @Test
    void listClampsPageSizeAndComputesTotalPages() {
        when(orders.countByStatus(null)).thenReturn(250L);
        when(orders.listPage(null, 0, 100)).thenReturn(List.of());

        PageResponse<OrderResponse> page = service.list(null, -5, 9999);

        assertEquals(0, page.page());
        assertEquals(100, page.size());
        assertEquals(3, page.totalPages());
        assertEquals(250L, page.totalElements());
    }
}

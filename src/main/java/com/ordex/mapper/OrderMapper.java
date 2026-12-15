package com.ordex.mapper;

import com.ordex.dto.OrderItemResponse;
import com.ordex.dto.OrderResponse;
import com.ordex.entity.Order;
import com.ordex.entity.OrderItem;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class OrderMapper {

    public OrderResponse toResponse(Order order) {
        return new OrderResponse(
                order.getId(),
                order.getCustomerName(),
                order.getCustomerEmail(),
                order.getStatus(),
                order.getTotalAmount(),
                order.getItems().stream().map(this::toResponse).toList(),
                order.getCreatedAt(),
                order.getUpdatedAt());
    }

    private OrderItemResponse toResponse(OrderItem item) {
        return new OrderItemResponse(item.getSku(), item.getQuantity(), item.getUnitPrice(), item.subtotal());
    }
}

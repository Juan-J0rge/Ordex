package com.ordex.repository;

import com.ordex.domain.OrderStatus;
import com.ordex.entity.Order;
import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import io.quarkus.panache.common.Page;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class OrderRepository implements PanacheRepositoryBase<Order, UUID> {

    public Optional<Order> findByIdempotencyKey(String key) {
        return find("idempotencyKey", key).firstResultOptional();
    }

    public List<Order> listPage(OrderStatus status, int page, int size) {
        Sort sort = Sort.descending("createdAt");
        var query = status == null ? findAll(sort) : find("status", sort, status);
        return query.page(Page.of(page, size)).list();
    }

    public long countByStatus(OrderStatus status) {
        return status == null ? count() : count("status", status);
    }
}

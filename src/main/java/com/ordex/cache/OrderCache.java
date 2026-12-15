package com.ordex.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordex.dto.OrderResponse;
import io.quarkus.redis.datasource.RedisDataSource;
import io.quarkus.redis.datasource.keys.KeyCommands;
import io.quarkus.redis.datasource.value.ValueCommands;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Cache-aside de pedidos no Redis, com TTL. Falhas do Redis nunca derrubam a API:
 * o cache degrada para "miss" e a consulta vai ao banco.
 */
@ApplicationScoped
public class OrderCache {

    private static final Logger LOG = Logger.getLogger(OrderCache.class);
    private static final String PREFIX = "ordex:order:";

    private final ValueCommands<String, String> values;
    private final KeyCommands<String> keys;
    private final ObjectMapper mapper;
    private final long ttlSeconds;

    public OrderCache(RedisDataSource redis, ObjectMapper mapper,
                      @ConfigProperty(name = "ordex.cache.order-ttl") Duration ttl) {
        this.values = redis.value(String.class);
        this.keys = redis.key();
        this.mapper = mapper;
        this.ttlSeconds = ttl.toSeconds();
    }

    public Optional<OrderResponse> get(UUID id) {
        try {
            String json = values.get(PREFIX + id);
            if (json == null) {
                return Optional.empty();
            }
            return Optional.of(mapper.readValue(json, OrderResponse.class));
        } catch (Exception e) {
            LOG.warnf(e, "Falha ao ler cache do pedido %s", id);
            return Optional.empty();
        }
    }

    public void put(OrderResponse order) {
        try {
            values.setex(PREFIX + order.id(), ttlSeconds, mapper.writeValueAsString(order));
        } catch (Exception e) {
            LOG.warnf(e, "Falha ao gravar cache do pedido %s", order.id());
        }
    }

    public void evict(UUID id) {
        try {
            keys.del(PREFIX + id);
        } catch (Exception e) {
            LOG.warnf(e, "Falha ao invalidar cache do pedido %s", id);
        }
    }
}

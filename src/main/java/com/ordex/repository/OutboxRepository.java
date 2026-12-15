package com.ordex.repository;

import com.ordex.entity.OutboxEvent;
import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class OutboxRepository implements PanacheRepositoryBase<OutboxEvent, UUID> {

    /**
     * Busca eventos pendentes travando as linhas com SKIP LOCKED: várias instâncias da
     * aplicação podem publicar em paralelo sem pegar o mesmo evento.
     */
    @SuppressWarnings("unchecked")
    public List<OutboxEvent> lockPending(int limit) {
        return getEntityManager()
                .createNativeQuery("SELECT * FROM outbox_events WHERE status = 'PENDING' "
                        + "ORDER BY created_at LIMIT :limit FOR UPDATE SKIP LOCKED", OutboxEvent.class)
                .setParameter("limit", limit)
                .getResultList();
    }
}

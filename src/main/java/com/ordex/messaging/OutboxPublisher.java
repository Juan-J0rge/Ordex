package com.ordex.messaging;

import com.ordex.entity.OutboxEvent;
import com.ordex.repository.OutboxRepository;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.reactive.messaging.MutinyEmitter;
import io.smallrye.reactive.messaging.rabbitmq.OutgoingRabbitMQMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Duration;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;
import org.jboss.logging.Logger;

/**
 * Relay do Outbox Pattern: lê eventos PENDING e publica no RabbitMQ.
 * Garantia at-least-once: se a aplicação cair entre publicar e marcar como PUBLISHED,
 * o evento é reenviado, e o consumidor idempotente descarta a duplicata.
 */
@ApplicationScoped
public class OutboxPublisher {

    private static final Logger LOG = Logger.getLogger(OutboxPublisher.class);

    @Inject
    @Channel("order-events-out")
    MutinyEmitter<String> emitter;

    @Inject
    OutboxRepository outbox;

    @ConfigProperty(name = "ordex.outbox.batch-size")
    int batchSize;

    @Scheduled(every = "{ordex.outbox.interval}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
            identity = "ordex-outbox-publisher")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> batch = outbox.lockPending(batchSize);
        for (OutboxEvent event : batch) {
            try {
                OutgoingRabbitMQMetadata metadata = new OutgoingRabbitMQMetadata.Builder()
                        .withRoutingKey(event.getEventType())
                        .build();
                Message<String> message = Message.of(event.getPayload(), Metadata.of(metadata));
                emitter.sendMessage(message).await().atMost(Duration.ofSeconds(10));
                event.markPublished();
                LOG.infof("Evento %s (%s) publicado", event.getId(), event.getEventType());
            } catch (Exception e) {
                event.markAttemptFailed();
                LOG.warnf(e, "Falha ao publicar evento %s; será tentado novamente", event.getId());
                break; // preserva a ordem: não pula para o próximo evento
            }
        }
    }
}

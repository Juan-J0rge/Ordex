package com.ordex.messaging;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordex.entity.OutboxEvent;
import com.ordex.entity.OutboxStatus;
import com.ordex.repository.OutboxRepository;
import com.ordex.repository.ProcessedEventRepository;
import com.ordex.service.OrderProcessingService;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;

/**
 * Fluxo ponta a ponta: API -> PostgreSQL (pedido + outbox) -> RabbitMQ -> consumidor -> status.
 * Usa PostgreSQL e RabbitMQ reais via Quarkus Dev Services (requer Docker).
 */
@QuarkusTest
class OrderPipelineIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(40);

    @Inject OutboxRepository outbox;
    @Inject ProcessedEventRepository processed;
    @Inject OrderProcessingService processing;
    @Inject ObjectMapper mapper;

    private String createOrder(String sku) {
        return given().contentType(ContentType.JSON)
                .body("""
                        {"customerName":"Flow","customerEmail":"flow@example.com",
                         "items":[{"sku":"%s","quantity":1,"unitPrice":9.90}]}
                        """.formatted(sku))
                .when().post("/api/v1/orders").then().statusCode(201).extract().path("id");
    }

    private String statusOf(String id) {
        return given().when().get("/api/v1/orders/" + id).then().statusCode(200).extract().path("status");
    }

    @Test
    void orderIsPublishedViaOutboxAndConfirmedAsynchronously() {
        String id = createOrder("OK-" + UUID.randomUUID());

        Awaitility.await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(500))
                .untilAsserted(() -> assertEquals("CONFIRMED", statusOf(id)));

        OutboxEvent event = QuarkusTransaction.requiringNew()
                .call(() -> outbox.find("aggregateId", UUID.fromString(id)).firstResult());
        assertEquals(OutboxStatus.PUBLISHED, event.getStatus());
        assertNotNull(event.getPublishedAt());
    }

    @Test
    void processingFailureExhaustsRetriesAndMarksOrderFailed() {
        String id = createOrder("FAIL-" + UUID.randomUUID());

        Awaitility.await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(500))
                .untilAsserted(() -> assertEquals("FAILED", statusOf(id)));
    }

    @Test
    void redeliveredEventIsProcessedOnlyOnce() throws Exception {
        String id = createOrder("DUP-" + UUID.randomUUID());
        Awaitility.await().atMost(TIMEOUT).pollInterval(Duration.ofMillis(500))
                .untilAsserted(() -> assertEquals("CONFIRMED", statusOf(id)));

        OutboxEvent stored = QuarkusTransaction.requiringNew()
                .call(() -> outbox.find("aggregateId", UUID.fromString(id)).firstResult());
        OrderEvent event = mapper.readValue(stored.getPayload(), OrderEvent.class);

        // Simula redelivery do broker (at-least-once): o segundo e o terceiro processamento são no-op.
        processing.process(event);
        processing.process(event);

        long rows = QuarkusTransaction.requiringNew().call(() -> processed.count("eventId", event.eventId()));
        assertEquals(1L, rows);
        given().when().get("/api/v1/orders/" + id).then().statusCode(200).body("status", equalTo("CONFIRMED"));
    }
}

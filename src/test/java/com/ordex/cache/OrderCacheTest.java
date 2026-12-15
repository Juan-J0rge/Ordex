package com.ordex.cache;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.*;

import com.ordex.dto.OrderResponse;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;

@QuarkusTest
class OrderCacheTest {

    @Inject
    OrderCache cache;

    private String create() {
        return given().contentType(ContentType.JSON)
                .body("""
                        {"customerName":"Cache","customerEmail":"c@example.com",
                         "items":[{"sku":"FAIL-NOT","quantity":1,"unitPrice":1.00}]}
                        """.replace("FAIL-NOT", "CACHE-" + UUID.randomUUID().toString().substring(0, 8)))
                .when().post("/api/v1/orders").then().statusCode(201).extract().path("id");
    }

    @Test
    void getPopulatesCacheAndCancelInvalidatesIt() {
        String id = create();
        UUID uuid = UUID.fromString(id);

        // Imediatamente após o create ainda não há entrada de cache (só o GET popula).
        given().when().get("/api/v1/orders/" + id).then().statusCode(200);
        assertTrue(cache.get(uuid).isPresent(), "GET deve popular o cache");

        given().when().post("/api/v1/orders/" + id + "/cancel").then().statusCode(200);
        Awaitility.await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertTrue(cache.get(uuid).isEmpty(), "cancelamento deve invalidar o cache"));
    }

    @Test
    void cacheServesPreviouslyStoredSnapshot() {
        String id = create();
        given().when().get("/api/v1/orders/" + id).then().statusCode(200);
        OrderResponse cached = cache.get(UUID.fromString(id)).orElseThrow();
        assertEquals(id, cached.id().toString());
    }
}

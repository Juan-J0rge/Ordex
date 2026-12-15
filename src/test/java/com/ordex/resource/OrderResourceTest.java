package com.ordex.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@QuarkusTest
class OrderResourceTest {

    static final String BASE = "/api/v1/orders";

    static String validBody(String sku) {
        return """
                {"customerName":"Ana Souza","customerEmail":"ana@example.com",
                 "items":[{"sku":"%s","quantity":2,"unitPrice":10.50},{"sku":"B-2","quantity":1,"unitPrice":4.00}]}
                """.formatted(sku);
    }

    static String createOrder(String sku) {
        return given().contentType(ContentType.JSON).body(validBody(sku))
                .when().post(BASE)
                .then().statusCode(201).extract().path("id");
    }

    @Test
    void createReturns201WithLocationAndComputedTotal() {
        given().contentType(ContentType.JSON).body(validBody("A-1"))
                .when().post(BASE)
                .then().statusCode(201)
                .header("Location", containsString(BASE + "/"))
                .body("id", notNullValue())
                .body("totalAmount", comparesEqualTo(25.00f))
                .body("items", hasSize(2));
    }

    @Test
    void createWithInvalidPayloadReturns400() {
        given().contentType(ContentType.JSON)
                .body("{\"customerName\":\"\",\"customerEmail\":\"nao-e-email\",\"items\":[]}")
                .when().post(BASE)
                .then().statusCode(400);
    }

    @Test
    void createWithInvalidItemReturns400() {
        given().contentType(ContentType.JSON)
                .body("{\"customerName\":\"Ana\",\"customerEmail\":\"a@b.com\",\"items\":[{\"sku\":\"X\",\"quantity\":0,\"unitPrice\":1}]}")
                .when().post(BASE)
                .then().statusCode(400);
    }

    @Test
    void getByIdReturnsOrderAndUnknownIdReturns404() {
        String id = createOrder("A-2");
        given().when().get(BASE + "/" + id).then().statusCode(200).body("id", equalTo(id));
        given().when().get(BASE + "/" + UUID.randomUUID()).then().statusCode(404).body("status", equalTo(404));
    }

    @Test
    void sameIdempotencyKeyReturnsSameOrder() {
        String key = "key-" + UUID.randomUUID();
        String first = given().contentType(ContentType.JSON).header("Idempotency-Key", key).body(validBody("IDEM-1"))
                .when().post(BASE).then().statusCode(201).extract().path("id");
        given().contentType(ContentType.JSON).header("Idempotency-Key", key).body(validBody("IDEM-1"))
                .when().post(BASE).then().statusCode(200).body("id", equalTo(first));
    }

    @Test
    void listSupportsPaginationAndStatusFilter() {
        for (int i = 0; i < 3; i++) {
            createOrder("PAGE-" + i);
        }
        given().queryParam("page", 0).queryParam("size", 2)
                .when().get(BASE)
                .then().statusCode(200)
                .body("content", hasSize(2))
                .body("size", equalTo(2))
                .body("totalElements", greaterThanOrEqualTo(3));

        // Pedidos recém-criados e cancelados ficam CANCELLED: o filtro só pode devolver esse status.
        String id = createOrder("CANCEL-FILTER");
        given().when().post(BASE + "/" + id + "/cancel").then().statusCode(200);
        given().queryParam("status", "CANCELLED")
                .when().get(BASE)
                .then().statusCode(200)
                .body("content.status", everyItem(equalTo("CANCELLED")))
                .body("content.id", hasItem(id));
    }

    @Test
    void cancelFollowsBusinessRules() {
        String id = createOrder("CANCEL-1");
        given().when().post(BASE + "/" + id + "/cancel").then().statusCode(200).body("status", equalTo("CANCELLED"));
        // Cancelar de novo (estado terminal) é uma transição inválida.
        given().when().post(BASE + "/" + id + "/cancel").then().statusCode(409);
    }

    @Test
    void invalidStatusTransitionReturns409() {
        String id = createOrder("TRANS-1");
        // PENDING -> CONFIRMED não é permitido diretamente.
        given().contentType(ContentType.JSON).body("{\"status\":\"CONFIRMED\"}")
                .when().patch(BASE + "/" + id + "/status")
                .then().statusCode(409).body("message", containsString("PENDING -> CONFIRMED"));
    }

    @Test
    void openApiAndHealthAreExposed() {
        given().when().get("/q/openapi").then().statusCode(200).body(containsString("ORDEX API"));
        given().when().get("/q/health/live").then().statusCode(200);
    }
}

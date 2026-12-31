package com.glow.inventoryservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers
class ReservationApiTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7");

    @LocalServerPort
    int port;

    RestClient http() {
        return RestClient.builder().baseUrl("http://localhost:" + port)
                .defaultStatusHandler(status -> true, (request, response) -> {})
                .build();
    }

    void stock(String sku, int available) {
        http().put().uri("/inventory/{sku}", sku).body(Map.of("available", available)).retrieve().toBodilessEntity();
    }

    int available(String sku) {
        return (int) http().get().uri("/inventory/{sku}", sku).retrieve().body(Map.class).get("available");
    }

    int reserve(String orderId, String sku, int qty) {
        return http().post().uri("/reservations").body(Map.of("orderId", orderId, "sku", sku, "qty", qty))
                .retrieve().toBodilessEntity().getStatusCode().value();
    }

    void act(String orderId, String action) {
        http().post().uri("/reservations/{id}/{action}", orderId, action).retrieve().toBodilessEntity();
    }

    @Test
    void reservingTakesStock() {
        stock("A", 3);

        assertThat(reserve("o-1", "A", 2)).isEqualTo(201);
        assertThat(available("A")).isEqualTo(1);
    }

    @Test
    void refusesWhenThereIsNotEnough() {
        stock("B", 1);

        assertThat(reserve("o-2", "B", 2)).isEqualTo(409);
        assertThat(available("B")).isEqualTo(1);
    }

    @Test
    void releasingGivesStockBack() {
        stock("C", 2);
        reserve("o-3", "C", 2);

        act("o-3", "release");

        assertThat(available("C")).isEqualTo(2);
    }

    @Test
    void aConfirmedReservationKeepsTheStock() {
        stock("D", 2);
        reserve("o-4", "D", 1);

        act("o-4", "confirm");

        assertThat(available("D")).isEqualTo(1);
    }
}

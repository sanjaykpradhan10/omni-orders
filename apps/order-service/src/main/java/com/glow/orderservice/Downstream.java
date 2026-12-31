package com.glow.orderservice;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Calls to inventory, payment and the OMS. */
@Component
class Downstream {

    private record Hold(String authId) {}

    private record OmsOrder(String omsOrderId) {}

    private final RestClient inventory;
    private final RestClient simulators;

    Downstream(@Value("${services.inventory}") String inventoryUrl,
            @Value("${services.simulators}") String simulatorsUrl,
            @Value("${services.read-timeout}") Duration readTimeout) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(readTimeout);
        inventory = RestClient.builder().requestFactory(factory).baseUrl(inventoryUrl).build();
        simulators = RestClient.builder().requestFactory(factory).baseUrl(simulatorsUrl).build();
    }

    void reserve(String orderId, String sku, int qty) {
        inventory.post().uri("/reservations").body(Map.of("orderId", orderId, "sku", sku, "qty", qty))
                .retrieve().toBodilessEntity();
    }

    void confirmReservation(String orderId) {
        inventory.post().uri("/reservations/{id}/confirm", orderId).retrieve().toBodilessEntity();
    }

    void releaseReservation(String orderId) {
        inventory.post().uri("/reservations/{id}/release", orderId).retrieve().toBodilessEntity();
    }

    /** No Idempotency-Key is sent. */
    String holdPayment(String orderId, BigDecimal amount) {
        return simulators.post().uri("/payments/holds").body(Map.of("orderRef", orderId, "amount", amount))
                .retrieve().body(Hold.class).authId();
    }

    void capture(String authId) {
        simulators.post().uri("/payments/{id}/capture", authId).retrieve().toBodilessEntity();
    }

    void releasePayment(String authId) {
        simulators.post().uri("/payments/{id}/release", authId).retrieve().toBodilessEntity();
    }

    String createOmsOrder(String orderId) {
        return simulators.post().uri("/oms/orders").body(Map.of("clientReference", orderId))
                .retrieve().body(OmsOrder.class).omsOrderId();
    }
}

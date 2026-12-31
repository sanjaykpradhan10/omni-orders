package com.glow.inventoryservice;

import java.util.Map;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class ReservationController {

    @Configuration
    @EnableScheduling
    static class Scheduling {}

    record ReserveRequest(String orderId, String sku, int qty) {}

    record Stock(int available) {}

    private final ReservationService reservations;

    ReservationController(ReservationService reservations) {
        this.reservations = reservations;
    }

    @PostMapping("/reservations")
    ResponseEntity<Map<String, String>> reserve(@RequestBody ReserveRequest r) {
        return reservations.reserve(r.orderId(), r.sku(), r.qty())
                ? ResponseEntity.status(HttpStatus.CREATED).body(Map.of("status", "RESERVED"))
                : ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("status", "SOLD_OUT"));
    }

    @PostMapping("/reservations/{orderId}/confirm")
    void confirm(@PathVariable String orderId) {
        reservations.confirm(orderId);
    }

    @PostMapping("/reservations/{orderId}/release")
    void release(@PathVariable String orderId) {
        reservations.release(orderId);
    }

    @GetMapping("/inventory/{sku}")
    Stock stock(@PathVariable String sku) {
        return new Stock(reservations.available(sku)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    @PutMapping("/inventory/{sku}")
    void setStock(@PathVariable String sku, @RequestBody Stock stock) {
        reservations.setStock(sku, stock.available());
    }
}

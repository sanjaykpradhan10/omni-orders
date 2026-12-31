package com.glow.simulators;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** State is in memory: restarting the simulators forgets it. */
@RestController
@RequestMapping("/payments")
class PaymentSimulator {

    record HoldRequest(String orderRef, BigDecimal amount) {}

    record Hold(String authId, String orderRef, BigDecimal amount, String status) {
        Hold as(String newStatus) {
            return new Hold(authId, orderRef, amount, newStatus);
        }
    }

    private final Chaos chaos;
    private final Map<String, Hold> holds = new ConcurrentHashMap<>();
    private final Map<String, String> authByKey = new ConcurrentHashMap<>();

    PaymentSimulator(Chaos chaos) {
        this.chaos = chaos;
    }

    /** Honours Idempotency-Key, if the caller sends one. */
    @PostMapping("/holds")
    Hold hold(@RequestHeader(name = "Idempotency-Key", required = false) String key, @RequestBody HoldRequest request) {
        chaos.before("payment");
        String authId = key == null ? newHold(request) : authByKey.computeIfAbsent(key, k -> newHold(request));
        chaos.after("payment");
        return holds.get(authId);
    }

    private String newHold(HoldRequest request) {
        String authId = "AUTH-" + UUID.randomUUID();
        holds.put(authId, new Hold(authId, request.orderRef(), request.amount(), "HELD"));
        return authId;
    }

    @PostMapping("/{authId}/capture")
    Hold capture(@PathVariable String authId) {
        return holds.computeIfPresent(authId, (id, hold) -> hold.as("CAPTURED"));
    }

    @PostMapping("/{authId}/release")
    Hold release(@PathVariable String authId) {
        return holds.computeIfPresent(authId, (id, hold) -> hold.as("RELEASED"));
    }

    @GetMapping("/holds")
    List<Hold> find(@RequestParam(required = false) String orderRef) {
        return holds.values().stream()
                .filter(h -> orderRef == null || h.orderRef().equals(orderRef))
                .toList();
    }
}

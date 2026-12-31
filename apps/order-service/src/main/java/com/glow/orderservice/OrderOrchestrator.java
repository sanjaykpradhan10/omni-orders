package com.glow.orderservice;

import com.glow.events.CanonicalOrder;
import com.glow.events.OrderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

/** Reserve, hold, send to the OMS; capture at shipment. */
@Service
class OrderOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(OrderOrchestrator.class);
    private static final int OMS_ATTEMPTS = 3;

    private final OrderStore orders;
    private final Downstream downstream;
    private final OrderEvents events;

    OrderOrchestrator(OrderStore orders, Downstream downstream, OrderEvents events) {
        this.orders = orders;
        this.downstream = downstream;
        this.events = events;
    }

    void place(CanonicalOrder received) {
        orders.save(received);
        String orderId = received.orderId();
        try {
            received.lines().forEach(line -> downstream.reserve(orderId, line.sku(), line.quantity()));
            var order = orders.find(orderId).orElseThrow();
            orders.authorized(orderId, downstream.holdPayment(orderId, order.total()));
        } catch (RestClientException e) {
            log.warn("order {} cancelled before the OMS: {}", orderId, e.getMessage());
            cancel(orderId);
            return;
        }
        submitToOms(orderId);
    }

    /** Treats a timeout as a failure: retries blindly, then gives up and releases the hold. */
    private void submitToOms(String orderId) {
        for (int attempt = 1; attempt <= OMS_ATTEMPTS; attempt++) {
            try {
                orders.accepted(orderId, downstream.createOmsOrder(orderId));
                events.statusChanged(orders.find(orderId).orElseThrow(), OrderStatus.CONFIRMED);
                return;
            } catch (HttpClientErrorException rejected) {
                log.warn("OMS rejected order {}", orderId);
                break;
            } catch (RestClientException e) {
                log.warn("OMS attempt {} failed for order {}: {}", attempt, orderId, e.getMessage());
            }
        }
        cancel(orderId);
    }

    private void cancel(String orderId) {
        var order = orders.find(orderId).orElseThrow();
        if (order.authId() != null) {
            downstream.releasePayment(order.authId());
        }
        downstream.releaseReservation(orderId);
        orders.status(orderId, "CANCELLED");
        events.statusChanged(order, OrderStatus.CANCELLED);
    }

    /** Applies every delivery: no inbox and no status guard. */
    void shipped(String orderId) {
        var order = orders.find(orderId).orElseThrow();
        downstream.capture(order.authId());
        downstream.confirmReservation(orderId);
        orders.status(orderId, "SHIPPED");
        events.statusChanged(order, OrderStatus.SHIPPED);
        events.email(order, "order-shipped");
    }

    void returned(String orderId) {
        var order = orders.find(orderId).orElseThrow();
        orders.status(orderId, "RETURNED");
        events.statusChanged(order, OrderStatus.RETURNED);
    }
}

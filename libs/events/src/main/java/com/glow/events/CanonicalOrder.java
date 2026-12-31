package com.glow.events;

import java.math.BigDecimal;
import java.util.List;

/** The partner-independent order. */
public record CanonicalOrder(
        String orderId, String channel, String channelOrderId, String memberId, List<Line> lines) {

    public record Line(String sku, int quantity, BigDecimal unitPrice) {}
}

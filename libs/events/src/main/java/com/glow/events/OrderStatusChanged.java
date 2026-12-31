package com.glow.events;

import java.math.BigDecimal;

public record OrderStatusChanged(
        String orderId, String channel, String channelOrderId, String memberId, OrderStatus status, BigDecimal total) {}

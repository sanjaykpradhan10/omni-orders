package com.glow.orderservice;

import com.glow.events.CanonicalOrder;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class OrderStore {

    record Order(String orderId, String channel, String channelOrderId, String memberId, String status,
            BigDecimal total, String authId, String omsOrderId) {}

    private static final String SELECT = """
            SELECT order_id, channel, channel_order_id, member_id, status, total, auth_id, oms_order_id
            FROM orders""";

    private final JdbcClient jdbc;

    OrderStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A redelivered event overwrites the row and the whole flow runs again. */
    void save(CanonicalOrder order) {
        BigDecimal total = order.lines().stream()
                .map(l -> l.unitPrice().multiply(BigDecimal.valueOf(l.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        jdbc.sql("""
                INSERT INTO orders (order_id, channel, channel_order_id, member_id, status, total)
                VALUES (?, ?, ?, ?, 'RECEIVED', ?)
                ON CONFLICT (order_id) DO UPDATE SET status = 'RECEIVED', updated_at = now()""")
                .params(order.orderId(), order.channel(), order.channelOrderId(), order.memberId(), total)
                .update();
    }

    Optional<Order> find(String orderId) {
        return jdbc.sql(SELECT + " WHERE order_id = ?").param(orderId).query(Order.class).optional();
    }

    List<Order> findByChannelOrderId(String channelOrderId) {
        return jdbc.sql(SELECT + " WHERE channel_order_id = ?").param(channelOrderId).query(Order.class).list();
    }

    void status(String orderId, String status) {
        jdbc.sql("UPDATE orders SET status = ?, updated_at = now() WHERE order_id = ?")
                .params(status, orderId).update();
    }

    void authorized(String orderId, String authId) {
        jdbc.sql("UPDATE orders SET auth_id = ? WHERE order_id = ?").params(authId, orderId).update();
    }

    void accepted(String orderId, String omsOrderId) {
        jdbc.sql("UPDATE orders SET oms_order_id = ?, status = 'OMS_ACCEPTED', updated_at = now() WHERE order_id = ?")
                .params(omsOrderId, orderId).update();
    }
}

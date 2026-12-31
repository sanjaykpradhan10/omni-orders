package com.glow.inventoryservice;

import java.time.Duration;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
class ReservationService {

    private final JdbcClient jdbc;
    private final Duration raceWindow;

    ReservationService(JdbcClient jdbc, @Value("${inventory.race-window}") Duration raceWindow) {
        this.jdbc = jdbc;
        this.raceWindow = raceWindow;
    }

    /** Reads the stock, then writes it: two buyers can both see the last unit. */
    boolean reserve(String orderId, String sku, int qty) {
        int available = available(sku).orElse(0);
        if (available < qty) {
            return false;
        }
        pause();
        setStock(sku, available - qty);
        jdbc.sql("""
                INSERT INTO reservation (order_id, sku, qty, status, expires_at)
                VALUES (?, ?, ?, 'RESERVED', now() + interval '15 minutes')""")
                .params(orderId, sku, qty).update();
        return true;
    }

    void confirm(String orderId) {
        jdbc.sql("UPDATE reservation SET status = 'CONFIRMED' WHERE order_id = ?").param(orderId).update();
    }

    /** Gives the units back without checking the current status, so twice adds them twice. */
    void release(String orderId) {
        jdbc.sql("SELECT id FROM reservation WHERE order_id = ?").param(orderId)
                .query(Long.class).list().forEach(this::releaseReservation);
    }

    @Scheduled(fixedDelayString = "PT1M")
    void releaseExpired() {
        jdbc.sql("SELECT id FROM reservation WHERE status = 'RESERVED' AND expires_at < now()")
                .query(Long.class).list().forEach(this::releaseReservation);
    }

    private void releaseReservation(long id) {
        jdbc.sql("""
                UPDATE inventory i SET available = i.available + r.qty
                FROM reservation r WHERE r.id = ? AND i.sku = r.sku""")
                .param(id).update();
        jdbc.sql("UPDATE reservation SET status = 'RELEASED' WHERE id = ?").param(id).update();
    }

    Optional<Integer> available(String sku) {
        return jdbc.sql("SELECT available FROM inventory WHERE sku = ?").param(sku).query(Integer.class).optional();
    }

    void setStock(String sku, int available) {
        jdbc.sql("""
                INSERT INTO inventory (sku, available) VALUES (?, ?)
                ON CONFLICT (sku) DO UPDATE SET available = excluded.available""")
                .params(sku, available).update();
    }

    /** Widens the gap between read and write so the race is easy to reproduce. */
    private void pause() {
        try {
            Thread.sleep(raceWindow);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

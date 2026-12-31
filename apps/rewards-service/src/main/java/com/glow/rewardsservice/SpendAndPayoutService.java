package com.glow.rewardsservice;

import com.glow.events.OrderStatus;
import com.glow.events.OrderStatusChanged;
import com.glow.events.PayoutResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
class SpendAndPayoutService {

    private record Due(String enrollmentId, String memberId, BigDecimal amount) {}

    private final JdbcClient jdbc;
    private final MemberDirectory directory;
    private final RewardsEvents events;

    SpendAndPayoutService(JdbcClient jdbc, MemberDirectory directory, RewardsEvents events) {
        this.jdbc = jdbc;
        this.directory = directory;
        this.events = events;
    }

    /** Every delivery is counted: a redelivered order adds its total again. */
    void track(OrderStatusChanged change, Instant at) {
        if (change.status() != OrderStatus.CONFIRMED && change.status() != OrderStatus.RETURNED) {
            return;
        }
        BigDecimal delta = change.status() == OrderStatus.CONFIRMED ? change.total() : change.total().negate();
        jdbc.sql("""
                UPDATE tracking.reward_tracking t SET
                    tracked_spend = t.tracked_spend + :delta,
                    target_reached_at = CASE WHEN t.tracked_spend + :delta >= o.spend_target
                                             THEN coalesce(t.target_reached_at, now()) END
                FROM catalog.offer o
                WHERE o.offer_id = t.offer_id
                  AND t.member_id = :member
                  AND t.payout_status = 'PENDING'
                  AND :day BETWEEN o.window_start AND o.window_end""")
                .param("delta", delta)
                .param("member", change.memberId())
                .param("day", LocalDate.ofInstant(at, ZoneOffset.UTC))
                .update();
    }

    @Scheduled(cron = "0 0 6 * * *", zone = "UTC")
    void payDueToday() {
        pay(LocalDate.now(ZoneOffset.UTC));
    }

    /** Reads, publishes, then marks: two runs at once can both publish. */
    void pay(LocalDate asOf) {
        List<Due> due = jdbc.sql("""
                SELECT t.enrollment_id, t.member_id, r.amount
                FROM tracking.reward_tracking t
                JOIN catalog.offer o ON o.offer_id = t.offer_id
                JOIN catalog.reward r ON r.offer_id = o.offer_id
                WHERE t.payout_status = 'PENDING' AND t.tracked_spend >= o.spend_target AND o.payout_date <= ?""")
                .param(asOf).query(Due.class).list();
        for (Due d : due) {
            if (directory.lookup(d.memberId()).goodStanding()) {
                events.payoutRequest(d.enrollmentId(), d.memberId(), d.amount());
                jdbc.sql("UPDATE tracking.reward_tracking SET payout_status = 'REQUESTED' WHERE enrollment_id = ?")
                        .param(d.enrollmentId()).update();
            }
        }
    }

    void paid(PayoutResult result) {
        jdbc.sql("""
                UPDATE tracking.reward_tracking SET payout_status = ?, paid_at = now()
                WHERE enrollment_id = ?""")
                .params(result.status(), result.enrollmentId()).update();
        jdbc.sql("SELECT member_id FROM tracking.reward_tracking WHERE enrollment_id = ?")
                .param(result.enrollmentId()).query(String.class).optional()
                .ifPresent(member -> events.email(member, "payout-sent"));
    }
}

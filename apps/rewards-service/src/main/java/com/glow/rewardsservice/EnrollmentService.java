package com.glow.rewardsservice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
class EnrollmentService {

    record Offer(String offerId, String name, BigDecimal spendTarget, LocalDate windowStart, LocalDate windowEnd,
            LocalDate payoutDate) {}

    record Eligibility(boolean eligible, String reason) {}

    record Enrollment(String enrollmentId, String status, BigDecimal trackedSpend, String payoutStatus) {}

    private final JdbcClient jdbc;
    private final MemberDirectory directory;
    private final RewardsEvents events;

    EnrollmentService(JdbcClient jdbc, MemberDirectory directory, RewardsEvents events) {
        this.jdbc = jdbc;
        this.directory = directory;
        this.events = events;
    }

    List<Offer> offers(String memberId) {
        return jdbc.sql("""
                SELECT o.* FROM catalog.offer o
                JOIN assignment.audience a ON a.offer_id = o.offer_id
                WHERE a.member_id = ?""")
                .param(memberId).query(Offer.class).list();
    }

    Eligibility eligibility(String memberId, String offerId) {
        boolean inAudience = offers(memberId).stream().anyMatch(o -> o.offerId().equals(offerId));
        return inAudience ? new Eligibility(true, null) : new Eligibility(false, "NOT_IN_AUDIENCE");
    }

    /**
     * Plain sequential writes: a repeat enrolls twice, and a failure part-way leaves the earlier
     * steps in place.
     */
    Enrollment enroll(String memberId, String offerId) {
        directory.lookup(memberId);
        if (!eligibility(memberId, offerId).eligible()) {
            throw new IllegalStateException("NOT_ELIGIBLE: " + memberId);
        }
        String id = UUID.randomUUID().toString();
        jdbc.sql("INSERT INTO assignment.offer_enrollment (enrollment_id, member_id, offer_id, status) VALUES (?, ?, ?, 'ENROLLED')")
                .params(id, memberId, offerId).update();
        jdbc.sql("INSERT INTO catalog.registration (enrollment_id, member_id, offer_id) VALUES (?, ?, ?)")
                .params(id, memberId, offerId).update();
        jdbc.sql("INSERT INTO tracking.reward_tracking (enrollment_id, member_id, offer_id) VALUES (?, ?, ?)")
                .params(id, memberId, offerId).update();
        events.email(memberId, "enrollment-welcome");
        return new Enrollment(id, "ENROLLED", BigDecimal.ZERO, "PENDING");
    }

    Enrollment enrollment(String memberId, String offerId) {
        return jdbc.sql("""
                SELECT e.enrollment_id, e.status, t.tracked_spend, t.payout_status
                FROM assignment.offer_enrollment e
                JOIN tracking.reward_tracking t ON t.enrollment_id = e.enrollment_id
                WHERE e.member_id = ? AND e.offer_id = ?
                ORDER BY e.enrolled_at LIMIT 1""")
                .params(memberId, offerId).query(Enrollment.class).optional().orElse(null);
    }
}

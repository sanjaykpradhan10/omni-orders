package com.glow.simulators;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The partners' status endpoints and the two member directories. */
@RestController
class PartnerAndMemberSimulator {

    record StatusUpdate(String partner, Map<String, Object> update) {}

    record Member(String memberId, boolean goodStanding) {}

    private static final Set<String> RECENT = Set.of("M1", "M2", "M3", "M4", "M5", "M9");
    private static final String OLD_MEMBER = "M-OLD";

    private final Chaos chaos;
    private final List<StatusUpdate> updates = new CopyOnWriteArrayList<>();

    PartnerAndMemberSimulator(Chaos chaos) {
        this.chaos = chaos;
    }

    @PostMapping("/partners/{partner}/status")
    void receive(@PathVariable String partner, @RequestBody Map<String, Object> update) {
        chaos.before("partner:" + partner);
        updates.add(new StatusUpdate(partner, update));
    }

    @GetMapping("/partners/{partner}/statuses")
    List<StatusUpdate> statuses(@PathVariable String partner) {
        return updates.stream().filter(u -> u.partner().equals(partner)).toList();
    }

    /** Only holds members who joined in the last three years. */
    @GetMapping("/members/recent/{memberId}")
    Member recent(@PathVariable String memberId) {
        return require(RECENT.contains(memberId), memberId);
    }

    @GetMapping("/members/legacy/{memberId}")
    Member legacy(@PathVariable String memberId) {
        return require(RECENT.contains(memberId) || OLD_MEMBER.equals(memberId), memberId);
    }

    private static Member require(boolean known, String memberId) {
        if (!known) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return new Member(memberId, true);
    }
}

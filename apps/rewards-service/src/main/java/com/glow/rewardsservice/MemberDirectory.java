package com.glow.rewardsservice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Only asks the recent-member directory, so long-standing members are "not found". */
@Component
class MemberDirectory {

    record Member(String memberId, boolean goodStanding) {}

    static class MemberNotFound extends RuntimeException {
        MemberNotFound(String memberId) {
            super("MEMBER_NOT_FOUND: " + memberId);
        }
    }

    private final RestClient directory;

    MemberDirectory(@Value("${services.simulators}") String url) {
        this.directory = RestClient.create(url);
    }

    Member lookup(String memberId) {
        try {
            return directory.get().uri("/members/recent/{id}", memberId).retrieve().body(Member.class);
        } catch (HttpClientErrorException.NotFound e) {
            throw new MemberNotFound(memberId);
        }
    }
}

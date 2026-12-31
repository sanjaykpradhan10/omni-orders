package com.glow.rewardsservice;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;

/** One-time load of marketing's target file. Member IDs are not checked against any directory. */
@Component
class AudienceIngestion implements ApplicationRunner {

    @Configuration
    @EnableScheduling
    static class Scheduling {}

    private final JdbcClient jdbc;

    AudienceIngestion(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (jdbc.sql("SELECT count(*) FROM assignment.audience").query(Integer.class).single() > 0) {
            return;
        }
        new ClassPathResource("audience.csv").getContentAsString(StandardCharsets.UTF_8).lines().skip(1)
                .map(line -> line.split(","))
                .forEach(f -> jdbc.sql("INSERT INTO assignment.audience (member_id, offer_id, source_file) VALUES (?, ?, 'audience.csv')")
                        .params(f[0], f[1]).update());
    }
}

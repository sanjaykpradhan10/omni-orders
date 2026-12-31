package com.glow.simulators;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Failure switches, so every failure scenario can be triggered on demand. */
@RestController
@RequestMapping("/chaos")
class Chaos {

    enum Mode {
        DELAY,
        FAIL,
        DECLINE,
        REJECT,
        /** Does the work, then answers too late for the caller. */
        COMMIT_THEN_DROP_RESPONSE,
        /** Answers too late and does no work. */
        DROP_BEFORE_COMMIT,
        SLOW
    }

    record Switch(String target, Mode mode, Long delayMs) {}

    private final Map<String, Switch> switches = new ConcurrentHashMap<>();

    @PostMapping
    Switch set(@RequestBody Switch s) {
        switches.put(s.target(), s);
        return s;
    }

    @DeleteMapping
    void clear() {
        switches.clear();
    }

    private boolean is(String target, Mode mode) {
        Switch s = switches.get(target);
        return s != null && s.mode() == mode;
    }

    /** Call before doing the work. */
    void before(String target) {
        if (is(target, Mode.FAIL)) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
        if (is(target, Mode.DECLINE)) {
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED);
        }
        if (is(target, Mode.REJECT)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        if (is(target, Mode.DELAY) || is(target, Mode.SLOW)) {
            sleep(switches.get(target));
        }
        if (is(target, Mode.DROP_BEFORE_COMMIT)) {
            sleep(switches.get(target));
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT);
        }
    }

    /** Call after the work is saved, before replying. */
    void after(String target) {
        if (is(target, Mode.COMMIT_THEN_DROP_RESPONSE)) {
            sleep(switches.get(target));
        }
    }

    private static void sleep(Switch s) {
        try {
            Thread.sleep(s.delayMs() == null ? 5000 : s.delayMs());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

package com.glow.events;

import java.math.BigDecimal;

public record PayoutRequest(String enrollmentId, String memberId, BigDecimal amount) {}

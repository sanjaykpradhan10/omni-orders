package com.glow.events;

public record Notification(String dedupeKey, String template, String memberId) {}

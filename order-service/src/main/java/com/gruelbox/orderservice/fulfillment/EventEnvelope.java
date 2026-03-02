package com.gruelbox.orderservice.fulfillment;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Stable, language-agnostic event envelope. All fields use simple types (primitives, strings,
 * maps) to make the payload easy to consume by downstream services regardless of language.
 */
public record EventEnvelope(
    UUID eventId,
    String eventType,
    String aggregateType,
    UUID aggregateId,
    Instant occurredAt,
    String tenantId,
    Map<String, Object> payload,
    int schemaVersion) {}

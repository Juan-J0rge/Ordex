package com.ordex.messaging;

import java.time.Instant;
import java.util.UUID;

public record OrderEvent(UUID eventId, String type, UUID orderId, Instant occurredAt) {
}

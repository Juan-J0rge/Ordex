package com.ordex.messaging;

/** Os tipos de evento são também as routing keys do exchange ordex.orders. */
public final class EventTypes {
    public static final String ORDER_CREATED = "order.created";
    public static final String ORDER_CANCELLED = "order.cancelled";

    private EventTypes() {
    }
}

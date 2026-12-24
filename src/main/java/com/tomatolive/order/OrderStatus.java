package com.tomatolive.order;

public enum OrderStatus {
    PLACED("OrderCreated"),
    ACCEPTED("OrderAccepted"),
    READY("OrderReady"),
    PICKED_UP("OrderPickedUp"),
    DELIVERED("OrderDelivered"),
    CANCELLED("OrderCancelled");

    private final String eventType;

    OrderStatus(String eventType) {
        this.eventType = eventType;
    }

    public boolean isFinal() {
        return this == DELIVERED || this == CANCELLED;
    }

    /** Name of the event published when an order enters this status. */
    public String eventType() {
        return eventType;
    }
}

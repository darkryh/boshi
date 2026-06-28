package com.ead.boshi.domain

enum class DeliveryStatus {
    Queued,
    Delivering,
    Delivered,
    TemporarilyFailed,
    PermanentlyFailed,
    Cancelled;

    val isTerminal: Boolean
        get() = this == Delivered || this == PermanentlyFailed || this == Cancelled
}

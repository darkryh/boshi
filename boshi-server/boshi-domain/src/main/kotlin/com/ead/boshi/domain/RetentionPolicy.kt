package com.ead.boshi.domain

data class RetentionPolicy(
    val messageBodyDays: Int = 14,
    val deliveryAttemptDays: Int = 90,
    val permanentlyFailedDays: Int = 30
) {
    init {
        require(messageBodyDays > 0) { "messageBodyDays must be > 0" }
        require(deliveryAttemptDays > 0) { "deliveryAttemptDays must be > 0" }
        require(permanentlyFailedDays > 0) { "permanentlyFailedDays must be > 0" }
    }
}

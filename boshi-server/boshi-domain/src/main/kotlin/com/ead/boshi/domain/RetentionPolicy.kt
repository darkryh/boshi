package com.ead.boshi.domain

data class RetentionPolicy(
    val messageBodyDays: Int = 14,
    val deliveryAttemptDays: Int = 90,
    val terminalRecipientDays: Int = 30
) {
    init {
        require(messageBodyDays > 0) { "messageBodyDays must be > 0" }
        require(deliveryAttemptDays > 0) { "deliveryAttemptDays must be > 0" }
        require(terminalRecipientDays > 0) { "terminalRecipientDays must be > 0" }
    }
}

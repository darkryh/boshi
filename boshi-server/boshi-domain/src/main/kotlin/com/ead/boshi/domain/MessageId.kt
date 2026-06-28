package com.ead.boshi.domain

@JvmInline
value class MessageId(val value: String) {
    init {
        require(value.isNotBlank()) { "Message ID cannot be blank" }
        require(value.length <= 255) { "Message ID cannot exceed 255 characters" }
    }
}

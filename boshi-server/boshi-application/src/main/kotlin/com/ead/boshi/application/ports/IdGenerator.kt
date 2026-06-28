package com.ead.boshi.application.ports

import com.ead.boshi.domain.MessageId

interface IdGenerator {
    fun nextMessageId(): MessageId
}

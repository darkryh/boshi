package com.ead.boshi.application.util

import com.ead.boshi.application.ports.IdGenerator
import com.ead.boshi.domain.MessageId
import io.github.darkryh.katalyst.core.component.Component
import java.util.UUID

class UuidMessageIdGenerator : IdGenerator, Component {
    override fun nextMessageId(): MessageId = MessageId(UUID.randomUUID().toString())
}

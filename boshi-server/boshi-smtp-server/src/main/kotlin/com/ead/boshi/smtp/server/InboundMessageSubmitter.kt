package com.ead.boshi.smtp.server

import com.ead.boshi.application.usecases.SubmitEmailCommand
import com.ead.boshi.application.usecases.SubmitEmailUseCase
import io.github.darkryh.katalyst.core.component.Component

interface InboundMessageSubmitter {
    suspend fun submit(command: SubmitEmailCommand): String
}

class ApplicationInboundMessageSubmitter(
    private val submitEmailUseCase: SubmitEmailUseCase
) : InboundMessageSubmitter, Component {
    override suspend fun submit(command: SubmitEmailCommand): String =
        submitEmailUseCase.execute(command).messageId
}

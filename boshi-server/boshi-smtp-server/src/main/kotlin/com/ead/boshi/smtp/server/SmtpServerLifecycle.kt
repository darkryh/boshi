package com.ead.boshi.smtp.server

import io.github.darkryh.katalyst.ktor.extension.ktInject
import io.github.darkryh.katalyst.ktor.middleware.katalystMiddleware
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopping

/** Closes the SMTP listener before Katalyst tears down the dependency container. */
fun Application.smtpServerLifecycle() = katalystMiddleware {
    val runtime = ktInject<SmtpServerRuntime>().value
    application.monitor.subscribe(ApplicationStopping) {
        runtime.stop()
    }
}

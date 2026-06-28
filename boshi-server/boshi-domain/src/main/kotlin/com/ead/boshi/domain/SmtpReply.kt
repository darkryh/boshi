package com.ead.boshi.domain

data class SmtpReply(
    val code: Int?,
    val text: String
) {
    val isSuccess: Boolean get() = code != null && code in 200..299
    val isTemporaryFailure: Boolean get() = code != null && code in 400..499
    val isPermanentFailure: Boolean get() = code != null && code in 500..599

    fun failureKind(): DeliveryFailureKind = when {
        isTemporaryFailure -> DeliveryFailureKind.TemporarySmtpFailure
        isPermanentFailure -> DeliveryFailureKind.PermanentSmtpFailure
        else -> DeliveryFailureKind.Unknown
    }

    companion object {
        fun parse(raw: String): SmtpReply {
            val firstLine = raw.lineSequence().firstOrNull().orEmpty()
            val code = firstLine.take(3).toIntOrNull()
            return SmtpReply(code = code, text = raw)
        }
    }
}

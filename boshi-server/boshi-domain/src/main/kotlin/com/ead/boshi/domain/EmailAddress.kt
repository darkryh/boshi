package com.ead.boshi.domain

private val emailPattern = Regex(
    "^[a-zA-Z0-9.!#\$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*$"
)

@JvmInline
value class EmailAddress private constructor(val value: String) {
    val domain: String get() = value.substringAfterLast("@")

    companion object {
        fun parse(raw: String): EmailAddress {
            val normalized = raw.trim().lowercase()
            if (normalized.isBlank() || normalized.length > 254 || !emailPattern.matches(normalized)) {
                throw InvalidEmailAddressException(raw)
            }
            return EmailAddress(normalized)
        }
    }
}

package com.ead.boshi.domain

sealed class BoshiDomainException(message: String) : RuntimeException(message)

class InvalidEmailAddressException(raw: String) : BoshiDomainException("Invalid email address: $raw")

class MessageNotFoundException(messageId: String) : BoshiDomainException("Message not found: $messageId")

class MessageIdRequiredException : BoshiDomainException("Message ID is required")

class UnauthorizedApiKeyException : BoshiDomainException("Invalid or missing API key")

class UnauthorizedAdminApiKeyException : BoshiDomainException("Invalid or missing admin API key")

class SenderDomainNotVerifiedException(domain: String) : BoshiDomainException(
    "Sender domain is not verified: $domain"
)

class IdempotencyKeyReusedException(key: String) : BoshiDomainException(
    "Idempotency key '$key' was already used for a different email"
)

class RecipientNotFoundException(id: Long) : BoshiDomainException("Recipient not found: $id")

class DeliveryConfigurationException(message: String) : BoshiDomainException(message)

class DnsResolutionException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

package com.ead.boshi.domain

sealed class BoshiDomainException(message: String) : RuntimeException(message)

class InvalidEmailAddressException(raw: String) : BoshiDomainException("Invalid email address: $raw")

class MessageNotFoundException(messageId: String) : BoshiDomainException("Message not found: $messageId")

class MessageIdRequiredException : BoshiDomainException("Message ID is required")

class RecipientNotFoundException(id: Long) : BoshiDomainException("Recipient not found: $id")

class DeliveryConfigurationException(message: String) : BoshiDomainException(message)

class DnsResolutionException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

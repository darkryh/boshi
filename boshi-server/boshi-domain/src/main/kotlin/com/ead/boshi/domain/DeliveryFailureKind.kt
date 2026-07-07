package com.ead.boshi.domain

enum class DeliveryFailureKind {
    DnsFailure,
    ConnectionFailure,
    Timeout,
    TemporarySmtpFailure,
    PermanentSmtpFailure,
    PolicyRejected,
    InvalidRecipient,
    AuthenticationFailure,
    Suppressed,
    DomainThrottled,
    Unknown
}

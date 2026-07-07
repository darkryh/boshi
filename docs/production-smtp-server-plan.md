# Boshi Production SMTP Server Plan

## Objective

Boshi is a production-oriented email delivery backend built on Katalyst. The long-term base must keep the domain workflow stable while allowing delivery, storage, HTTP APIs, DNS, scheduling, and operations to evolve independently.

This project has no public release yet, so breaking changes are allowed. The architecture should therefore favor clean module boundaries over preserving the prototype layout.

For the next production-hardening pass, including breaking API/schema changes, MIME correctness, DKIM, queue leases, throttling, and inbound SMTP safety, see [Boshi Production Email Hardening Plan](production-email-hardening-plan.md).

## Non-Goals

- Do not build full user/session authentication. Boshi uses one configured bearer API key.
- Do not implement authenticated relay delivery. Boshi is a real SMTP/MTA-style server and delivers directly to recipient MX hosts.
- Do not expose database IDs as public API identifiers.
- Do not let HTTP, Exposed, Ktor, or raw SMTP socket details leak into the domain model.

## Target Modules

### `boshi-app`

Runtime composition only.

Responsibilities:

- Katalyst application bootstrap.
- Ktor engine selection.
- YAML configuration.
- Database setup.
- Migration/schema setup.
- Scheduler enablement.
- Package scanning.
- Fat JAR packaging.

No business rules should live here.

### `boshi-auth`

Simple constant bearer-token authentication.

Responsibilities:

- `AuthConfig`.
- `AuthConfigLoader`.
- Ktor authentication middleware.

This module intentionally stays small.

### `boshi-domain`

Pure business concepts and rules.

Responsibilities:

- `EmailAddress`.
- `MessageId`.
- `EmailContent`.
- `EmailMessage`.
- `EmailRecipient`.
- `DeliveryAttempt`.
- `DeliveryStatus`.
- `DeliveryFailureKind`.
- `SmtpReply`.
- `RetryPolicy`.
- `RetentionPolicy`.
- Domain exceptions.
- Validation helpers.

Rules:

- No Ktor.
- No Exposed.
- No Katalyst repositories.
- No YAML loading.
- No raw socket code.

### `boshi-application`

Use cases and workflow orchestration.

Responsibilities:

- Submit email.
- Get status.
- List emails.
- Get stats.
- Process queued deliveries.
- Retry temporary failures.
- Cleanup expired data.
- Define repository/transport/DNS/clock/ID ports.
- Load application delivery and retention config.

Rules:

- Depends on `boshi-domain`.
- Does not depend on Exposed tables.
- Does not know raw SMTP socket details.

### `boshi-api`

HTTP API boundary.

Responsibilities:

- Request DTOs.
- Response DTOs.
- Routes.
- HTTP exception mapping.
- HTTP-level validation only.

Rules:

- Depends on `boshi-application` and `boshi-domain`.
- Does not access storage directly.
- Does not deliver email directly.

### `boshi-storage`

Database implementation.

Responsibilities:

- Exposed tables.
- Katalyst CRUD records.
- Repository implementations for application ports.
- Domain-to-record mapping.
- Query methods needed by use cases.

Rules:

- Depends on `boshi-application` and `boshi-domain`.
- Domain/application must not depend on storage classes.

### `boshi-smtp-transport`

SMTP delivery implementation.

Responsibilities:

- Direct MX SMTP transport.
- SMTP command exchange.
- Optional STARTTLS when direct delivery requires it.
- SMTP reply parsing.
- Message rendering.
- Transport result classification.
- Port 25 delivery to recipient MX hosts.

Rules:

- Depends on `boshi-application`, `boshi-domain`, and `boshi-dns`.
- Does not access HTTP routes.
- Does not persist delivery status directly.
- Does not send through provider submission ports.

### `boshi-smtp-server`

Inbound SMTP server boundary.

Responsibilities:

- Bind an SMTP listener for direct inbound SMTP acceptance.
- Handle HELO/EHLO, MAIL FROM, RCPT TO, DATA, RSET, NOOP, and QUIT.
- Enforce message size limits before submission.
- Parse basic subject/body content from DATA payloads.
- Submit accepted inbound messages into `boshi-application`.
- Keep raw socket/session concerns outside the application use cases.

Rules:

- Depends on `boshi-application` and `boshi-domain`.
- Does not perform outbound delivery.
- Does not write storage records directly.
- Does not expose HTTP API concerns.

### `boshi-dns`

DNS/MX resolver implementation.

Responsibilities:

- DNS config.
- MX lookup.
- Resolver timeout config.
- Resolver server config.
- Cache-aware MX resolution through the application DNS cache port.
- Negative cache policy.

Rules:

- Depends on `boshi-application` and `boshi-domain`.
- Storage remains behind application ports.

### `boshi-scheduler`

Scheduled job registration.

Responsibilities:

- Queued delivery job.
- Retry job.
- Cleanup job.
- MX cache cleanup job.

Rules:

- Calls application use cases.
- Does not own delivery logic.
- Does not own repository query logic except through use cases.

### `boshi-observability`

Operational endpoints and diagnostics.

Responsibilities:

- Health endpoint.
- Readiness endpoint.
- Basic delivery stats endpoint if needed.

## Dependency Direction

Allowed:

```text
boshi-app -> all runtime modules
boshi-api -> boshi-application, boshi-domain
boshi-scheduler -> boshi-application
boshi-application -> boshi-domain
boshi-storage -> boshi-application, boshi-domain
boshi-smtp-transport -> boshi-application, boshi-domain, boshi-dns
boshi-smtp-server -> boshi-application, boshi-domain
boshi-dns -> boshi-application, boshi-domain
boshi-auth -> Ktor/Katalyst only
```

Forbidden:

```text
boshi-domain -> storage/api/smtp/Ktor/Exposed/Katalyst repositories
boshi-application -> Exposed tables
boshi-api -> storage repositories
boshi-scheduler -> raw SMTP client
boshi-smtp-transport -> HTTP routes
boshi-smtp-server -> storage repositories
```

## Public HTTP Submission Workflow

1. Client calls `POST /emails` with bearer token.
2. API validates request shape.
3. Application validates domain rules.
4. Application generates a stable public `messageId`.
5. Storage saves a message row and one recipient row per recipient.
6. API returns `202 Accepted`.
7. Scheduler runs queued delivery job.
8. Application claims queued recipients.
9. Application asks `MailTransport` to deliver each recipient.
10. SMTP transport performs direct MX delivery on port 25.
11. Application records delivery status and immutable attempt history.
12. Retry scheduler processes temporary failures.
13. Cleanup scheduler expires old message bodies, attempts, failed messages, and MX cache.

## Inbound SMTP Acceptance Workflow

1. Remote SMTP peer connects to the configured SMTP server host/port.
2. `SmtpServerRuntime` accepts the TCP connection.
3. `SmtpSessionHandler` performs the SMTP command exchange.
4. The peer sends `MAIL FROM`, one or more `RCPT TO` commands, and `DATA`.
5. The session handler enforces the configured maximum message size.
6. Accepted DATA content is mapped to a `SubmitEmailCommand`.
7. `InboundMessageSubmitter` delegates to `SubmitEmailUseCase`.
8. Application/storage create the same message and recipient records as HTTP submission.
9. The SMTP peer receives `250 queued <messageId>`.
10. Delivery continues through the same direct-MX scheduler workflow.

## Delivery Mode

Boshi is a real SMTP/MTA-style server, not a relay client. Delivery resolves recipient domain MX records and sends to those MX hosts.

Typical port:

- `25`.

The server should not try submission ports `587` or `465`; those are provider submission ports, not recipient MX delivery ports.

## Domain State Machine

```text
Queued
  -> Delivering
  -> Delivered

Queued
  -> Delivering
  -> TemporarilyFailed
  -> Queued
  -> Delivering
  -> Delivered

Queued
  -> Delivering
  -> PermanentlyFailed

Terminal:
  Delivered
  PermanentlyFailed
  Cancelled
```

## Database Model

### `email_messages`

- Internal numeric ID.
- Public `message_id`.
- Sender email.
- Subject.
- HTML body.
- Text body.
- Content hash.
- Content size.
- Submitted timestamp.
- Expiry timestamp.
- Source IP.
- Tags JSON.
- Metadata JSON.

### `email_recipients`

- Internal numeric ID.
- Public `message_id`.
- Recipient email.
- Current status.
- Next attempt timestamp.
- Attempt count.
- Last error kind.
- Last error message.
- Delivered timestamp.
- Created timestamp.
- Updated timestamp.

### `delivery_attempts`

- Internal numeric ID.
- Public `message_id`.
- Recipient record ID.
- Attempt number.
- Transport mode.
- MX host.
- MX priority.
- Port.
- Started timestamp.
- Finished timestamp.
- SMTP reply code.
- SMTP reply text.
- Failure kind.
- Result status.

### `mx_records`

- Internal numeric ID.
- Domain.
- Host.
- Priority.
- Resolved timestamp.
- Expiry timestamp.
- Failed attempts.
- Last failed timestamp.

## Configuration

```yaml
boshi:
  auth:
    apiKey: ${BOSHI_API_KEY}

  delivery:
    mode: direct-mx
    maxAttempts: 5
    initialRetryDelaySeconds: 300
    maxRetryDelaySeconds: 86400
    backoffMultiplier: 2.0
    batchSize: 100
    lockTimeoutSeconds: 300

  smtp:
    localHostname: mail.boshi.local
    connectTimeoutSeconds: 10
    readTimeoutSeconds: 30
    tlsRequired: false

    direct:
      port: 25
      requireStartTls: false

  dns:
    servers:
      - 8.8.8.8
      - 1.1.1.1
    lookupTimeoutSeconds: 5
    mxCacheTtlSeconds: 86400
    negativeCacheTtlSeconds: 300

  retention:
    messageBodyDays: 14
    deliveryAttemptDays: 90
    permanentlyFailedDays: 30

  scheduler:
    queuedDeliveryCron: "0 * * * * ?"
    retryCron: "0 */5 * * * ?"
    cleanupCron: "0 0 2 * * ?"
```

## Validation Layers

### API Validation

- Required JSON fields.
- Field length limits.
- Content type.
- Recipient list size.

### Domain Validation

- Email address syntax.
- Subject and body size.
- Metadata size.
- Tag size/count.
- Message must have at least one recipient.

### Delivery Validation

- MX exists for direct mode.
- SMTP reply classification.
- TLS requirements.

## Test Plan

### Domain Tests

- Valid email address is accepted.
- Invalid email address is rejected.
- Retry policy calculates bounded exponential delay.
- 4xx replies classify as temporary.
- 5xx replies classify as permanent.

### Application Tests

- Submit creates queued message and recipients.
- Status returns aggregate delivery state.
- Temporary failure schedules retry.
- Permanent failure terminates recipient.
- Max attempts terminates recipient.
- Cleanup uses retention policy.

### Storage Tests

- Message and recipient persistence.
- Attempt history persistence.
- Claim queued recipients.
- Claim retryable recipients.
- Count stats.
- MX cache hit/miss/expiry.

### API Tests

- Missing token returns 401.
- Wrong token returns 401.
- Submit returns 202.
- Missing message returns 404.
- Stats endpoint returns counts.

### Transport Tests

- Direct mode uses MX host and port 25.
- STARTTLS upgrade works when required.
- Temporary SMTP failure returns temporary result.
- Permanent SMTP failure returns permanent result.

### Scheduler Tests

- Queued job calls queued use case.
- Retry job calls retry use case.
- Cleanup job calls cleanup use case.

## Implementation Checklist

- [x] Write this plan.
- [x] Add target Gradle modules.
- [x] Introduce domain model.
- [x] Introduce application ports.
- [x] Introduce application use cases.
- [x] Rebuild storage around new tables and ports.
- [x] Rebuild API routes around application use cases.
- [x] Implement DNS resolver and MX cache workflow.
- [x] Implement direct MX SMTP transport.
- [x] Move scheduled delivery/retry/cleanup to scheduler module.
- [x] Add health/readiness endpoints.
- [x] Update application YAML.
- [x] Update tests.
- [x] Run full Gradle build.

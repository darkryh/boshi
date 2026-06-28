# Boshi Production Testing and Cleanup Plan

## Implemented State

The application builds successfully and the old prototype modules have been removed from the active module graph. Boshi is now structured as a direct-MX SMTP/MTA-style backend with these active modules:

- `boshi-app`
- `boshi-auth`
- `boshi-domain`
- `boshi-application`
- `boshi-api`
- `boshi-storage`
- `boshi-dns`
- `boshi-smtp-transport`
- `boshi-scheduler`
- `boshi-observability`

The automated suite currently has 40 passing tests across:

- Domain validation, SMTP reply classification, retry policy, and retention policy.
- Constant bearer-token authentication and auth config loading.
- Application use cases for submit/status/delivery/retry/cleanup boundaries.
- H2-backed storage repository round trips, due-recipient queries, counts, retention cleanup, and MX cache refresh.
- DNS cache hit/miss behavior and MX lookup failure handling.
- Direct-MX transport behavior, MX priority ordering, DNS failure classification, and local SMTP protocol conversations.
- Inbound SMTP session handling and an actual TCP listener bound on an ephemeral port.
- HTTP API authentication, send/status/stats route ordering, missing-message errors, and health/readiness endpoints.
- Architecture guards for direct-MX-only behavior, module purity, and old prototype module removal.

The production-critical workflow gaps identified during review have been implemented. Numeric code coverage gates are intentionally left as a CI policy decision because adding Kover thresholds without tuning exclusions can block useful builds for generated/configuration-heavy modules.

## Testing Goals

- Prove each module behaves correctly in isolation.
- Prove cross-module workflows work through Katalyst dependency injection.
- Prove persistence maps domain objects correctly.
- Prove delivery state transitions are correct and auditable.
- Prove DNS/MX cache behavior avoids unnecessary lookups.
- Prove direct-MX SMTP behavior never falls back to relay/submission behavior.
- Prove public HTTP routes return stable status codes and payloads.
- Prove scheduler jobs trigger the correct use cases.
- Prove cleanup/retention is predictable.
- Prevent stale prototype code, unused modules, or legacy relay concepts from reappearing.

## Cleanup Findings

### Resolved

- Delivery processing no longer performs SMTP network I/O inside a database transaction. It reads due work in short transactions, delivers outside the transaction, then persists results in short transactions.
- Delivery attempts now require a persisted recipient ID. A queued recipient without an ID fails fast instead of writing `0`.
- Missing messages are handled explicitly as permanent policy/data failures.
- `SubmitEmailUseCase` uses `DeliveryConfig.retentionPolicy.messageBodyDays` for message expiration.
- `MxRecordRepositoryImpl.saveAll` refreshes existing records before inserting new MX cache rows, making repeated cache saves idempotent.
- Relay/submission concepts were removed from active behavior. The architecture guard fails if `RelayConfig`, `DeliveryMode.Relay`, or `SMTP_RELAY` reappear.
- Direct-MX transport resolves recipient MX records and delivers to MX hosts on the configured direct port, defaulting to `25`.
- Inbound SMTP support exists in `boshi-smtp-server`, including protocol session handling and a bindable `SmtpServerRuntime` TCP listener.
- `/emails/stats` is covered so it cannot be shadowed by `/emails/{messageId}`.

### Deferred CI Enhancement

- Add Kover or another coverage tool once CI policy is decided. Recommended targets remain 80% line coverage and 70% branch coverage, but they should be enforced only after module-specific exclusions are agreed.

## Required Test Matrix

### 1. Domain Tests

File target: `boshi-domain/src/test/...`

Required cases:

- `EmailAddress.parse` accepts valid addresses and normalizes case/whitespace.
- `EmailAddress.parse` rejects blank, missing domain, missing local part, oversized, and malformed addresses.
- `EmailContent` rejects blank body and oversized subject/body.
- `MessageId` rejects blank and oversized IDs.
- `DeliveryStatus.isTerminal` is true only for terminal states.
- `SmtpReply.parse` handles single-line replies.
- `SmtpReply.parse` handles multi-line replies.
- `SmtpReply` classifies 2xx as success.
- `SmtpReply` classifies 4xx as temporary.
- `SmtpReply` classifies 5xx as permanent.
- `RetryPolicy` rejects invalid configuration.
- `RetryPolicy` calculates bounded exponential backoff.
- `RetryPolicy` does not retry permanent SMTP failures, policy rejections, invalid recipients, or auth failures.
- `RetentionPolicy` rejects invalid day counts.

### 2. Application Use Case Tests

File target: `boshi-application/src/test/...`

Use in-memory fake repositories and fake transport. Do not use a real DB or network here.

Required cases:

- `SubmitEmailUseCase` creates one message and one recipient.
- `SubmitEmailUseCase` creates one message and multiple recipients.
- Duplicate recipients are de-duplicated.
- Invalid sender is rejected.
- Invalid recipient is rejected.
- Empty recipient list is rejected.
- Message TTL uses retention config, not a hard-coded value.
- `GetEmailStatusUseCase` returns aggregate `Queued`.
- `GetEmailStatusUseCase` returns aggregate `Delivered` when all recipients are delivered.
- `GetEmailStatusUseCase` returns aggregate `TemporarilyFailed` when any recipient is retryable.
- Missing message returns `MessageNotFoundException`.
- Blank message ID returns `MessageIdRequiredException`.
- `ListEmailsUseCase` clamps page and limit.
- `GetEmailStatsUseCase` returns counts for every status.
- `ProcessQueuedDeliveriesUseCase` marks success as `Delivered`.
- Temporary SMTP failure schedules next retry.
- Permanent SMTP failure marks `PermanentlyFailed`.
- Max attempts marks `PermanentlyFailed`.
- Delivery attempt history is saved for every attempt.
- Recipient without ID fails fast before writing an invalid attempt.
- Missing message for a recipient is handled explicitly.
- `RetryFailedDeliveriesUseCase` processes only due temporary failures.
- `CleanupExpiredDataUseCase` calls every retention cleanup port with correct cutoff timestamps.

### 3. Storage Tests

File target: `boshi-storage/src/test/...`

Use H2 in PostgreSQL mode through Katalyst test environment.

Required cases:

- Tables are created by schema scanning.
- Message save/find round-trips all fields.
- Recipient save/find round-trips all fields.
- Attempt save/find round-trips all fields.
- MX save/find round-trips all fields.
- `findQueuedDue` returns only queued recipients whose `nextAttemptAtMillis <= now`.
- `findRetryDue` returns only temporary failures whose `nextAttemptAtMillis <= now`.
- `findByMessageIds` handles empty input.
- Status counts are accurate.
- Message cleanup deletes expired messages.
- Attempt cleanup deletes old attempts.
- Permanent failure cleanup deletes only old permanent failures.
- MX cache lookup returns only non-expired records sorted by priority.
- MX cache refresh is idempotent or uses upsert semantics.

### 4. API Tests

File target: `boshi-api/src/test/...`

Use `katalystTestApplication` with fake application use cases where possible, and one integration suite with storage.

Required cases:

- Missing auth token returns 401.
- Wrong auth token returns 401.
- `POST /emails` returns 202 with `messageId`, `status`, and recipient count.
- `POST /emails/send` compatibility route returns 202.
- Invalid request body returns 400.
- Invalid email returns 400 with stable error code.
- `GET /emails/stats` routes to stats, not `{messageId}`.
- `GET /emails/{messageId}` returns aggregate status.
- `GET /emails/{messageId}/status` compatibility route returns aggregate status.
- Missing message returns 404.
- `GET /emails?page=&limit=` clamps pagination.
- Error responses have stable `code` and `error` fields.

### 5. DNS Tests

File target: `boshi-dns/src/test/...`

Use fake repository and, for DNS network behavior, a wrapper/fake around lookup construction if necessary.

Required cases:

- Resolver returns valid cached MX records without network lookup.
- Expired cache triggers fresh lookup.
- Fresh lookup saves records into cache.
- Results are sorted by priority.
- Blank domain is rejected.
- No MX records maps to `DnsResolutionException`.
- Resolver tries configured servers.
- Timeout config is applied.
- Cache TTL is applied to `expiresAtMillis`.

### 6. SMTP Transport Tests

File target: `boshi-smtp-transport/src/test/...`

Required cases:

- Direct-MX delivery resolves recipient domain.
- Direct-MX delivery uses MX host and port 25 by default.
- Direct-MX delivery tries MX records in priority order.
- Direct-MX delivery stops after first success.
- DNS failure returns `DnsFailure`.
- Empty MX result returns `DnsFailure`.
- SMTP 250 result returns success.
- SMTP 4xx result returns `TemporarySmtpFailure`.
- SMTP 5xx result returns `PermanentSmtpFailure`.
- Timeout returns `Timeout`.
- Connection error returns `ConnectionFailure`.
- STARTTLS is used only when direct config requires it.
- No relay host, username, password, 587, or 465 config path exists in active transport behavior.

For `SmtpProtocolClient`, use a local fake SMTP socket/server harness:

- Valid SMTP conversation succeeds.
- Rejected EHLO returns failure.
- Rejected MAIL FROM returns failure.
- Rejected RCPT TO returns failure.
- Rejected DATA returns failure.
- Multi-line SMTP replies are parsed.
- Server disconnect is classified.

### 7. Scheduler Tests

File target: `boshi-scheduler/src/test/...`

Required cases:

- Queued delivery job calls `ProcessQueuedDeliveriesUseCase`.
- Retry job calls `RetryFailedDeliveriesUseCase`.
- Cleanup job calls `CleanupExpiredDataUseCase`.
- Job failures are logged and do not prevent registration of other jobs.

### 8. Observability Tests

File target: `boshi-observability/src/test/...`

Required cases:

- `GET /health` returns `UP`.
- `GET /ready` returns `READY`.
- Responses are JSON and stable.

### 9. End-to-End Tests

File target: `boshi-app/src/test/...` or `boshi-server/e2e`.

Use Katalyst app, H2 database, fake DNS, and fake SMTP protocol server.

Required cases:

- Submit email through HTTP.
- Verify message and recipient are persisted.
- Run queued delivery use case.
- Fake SMTP returns 250.
- Verify recipient becomes delivered.
- Verify attempt history is written.
- Verify status endpoint returns delivered.
- Submit email where fake SMTP returns 421.
- Run queued delivery.
- Verify recipient becomes temporary failure with `nextAttemptAtMillis`.
- Run retry after due time.
- Verify final delivery.
- Submit email where fake SMTP returns 550.
- Verify permanent failure and no retry.

## Code Quality Gates

Implemented gates:

- `./gradlew build` must pass.
- Architecture tests scan imports and fail if:
  - `boshi-domain` imports Ktor, Exposed, or Katalyst repositories.
  - old prototype modules are reintroduced into `settings.gradle.kts`.
- A direct-MX guard fails if relay/submission concepts reappear:
  - `RelayConfig`
  - `DeliveryMode.Relay`
  - `SMTP_RELAY`

Recommended future gates:

- Add dependency graph validation for forbidden module dependencies:
  - `boshi-application` must not import Exposed tables.
  - `boshi-api` must not import storage repositories.
  - `boshi-smtp-transport` must not import API routes.
- Add Kover or another coverage tool.
- Minimum line coverage target: 80%.
- Minimum branch coverage target: 70%.

## Implementation Order

1. Fix application workflow cleanup items.
2. Add application fake repositories and use case tests.
3. Add storage integration tests with H2.
4. Add API route tests, especially `/emails/stats` route precedence.
5. Add DNS cache tests.
6. Expand SMTP transport and protocol client tests.
7. Add scheduler and observability tests.
8. Add end-to-end tests with fake DNS and fake SMTP server.
9. Add coverage and architecture gates.
10. Remove legacy `smtp.*` YAML block once no compatibility loader needs it.

## Definition of Done

- Production-critical sections above have tests in the owning module or app integration suite.
- `./gradlew build` passes.
- No active relay/submission code path exists.
- No stale prototype package names remain in active source.
- Delivery network I/O is outside DB transactions.
- Delivery attempts always reference a persisted recipient ID.
- API route order is covered by tests.
- Inbound SMTP can bind a TCP socket and submit accepted messages into the application workflow.

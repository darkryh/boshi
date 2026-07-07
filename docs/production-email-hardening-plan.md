# Boshi Production Email Hardening Plan

## Objective

Make Boshi safe to use as a production direct-MX email delivery backend for arbitrary product email content.

The current implementation can send basic messages, but it is still closer to a working SMTP prototype than a production MTA. This plan deliberately allows breaking API, domain, storage, and schema changes. No compatibility migration path is required because the database can be reset.

## Implementation Status 2026-07-07

Implemented in this hardening pass:

- Jakarta Mail/Angus renderer module for UTF-8 subjects/display names, safe MIME generation, text/html `multipart/alternative`, attachments, CC/BCC/Reply-To/custom headers, generated `Date` and `Message-ID`, and optional DKIM signing through `org.simplejavamail:utils-mail-dkim`.
- SMTP DATA writer now dot-stuffs rendered MIME bytes and normalizes line endings before the final `.` terminator.
- Public submission DTO/domain model now accepts explicit mailboxes, CC, BCC, Reply-To, text, HTML, custom `X-` headers, attachments, idempotency key, priority, and scheduled metadata.
- Storage schema was expanded for sender/envelope data, recipient kind/public ID, leases, SMTP failure fields, custom header/attachment payloads, suppression entries, and domain delivery state.
- Queue processing now uses atomic claim/update semantics with `Delivering` leases and expired lease recovery.
- Delivery workflow now checks recipient suppression before SMTP, skips paused recipient domains, records policy attempts, and pauses domains after repeated temporary failures.
- Inbound SMTP listener is disabled by default with `boshi.smtp.server.enabled=false`.
- Production readiness endpoint now catches default API key, default SMTP hostname, and incomplete DKIM selector configuration.

Still open before calling this a complete production MTA:

- Sending identity persistence and strict production sender-domain verification are not fully implemented.
- SPF, DMARC, PTR/rDNS, forward DNS, and DKIM DNS readiness checks are not yet complete.
- Opportunistic STARTTLS, TLS failure classification, enhanced status code parsing, and `MAIL FROM SIZE` handling still need SMTP client work.
- Attachment storage is still inline in persisted message data; large production attachments should move to a blob/object storage port.
- Per-domain concurrency limiting is not yet enforced; current implementation pauses domains after repeated temporary failures but does not cap simultaneous deliveries by domain.
- Dead-letter/manual requeue operations and full bounce/complaint ingestion are not implemented.
- Inbound SMTP remains disabled by default; if receiving mail becomes product scope, it still needs the separate hardening phase.

## Current Decision

Boshi remains a direct-MX SMTP/MTA-style system:

- It accepts product email through the HTTP API.
- It persists messages and per-recipient delivery state.
- It resolves recipient MX records.
- It delivers to recipient MX hosts on port 25.
- It does not use provider submission ports such as 587 or 465.
- It does not implement a provider relay client as the primary path.

Production hardening therefore must cover both MIME/message correctness and MTA operational behavior.

## JVM Library Selection

Use mature JVM mail libraries for RFC-heavy work. Boshi should own product policy, queueing, direct-MX orchestration, retries, storage, and validation, but it should not hand-roll MIME encoding, header folding, DKIM cryptography, or inbound MIME parsing.

### Selected Libraries

| Area | Selection | Use In Boshi | Reason |
| --- | --- | --- | --- |
| Outbound MIME construction | Jakarta Mail API with Eclipse Angus Mail implementation | Build `MimeMessage`, `MimeMultipart`, text/html alternatives, attachments, address headers, encoded words, and transfer encodings | Jakarta Mail is the standard JVM mail API; Eclipse Angus is the current compatible implementation and successor line for Jakarta Mail/JavaMail. |
| DKIM signing | `org.simplejavamail:utils-mail-dkim` as the primary candidate | Sign the final Jakarta Mail `MimeMessage` before SMTP DATA | It is maintained as a Jakarta Mail DKIM utility and is simpler to integrate with Angus/Jakarta Mail than custom DKIM code. |
| DKIM fallback/evaluation candidate | Apache James jDKIM | Keep as fallback if `utils-mail-dkim` fails verification, canonicalization, or maintenance checks | Apache ownership is attractive, but integration and release maturity must be proven before choosing it over the Simple Java Mail utility. |
| Inbound MIME parsing | Apache James Mime4j | Parse inbound/raw RFC 822 and MIME messages if inbound receiving becomes production scope | Mime4j is parser-oriented and tolerant of real-world malformed MIME; use it for inbound parsing, not outbound construction. |
| SMTP integration testing | GreenMail plus existing fake SMTP harness | Validate generated messages through an embedded SMTP server and keep protocol-edge tests with the fake harness | GreenMail is a mature test server for SMTP/IMAP/POP3; the fake harness remains useful for exact reply sequencing and failure classification. |
| DNS/MX lookup | dnsjava, already present | Continue for MX lookups and future TXT/DKIM/DMARC readiness checks | The project already uses dnsjava; keep DNS behavior centralized instead of mixing resolver stacks. |

### Library Evidence Snapshot

Checked on 2026-07-07:

| Library | Evidence |
| --- | --- |
| Eclipse Angus Mail | Eclipse project for Jakarta Mail implementation; GitHub repo `eclipse-ee4j/angus-mail` active and unarchived; Maven artifacts include `jakarta.mail:jakarta.mail-api` and `org.eclipse.angus:angus-mail`. |
| Jakarta Mail API | Official Jakarta Mail API describes a platform-independent/protocol-independent mail framework. |
| Apache James Mime4j | Apache project for parsing RFC 822/MIME streams and building MIME trees; GitHub repo `apache/james-mime4j` active and unarchived. |
| Simple Java Mail DKIM utility | `simple-java-mail/java-utils-mail-dkim` is specifically a DKIM library for Jakarta Mail and was recently active. |
| Apache James jDKIM | Apache project for DKIM parsing/signing/verification; viable fallback but not the first choice because the Jakarta Mail DKIM utility is a closer fit. |
| GreenMail | Mature Java test mail server for SMTP/IMAP/POP3 with TLS/SSL support; GitHub repo `greenmail-mail-test/greenmail` active and widely used. |

### Libraries Not Selected As Core Runtime

- Simple Java Mail core is popular and useful, but it is primarily a high-level email builder/sender abstraction. Boshi needs its own domain model, storage, queue, and direct-MX SMTP transaction control, so the core library should not own message submission or sending.
- JavaMail/Jakarta Mail `Transport.send` should not be used for production direct-MX delivery. Boshi needs per-recipient MX selection, SMTP reply classification, queue state, TLS policy, and retry behavior. Jakarta Mail should build the message; Boshi should still run the direct-MX SMTP protocol.
- SubEthaSMTP or similar inbound SMTP server libraries are not selected for the first pass. The safer production decision is to disable inbound SMTP by default and only revisit an inbound framework if receiving mail becomes an actual product requirement.

### Dependency Baseline To Verify During Implementation

Verify latest versions before implementation, but the planned dependency family is:

```kotlin
implementation("jakarta.mail:jakarta.mail-api")
implementation("org.eclipse.angus:angus-mail")
implementation("org.simplejavamail:utils-mail-dkim")
implementation("org.apache.james:apache-mime4j-core")
testImplementation("com.icegreen:greenmail")
```

If Gradle dependency resolution shows duplicate Jakarta Mail classes, prefer the split API plus Angus implementation artifacts over an all-in-one mail artifact.

## Coroutine And Performance Rules

The selected JVM mail libraries are synchronous. That is acceptable for this backend as long as they are isolated from coroutine event-loop/request threads and bounded by delivery worker limits.

Rules:

- HTTP submission must only validate and persist. It must not perform SMTP network I/O.
- MIME rendering and DKIM signing should run in the delivery workflow after a recipient is claimed, not on the API hot path unless needed to enforce size limits.
- SMTP socket I/O remains blocking and must run on `Dispatchers.IO`, a dedicated dispatcher, or a bounded delivery executor.
- Delivery concurrency must be controlled globally and per recipient domain.
- Large attachments must not be repeatedly loaded into memory for every recipient. Store attachments once and stream them into the MIME message when rendering.
- Rendered MIME may be cached per message when sending to multiple recipients, but BCC/header rules and recipient-specific signing decisions must remain correct.
- Avoid `runBlocking` in long-lived server/session code except at hard adapter boundaries; prefer suspendable use cases and explicit dispatcher switching.
- Do not call JavaMail `Transport.send` because it hides network behavior and makes direct-MX retry classification harder.

Expected performance profile:

- MIME construction and DKIM signing are CPU and memory work, usually small compared with remote SMTP latency.
- Direct-MX delivery is dominated by DNS lookup, TCP connect, TLS handshake when available, and remote SMTP responses.
- The main production risk is not the library choice; it is unbounded blocking work. Bounded claim batches, bounded dispatchers, per-domain throttles, and attachment streaming address that risk.

## Non-Goals For This Pass

- Do not preserve the current API DTOs if a cleaner shape is needed.
- Do not preserve current table columns if normalized message data is cleaner.
- Do not implement legacy database migrations.
- Do not build a multi-tenant auth system.
- Do not build a full inbound mailbox product.
- Do not build a visual template editor.
- Do not implement spam filtering for inbound mail in the first hardening pass.

## Production Gaps Found

### Message Rendering Gaps

- SMTP DATA dot-stuffing is missing.
- Non-ASCII `Subject` values are written raw.
- Header newline injection is not blocked.
- HTML and text are not sent as `multipart/alternative`.
- Transfer encoding is hard-coded to `8bit`.
- Body lines are not wrapped or encoded to comply with SMTP line length limits.
- `Message-ID` does not include a stable domain part.
- MIME boundary generation does not exist.
- There is no support for attachments.
- There is no support for CC, BCC, Reply-To, custom headers, or tags exposed in headers.
- There is no DKIM signing.

### API And Domain Gaps

- The HTTP request shape is too narrow for production email.
- `html` is mandatory even when a text-only message should be valid.
- Recipient modeling only supports one visible `to` list and a legacy `recipient`.
- Header fields are stored as raw strings without strict CR/LF validation.
- Sender identity is not modeled as a verified sending identity.
- There is no envelope sender/Return-Path/bounce address model.
- There is no idempotency key for product retries.
- There is no per-message priority or scheduled send time.
- Metadata and tags are accepted but not fully constrained by production limits.

### Queue And Delivery Gaps

- Queued recipients are read without a claim/lease step.
- Multiple app instances can deliver the same recipient concurrently.
- There is no `Delivering` lease timeout recovery.
- Scheduler cadence is fixed in code.
- There is no per-domain throttling.
- There is no per-domain circuit breaker.
- There is no recipient-domain concurrency control.
- Retry policy does not parse enhanced SMTP status codes.
- SMTP reply text is stored, but bounce classification is basic.
- There is no dead-letter or manual requeue workflow.

### Direct-MX Deliverability Gaps

- DKIM signing is missing.
- SPF and DMARC are deployment requirements but not represented in configuration/readiness checks.
- PTR/rDNS alignment is not represented in readiness checks.
- HELO/EHLO hostname verification is not represented in readiness checks.
- TLS behavior is either disabled or required; there is no opportunistic STARTTLS mode.
- There is no MTA-STS or DANE policy support.
- There is no feedback loop, complaint tracking, suppression list, or bounce suppression.
- There is no warmup/throttling strategy for new IPs/domains.

### Inbound SMTP Gaps

- Inbound SMTP exists but is not production-grade.
- It has unbounded session threads.
- It has no socket read timeout.
- It does not advertise SMTP capabilities accurately.
- It does not parse MIME messages correctly.
- It does not handle folded headers.
- It does not decode encoded headers.
- It does not authenticate or authorize inbound submission.
- It accepts arbitrary recipients into the same outbound workflow.
- It has no recipient-domain policy to prevent open-relay behavior.

## Target Architecture Changes

### New Message Model

Replace the current single `EmailContent(subject, htmlBody, textBody)` shape with explicit message parts.

Target domain objects:

```kotlin
data class EmailSubmission(
    val envelope: EmailEnvelope,
    val headers: EmailHeaders,
    val body: EmailBody,
    val attachments: List<EmailAttachment>,
    val options: EmailOptions,
    val metadata: EmailMetadata
)

data class EmailEnvelope(
    val mailFrom: EmailAddress,
    val rcptTo: List<EmailAddress>,
    val bounceAddress: EmailAddress?
)

data class EmailHeaders(
    val from: Mailbox,
    val to: List<Mailbox>,
    val cc: List<Mailbox>,
    val bcc: List<Mailbox>,
    val replyTo: List<Mailbox>,
    val subject: HeaderText,
    val custom: List<CustomHeader>
)

data class EmailBody(
    val text: String?,
    val html: String?
)

data class EmailAttachment(
    val filename: HeaderText,
    val contentType: String,
    val contentDisposition: AttachmentDisposition,
    val contentId: String?,
    val bytes: ByteArray
)

data class EmailOptions(
    val idempotencyKey: String?,
    val scheduledAtMillis: Long?,
    val priority: MessagePriority
)
```

Rules:

- At least one of `body.text` or `body.html` is required.
- If both text and HTML are present, render `multipart/alternative`.
- If attachments are present, render `multipart/mixed` with the body as the first part.
- If inline attachments are present, render `multipart/related` around the HTML part.
- BCC recipients are included in the SMTP envelope and stored per recipient, but are not rendered in headers.
- Custom headers must be allowlisted or restricted to `X-` prefixed names.
- Header values must reject raw CR and LF before rendering.

### Public API V2

Replace the current submission request with an explicit production request.

Target JSON:

```json
{
  "from": {
    "email": "news@example.com",
    "name": "Example News"
  },
  "to": [
    { "email": "user@example.net", "name": "User" }
  ],
  "cc": [],
  "bcc": [],
  "replyTo": [
    { "email": "support@example.com", "name": "Support" }
  ],
  "subject": "Bienvenido a Boshi",
  "text": "Plain text version",
  "html": "<!doctype html><html>...</html>",
  "attachments": [
    {
      "filename": "invoice.pdf",
      "contentType": "application/pdf",
      "contentBase64": "..."
    }
  ],
  "headers": {
    "X-Campaign-ID": "welcome-2026"
  },
  "tags": ["welcome"],
  "metadata": {
    "userId": "123"
  },
  "idempotencyKey": "welcome-user-123"
}
```

Breaking API changes:

- Remove legacy `recipient`.
- Make `html` optional.
- Add `text`, `cc`, `bcc`, `replyTo`, `attachments`, `headers`, and `idempotencyKey`.
- Return a `messageId` and per-recipient IDs.
- Return `202 Accepted` only after persistence succeeds.
- Return stable validation error codes for invalid headers, invalid attachment size, invalid content type, invalid recipient count, and invalid body shape.

### Database Reset Schema

Because schema reset is allowed, replace the existing tables with production-oriented tables.

#### `email_messages`

- `id`
- `message_id`
- `idempotency_key`
- `sender_email`
- `sender_name`
- `envelope_from`
- `bounce_address`
- `subject`
- `text_body`
- `html_body`
- `rendered_mime_sha256`
- `content_size_bytes`
- `status`
- `priority`
- `scheduled_at_millis`
- `submitted_at_millis`
- `expires_at_millis`
- `source_ip`
- `tags_json`
- `metadata_json`

Indexes:

- Unique `message_id`.
- Unique nullable `idempotency_key`.
- Index `status, scheduled_at_millis, priority`.
- Index `submitted_at_millis`.

#### `email_message_headers`

- `id`
- `message_id`
- `name`
- `value`

Rules:

- Store only sanitized custom headers.
- Do not store generated transport headers such as `Date`, `Message-ID`, `DKIM-Signature`, or MIME headers.

#### `email_recipients`

- `id`
- `recipient_id`
- `message_id`
- `recipient_email`
- `recipient_name`
- `recipient_kind`
- `status`
- `next_attempt_at_millis`
- `lease_owner`
- `lease_expires_at_millis`
- `attempt_count`
- `last_smtp_reply_code`
- `last_smtp_reply_text`
- `last_enhanced_status_code`
- `last_error_kind`
- `last_error_message`
- `delivered_at_millis`
- `created_at_millis`
- `updated_at_millis`

Indexes:

- Unique `recipient_id`.
- Index `message_id`.
- Index `status, next_attempt_at_millis`.
- Index `recipient_email`.
- Index `lease_expires_at_millis`.

#### `email_attachments`

- `id`
- `attachment_id`
- `message_id`
- `filename`
- `content_type`
- `content_disposition`
- `content_id`
- `size_bytes`
- `sha256`
- `storage_key`
- `created_at_millis`
- `expires_at_millis`

First implementation may store attachment bytes in the database only if max size remains small. Preferred production design is a blob/object-store port.

#### `delivery_attempts`

- `id`
- `attempt_id`
- `message_id`
- `recipient_id`
- `attempt_number`
- `transport_mode`
- `mx_host`
- `mx_priority`
- `mx_ip`
- `port`
- `tls_mode`
- `started_at_millis`
- `finished_at_millis`
- `smtp_reply_code`
- `smtp_reply_text`
- `enhanced_status_code`
- `failure_kind`
- `result_status`

#### `domain_delivery_state`

Per-recipient-domain operational state.

- `id`
- `domain`
- `status`
- `consecutive_temp_failures`
- `consecutive_perm_failures`
- `last_success_at_millis`
- `last_failure_at_millis`
- `paused_until_millis`
- `max_concurrency`
- `updated_at_millis`

#### `suppression_entries`

- `id`
- `email`
- `reason`
- `source`
- `created_at_millis`
- `expires_at_millis`

Suppression should block known hard bounces, complaints, and manual suppressions.

#### `sending_identities`

- `id`
- `domain`
- `selector`
- `dkim_private_key_ref`
- `dkim_public_key_fingerprint`
- `return_path_domain`
- `required_from_domain`
- `status`
- `created_at_millis`
- `updated_at_millis`

This table lets delivery validate that a sender domain is configured before accepting production mail.

## Message Renderer Design

Create a dedicated renderer in a new `boshi-mail-renderer` module. The renderer is a Boshi adapter around Jakarta Mail/Angus, not a hand-written MIME implementation.

Recommended module:

- `boshi-mail-renderer`

Responsibilities:

- Convert domain message data into a Jakarta Mail `MimeMessage`.
- Let Jakarta Mail/Angus handle MIME structures, encoded words, multipart boundaries, body-part headers, and transfer encodings wherever possible.
- Add Boshi-specific validation before data reaches Jakarta Mail.
- Add deterministic adapters for clock, message ID, and boundary-sensitive tests where Jakarta Mail allows control.
- Serialize the final `MimeMessage` to canonical bytes for SMTP DATA.
- Keep SMTP DATA dot-stuffing in the SMTP client writer, not in the MIME renderer.
- Produce testable output when passed a fixed clock/message-ID generator.

Rules:

- Do not hand-roll MIME boundary assembly unless a specific Jakarta Mail limitation is proven.
- Do not hand-roll quoted-printable/base64 encoders unless Jakarta Mail output fails a concrete production test.
- Do not hand-roll RFC 2047 header encoding; use Jakarta Mail helpers and verify the output.
- Wrap library calls behind Boshi interfaces so a library can be replaced if a production bug is found.

### Renderer API

```kotlin
interface MailMessageRenderer {
    fun render(input: RenderEmailInput): RenderedEmail
    fun renderTo(input: RenderEmailInput, output: OutputStream): RenderedEmailMetadata
}

data class RenderedEmail(
    val bytes: ByteArray,
    val messageIdHeader: String,
    val sizeBytes: Long
)

data class RenderedEmailMetadata(
    val messageIdHeader: String,
    val sizeBytes: Long,
    val sha256: String
)
```

First implementation may use `ByteArrayOutputStream` because Boshi enforces maximum message size. Attachment-heavy paths should move toward `renderTo` so attachments can stream from storage into the generated MIME output without unnecessary copies.

### Header Rules

- Reject CR/LF in all user-provided header values.
- Encode non-ASCII header text with RFC 2047 encoded words.
- Fold headers at safe boundaries.
- Render address headers using display-name encoding when needed.
- Generate `Date`.
- Generate `Message-ID` as `<messageId@configuredMessageIdDomain>`.
- Render `From`.
- Render `To` when present.
- Render `Cc` when present.
- Never render `Bcc`.
- Render `Reply-To` when present.
- Render `Subject`.
- Render `MIME-Version: 1.0`.
- Render custom headers only after validation.

### Body Rules

- Normalize line endings to CRLF.
- Use Jakarta Mail/Angus transfer encoding for text and HTML; prefer quoted-printable-compatible output for non-ASCII text parts.
- Base64 encode binary attachments through Jakarta Mail body parts.
- Enforce max SMTP line length through renderer tests and fail if library output violates SMTP limits.
- Dot-stuff all DATA lines before writing to the SMTP socket.
- Prefer `multipart/alternative` when both text and HTML exist.
- Use `text/plain; charset=UTF-8` for text.
- Use `text/html; charset=UTF-8` for HTML.
- Include `Content-Transfer-Encoding` per part, not only globally.
- Let Jakarta Mail/Angus generate boundaries unless deterministic tests need a controlled provider.

### MIME Shape Rules

Text only:

```text
Content-Type: text/plain; charset=UTF-8
Content-Transfer-Encoding: quoted-printable
```

HTML only:

```text
Content-Type: text/html; charset=UTF-8
Content-Transfer-Encoding: quoted-printable
```

Text and HTML:

```text
Content-Type: multipart/alternative; boundary="alt-..."

--alt-...
text/plain
--alt-...
text/html
--alt-...--
```

Text/HTML with attachments:

```text
Content-Type: multipart/mixed; boundary="mixed-..."

--mixed-...
multipart/alternative
--mixed-...
attachment
--mixed-...--
```

### DKIM Signing

Add DKIM after the final Jakarta Mail `MimeMessage` is built and before SMTP DATA serialization/dot-stuffing.

Initial DKIM requirements:

- Use `org.simplejavamail:utils-mail-dkim` as the primary implementation candidate.
- Keep Apache James jDKIM as the fallback candidate if the Simple Java Mail utility fails integration or verification requirements.
- RSA key support is required first because it is widely supported for DKIM.
- Ed25519 can be added later only if the selected library and target receivers support it cleanly.
- Relaxed/relaxed canonicalization.
- Sign `From`, `To`, `Cc`, `Reply-To`, `Subject`, `Date`, `Message-ID`, and `MIME-Version`.
- Sign `Content-Type` and `Content-Transfer-Encoding` when applicable.
- Include `DKIM-Signature` as the top header.
- Select signing identity from the sender domain.
- Fail submission if the sender domain has no active signing identity in production mode.

Do not hand-roll DKIM canonicalization or cryptographic signing.

## SMTP Protocol Client Hardening

### Required Behavior

- EHLO with configured hostname.
- Parse EHLO capabilities.
- Opportunistic STARTTLS when server advertises it.
- Required STARTTLS mode for configured strict delivery.
- Re-EHLO after STARTTLS.
- Check TLS handshake failures separately from plain connection failures.
- Support `8BITMIME` only if using 8bit transfer encoding.
- Prefer quoted-printable/base64 so delivery does not depend on `8BITMIME`.
- Use `MAIL FROM:<...>` with optional `SIZE` if size is known and server advertises `SIZE`.
- Use one `RCPT TO` per recipient attempt.
- Treat recipient-specific rejection as recipient failure.
- Write rendered MIME through a DATA writer that dot-stuffs.
- Send final `.` terminator only once after the rendered data.
- Parse enhanced status codes such as `5.1.1`, `4.2.0`, and `5.7.1`.
- Classify connection timeout, read timeout, TLS failure, DNS failure, temporary SMTP failure, permanent SMTP failure, policy rejection, suppression, and unknown failure separately.

### Transport Modes

Add explicit TLS modes:

- `None`
- `OpportunisticStartTls`
- `RequiredStartTls`

Default production direct-MX mode should be `OpportunisticStartTls`.

### SMTP Reply Classification

Classify by both SMTP code and enhanced status code.

Examples:

- `421`, `450`, `451`, `452`: temporary.
- `550 5.1.1`: hard bounce / invalid recipient.
- `550 5.7.1`: policy rejection.
- `554 5.7.1`: policy rejection.
- TLS required but unavailable: policy or TLS failure depending on configuration.

## Queue And Scheduler Hardening

### Recipient Claiming

Add repository methods:

```kotlin
fun claimQueuedDue(nowMillis: Long, limit: Int, owner: String, leaseMillis: Long): List<EmailRecipient>
fun claimRetryDue(nowMillis: Long, limit: Int, owner: String, leaseMillis: Long): List<EmailRecipient>
fun releaseExpiredLeases(nowMillis: Long): Int
```

Rules:

- Claim sets status to `Delivering`.
- Claim sets `lease_owner`.
- Claim sets `lease_expires_at_millis`.
- Delivery completion clears lease fields.
- Expired leases return to `Queued` or `TemporarilyFailed` depending on attempt state.
- Claim queries must be atomic.

### Per-Domain Throttling

Add a domain delivery coordinator in application layer.

Rules:

- Limit concurrent deliveries per recipient domain.
- Pause a domain after repeated temporary failures.
- Apply slower backoff for high-risk domains.
- Track domain success/failure state.
- Allow manual domain pause/resume later.

### Idempotency

Rules:

- If an `idempotencyKey` is supplied and already exists, return the existing message result.
- Idempotency keys are scoped globally for now.
- Store request hash with idempotency key to reject key reuse with different content.

### Retry And Dead Letter

Rules:

- Retry temporary failures until `maxAttempts`.
- Do not retry invalid recipient, suppression, permanent SMTP, or policy rejection.
- Move exhausted recipients to `PermanentlyFailed`.
- Add a manual requeue use case later for operational recovery.

## Sender Identity And Deliverability

### Required DNS For Production

For each sending domain:

- SPF must authorize the sending IP or envelope domain.
- DKIM public key must be published for the configured selector.
- DMARC should exist at least as `p=none` during bring-up, then move toward stricter policy.
- PTR/rDNS for the sending IP must resolve to the configured mail hostname.
- Forward DNS for the mail hostname must resolve back to the sending IP.
- EHLO hostname must match the configured mail hostname.

### Readiness Checks

Add a production readiness endpoint or command that checks:

- Configured API key is not the default.
- SMTP local hostname is not `mail.boshi.local`.
- Message-ID domain is configured.
- At least one active sending identity exists.
- DKIM key reference can be loaded.
- DNS records for active sending identities are present.
- PTR/rDNS is configured for the outbound IP if detectable.
- Database is reachable.
- Scheduler is active.

### Suppression

Before accepting or claiming delivery:

- Reject suppressed recipients.
- Mark recipient as `Suppressed`.
- Do not perform SMTP network I/O.
- Record suppression reason.

Suppression sources:

- Hard bounce.
- Complaint.
- Manual suppression.
- Policy suppression.

## Inbound SMTP Decision

Inbound SMTP should be separated from outbound product submission.

### Option A: Disable Inbound In Production Initially

Recommended for first production delivery release.

Rules:

- Bind inbound SMTP only when explicitly enabled.
- Default `boshi.smtp.server.enabled=false`.
- Do not expose port 25 inbound unless receiving mail is a product requirement.

### Option B: Harden Inbound Later

If inbound is required:

- Add max connections.
- Add per-IP connection limits.
- Add socket read timeout.
- Advertise EHLO capabilities accurately.
- Enforce recipient domain allowlist.
- Prevent open relay behavior.
- Parse MIME with a real MIME parser.
- Store raw inbound message.
- Keep inbound messages separate from outbound submissions unless explicitly relaying is allowed.
- Add abuse controls and logging.

## Configuration Changes

Target configuration:

```yaml
boshi:
  mail:
    productionMode: true
    messageIdDomain: mail.example.com
    maxRecipientsPerMessage: 1000
    maxBodyBytes: 1048576
    maxAttachmentBytes: 10485760
    maxTotalMessageBytes: 26214400
    allowedCustomHeaderPrefixes:
      - X-

  delivery:
    batchSize: 100
    leaseSeconds: 300
    maxAttempts: 5
    initialRetryDelaySeconds: 300
    maxRetryDelaySeconds: 86400
    backoffMultiplier: 2.0
    perDomainDefaultConcurrency: 2
    perDomainTemporaryFailurePauseSeconds: 900

  smtp:
    localHostname: mail.example.com
    connectTimeoutSeconds: 10
    readTimeoutSeconds: 30
    tlsMode: opportunistic-starttls
    direct:
      port: 25
    server:
      enabled: false
      host: 0.0.0.0
      port: 25
      maxMessageBytes: 10485760
      maxConnections: 100
      readTimeoutSeconds: 60

  dkim:
    enabled: true
    defaultSelector: boshi

  dns:
    servers: 8.8.8.8,1.1.1.1
    lookupTimeoutSeconds: 5
    mxCacheTtlSeconds: 86400
    negativeCacheTtlSeconds: 300
```

Breaking config changes:

- Replace `boshi.smtp.tlsRequired` with `boshi.smtp.tlsMode`.
- Add `boshi.mail.*`.
- Add `boshi.dkim.*`.
- Add `boshi.smtp.server.enabled`.
- Remove legacy top-level `smtp.*` compatibility block.

## Implementation Phases

### Phase 1: Domain And API Redesign

Tasks:

- Replace message domain model with envelope, headers, body, attachments, and options.
- Replace `SubmitEmailRequest` with the production V2 request.
- Add strict validation for header injection.
- Add recipient kind: `To`, `Cc`, `Bcc`.
- Add reply-to and custom header validation.
- Add idempotency key validation.
- Add production size limits.
- Add stable validation error codes.

Tests:

- Text-only message is valid.
- HTML-only message is valid.
- Text plus HTML is valid.
- Empty body is invalid.
- Subject with newline is invalid.
- Display names with non-ASCII are accepted.
- BCC recipients are accepted but marked as BCC.
- Custom header with CR/LF is rejected.
- Non-allowlisted custom header is rejected.
- Oversized body/attachment/metadata/tags are rejected.

### Phase 2: Schema Reset And Storage

Tasks:

- Replace storage tables with the target schema.
- Add recipient public IDs.
- Add attachment records.
- Add sending identity records.
- Add suppression records.
- Add domain delivery state records.
- Add atomic claim queries.
- Add expired lease release query.
- Add idempotency lookup and request-hash enforcement.

Tests:

- Submission persists messages, headers, recipients, and attachments.
- BCC is persisted but never rendered as a header.
- Idempotent duplicate submission returns existing message.
- Idempotency key reuse with different content is rejected.
- Claiming moves recipients to `Delivering`.
- Concurrent claim calls do not return the same recipient.
- Expired leases are released.

### Phase 3: MIME Renderer

Tasks:

- Add `boshi-mail-renderer`.
- Add Jakarta Mail API and Eclipse Angus Mail dependencies.
- Build `MimeMessage` from Boshi domain data.
- Use Jakarta Mail address/header helpers for encoded names and subjects.
- Use Jakarta Mail body parts for text, HTML, attachments, multipart/alternative, multipart/mixed, and optional multipart/related.
- Validate generated transfer encodings and line lengths with tests.
- Implement dot-stuffing as a DATA writer concern.
- Generate RFC-style `Message-ID`.
- Generate `Date`.
- Add parser-backed verification tests using Jakarta Mail and/or Apache Mime4j.

Tests:

- Dot-leading body lines are dot-stuffed.
- Single `.` body line does not terminate DATA.
- Spanish subject with accents is RFC 2047 encoded.
- Emoji subject is encoded.
- Header newline injection is rejected.
- Text and HTML render as multipart/alternative.
- Attachments render as multipart/mixed.
- BCC is not present in rendered headers.
- Long body lines are encoded/wrapped.
- Generated MIME uses CRLF only.
- Boundaries close correctly.
- Rendered output is deterministic with fixed clock/boundary provider.

### Phase 4: DKIM Signing

Tasks:

- Add `org.simplejavamail:utils-mail-dkim` as the primary DKIM signing implementation.
- Spike Apache James jDKIM only if the primary library fails verification or maintenance requirements.
- Add signing identity repository and config.
- Load DKIM private keys from secure refs or environment-backed files.
- Sign the Jakarta Mail `MimeMessage` before SMTP DATA serialization and dot-stuffing.
- Add DKIM verification tests using generated public key.
- Fail production submission if sender domain has no active signing identity.

Tests:

- DKIM signature is added.
- Signature verifies for simple text message.
- Signature verifies for multipart message.
- Signature verifies for attachment message.
- Modified signed header fails verification.
- Missing identity fails in production mode.
- Missing identity can be allowed in development mode if configured.

### Phase 5: SMTP Client Hardening

Tasks:

- Parse EHLO capabilities.
- Add opportunistic STARTTLS.
- Add required STARTTLS mode.
- Re-EHLO after STARTTLS.
- Use rendered MIME output from renderer.
- Send `MAIL FROM` with `SIZE` when possible.
- Parse enhanced status codes.
- Improve failure classification.
- Add per-recipient SMTP transaction tests.

Tests:

- Opportunistic STARTTLS upgrades when advertised.
- Opportunistic STARTTLS continues when not advertised.
- Required STARTTLS fails when not advertised.
- TLS handshake failure is classified separately.
- SMTP `550 5.1.1` maps to invalid recipient/hard bounce.
- SMTP `554 5.7.1` maps to policy rejection.
- SMTP `421` maps to temporary failure.
- Message with dot-leading lines is delivered intact to fake server.

### Phase 6: Queue Safety And Throttling

Tasks:

- Replace read-due processing with atomic claim processing.
- Add `Delivering` state and lease owner fields.
- Add lease recovery scheduler.
- Add per-domain concurrency control.
- Add domain pause after repeated temporary failures.
- Add suppression check before delivery.
- Add dead-letter/permanent failure rules.

Tests:

- Two processors cannot claim the same recipient.
- Expired `Delivering` recipient is released.
- Successful delivery clears lease.
- Failed delivery clears lease and schedules retry or terminal failure.
- Suppressed recipient never opens SMTP connection.
- Paused domain is skipped until pause expires.
- Per-domain concurrency limit is respected.

### Phase 7: Operational Readiness

Tasks:

- Add readiness checks for production config.
- Add active sending identity checks.
- Add DKIM DNS check.
- Add local hostname sanity check.
- Add default secret detection.
- Add metrics counters/timers for submissions, attempts, successes, failures, retries, suppressions, and SMTP latency.
- Add structured logs with `messageId`, `recipientId`, `attemptId`, `domain`, and `failureKind`.

Tests:

- Default API key fails production readiness.
- Default local hostname fails production readiness.
- Missing DKIM identity fails production readiness.
- Healthy config returns ready.
- Metrics increment on delivery success/failure.

### Phase 8: Inbound SMTP Safety

Tasks:

- Add `boshi.smtp.server.enabled`.
- Default inbound SMTP to disabled.
- If enabled, add max connections and socket timeouts.
- Add recipient domain allowlist.
- Add open-relay protection.
- Use Apache Mime4j for inbound MIME parsing, or store raw inbound message only until parsing is required.

Tests:

- Inbound SMTP is not started when disabled.
- Enabled server enforces max message bytes.
- Enabled server rejects unauthorized recipient domains.
- Server does not relay arbitrary inbound mail.
- Socket timeout closes idle sessions.

## Final Test Matrix

Required before production:

- `./gradlew build`
- Full domain validation tests.
- Full API route tests.
- Storage integration tests on reset schema.
- Renderer golden-output tests.
- Renderer property-style tests for CRLF, line length, and dot-stuffing.
- Parser-backed MIME verification tests with Jakarta Mail and/or Apache Mime4j.
- DKIM verification tests.
- SMTP protocol tests with fake local server.
- GreenMail integration tests for SMTP acceptance and message inspection.
- Queue concurrency tests.
- End-to-end HTTP submission to fake DNS and fake SMTP server.
- Production readiness tests.

Minimum end-to-end scenarios:

- Text-only email with non-ASCII subject.
- HTML-only email with dot-leading lines.
- Text plus HTML multipart message.
- Message with CC and BCC.
- Message with Reply-To.
- Message with PDF attachment.
- Temporary SMTP failure followed by retry success.
- Permanent invalid recipient failure.
- Suppressed recipient.
- Concurrent processors claiming the same queue.

## Production Definition Of Done

- Arbitrary UTF-8 subject and display names render correctly.
- Arbitrary text and HTML body lines cannot terminate SMTP DATA.
- Text and HTML are sent as `multipart/alternative`.
- Attachments are supported and encoded.
- Headers are sanitized and folded.
- BCC is never leaked into MIME headers.
- DKIM signing is enabled for production sending identities.
- Queue processing is lease-based and safe across multiple app instances.
- Direct-MX delivery supports opportunistic STARTTLS.
- Per-domain throttling exists.
- Hard bounces can suppress future sends.
- Inbound SMTP is disabled by default or protected against open relay behavior.
- Production readiness fails for unsafe default config.
- The full test matrix passes.

## Recommended Implementation Order

1. Domain/API redesign.
2. Schema reset and storage rewrite.
3. MIME renderer without DKIM.
4. SMTP client integration with renderer.
5. Queue claiming and lease recovery.
6. DKIM signing and sending identities.
7. Suppression and bounce classification.
8. Per-domain throttling.
9. Production readiness checks.
10. Inbound SMTP disable/hardening.

This order fixes content correctness first, then prevents duplicate/concurrent delivery, then improves inbox placement and operations.

# Boshi Project-Scoped Email Platform V1 Plan

## Objective

Boshi V1 is a reusable email delivery microservice for multiple independent products.

The service must not be coupled to one application, workflow, or product domain. A single
Boshi deployment should safely serve different projects such as an auth service, billing
tool, SaaS application, marketplace, or internal admin product without shared template,
sender, idempotency, suppression, or delivery-state collisions.

Breaking API and database changes are allowed for this V1 base. No legacy schema migration
is required because the database can be reset.

## Core Product Model

The core ownership graph is:

```text
Project
  -> API keys
  -> sender identities
  -> DKIM/signing identities
  -> templates and template versions
  -> messages
  -> recipients
  -> suppressions
  -> delivery state and limits
```

Boshi owns email delivery infrastructure concerns:

- Project/API-key authentication.
- Sender identity authorization.
- Template storage and rendering.
- Rendered content validation.
- Message and recipient persistence.
- Queue claiming, retries, and delivery state.
- MIME rendering.
- DKIM signing.
- Direct-MX SMTP delivery.
- Status, stats, and audit history.

Client products own product-specific business concerns:

- User identity and sessions.
- Verification token generation.
- Password reset token generation.
- Subscription, invoice, or billing state.
- Product URLs.
- Business-specific metadata values.

## Integration Surfaces

### Primary V1 Surface: HTTP API

HTTP is the primary V1 integration surface because it supports structured request
validation, templates, variables, metadata, idempotency, and stable error responses.

The HTTP API accepts either:

- Already rendered email content.
- A template key plus variables.

### Compatibility Surface: SMTP Server

Inbound SMTP submission is not the primary V1 template API. SMTP clients normally submit
a finished RFC 5322/MIME message, not a structured template request.

V1 may keep the existing inbound SMTP listener disabled by default. A later SMTP
compatibility phase should add authenticated SMTP submission, MIME parsing/preservation,
STARTTLS, AUTH, and anti-open-relay policy.

## Authentication And Project Resolution

Every API key belongs to one project. Request handlers derive the project from the API key.

Public send requests should not need `projectId`. If `projectId` is accepted for
operator tooling, it must match the authenticated project unless the key is an explicit
system/admin key.

### API Key Rules

- API keys are stored hashed, not plaintext.
- API keys have a public prefix for diagnostics, such as `boshi_live_abc123`.
- Authentication compares hashes in constant-time where practical.
- API keys can be active or revoked.
- API keys are scoped to exactly one project for V1.

### Bootstrap Rule

For development and tests, Boshi may auto-create a bootstrap project from config:

```yaml
boshi:
  bootstrap:
    projectKey: default
    projectName: Default Project
    apiKey: ${BOSHI_API_KEY}
```

Production readiness must fail if the default development key is used.

### Admin Management Key

A server-level admin API key is configured from the environment:

```yaml
boshi:
  admin:
    apiKey: ${BOSHI_ADMIN_API_KEY}
```

This key is only for management operations:

- Create projects.
- Create project API keys.

It must not be used for normal email sending.

Project API keys are returned in plaintext only once when created. Boshi stores only a
SHA-256 hash plus a short prefix for diagnostics.

### Management Endpoints

Create project:

```http
POST /projects
Authorization: Bearer <admin-api-key>
Content-Type: application/json
```

```json
{
  "projectKey": "my-app",
  "name": "My App"
}
```

Create project API key:

```http
POST /projects/{projectId}/api-keys
Authorization: Bearer <admin-api-key>
Content-Type: application/json
```

```json
{
  "name": "production-backend"
}
```

Response:

```json
{
  "projectId": "prj_...",
  "name": "production-backend",
  "key": "boshi_live_...",
  "prefix": "boshi_live_..."
}
```

## Public HTTP API

### Submit Email

```http
POST /emails
Authorization: Bearer <project-api-key>
Content-Type: application/json
```

Rendered content request:

```json
{
  "from": {
    "email": "no-reply@myapp.com",
    "name": "My App"
  },
  "to": [
    {
      "email": "user@example.com",
      "name": "Ada"
    }
  ],
  "cc": [],
  "bcc": [],
  "replyTo": [],
  "content": {
    "subject": "Verify your email",
    "html": "<a href=\"https://myapp.com/verify?token=abc\">Verify</a>",
    "text": "Verify: https://myapp.com/verify?token=abc"
  },
  "headers": {
    "X-Workflow": "signup"
  },
  "attachments": [],
  "tags": ["auth", "verification"],
  "metadata": {
    "workflow": "signup",
    "userId": "123"
  },
  "idempotencyKey": "verify-user-123"
}
```

Template request:

```json
{
  "from": {
    "email": "no-reply@myapp.com",
    "name": "My App"
  },
  "to": [
    {
      "email": "user@example.com",
      "name": "Ada"
    }
  ],
  "template": {
    "key": "auth.verify-email",
    "variables": {
      "name": "Ada",
      "verificationUrl": "https://myapp.com/verify?token=abc"
    }
  },
  "metadata": {
    "workflow": "signup",
    "userId": "123"
  },
  "idempotencyKey": "verify-user-123"
}
```

Rules:

- Exactly one of `content` or `template` is required.
- `metadata` never changes rendered content.
- `template.variables` are only used for rendering.
- `headers` are optional and must pass custom header validation.
- `attachments` are optional and must pass size/type validation.
- Sender identity must belong to the authenticated project.
- The final rendered subject/html/text is stored on `email_messages`.

Response:

```json
{
  "messageId": "msg_...",
  "status": "Queued",
  "recipients": 1
}
```

### Status

```http
GET /emails/{messageId}
Authorization: Bearer <project-api-key>
```

Rules:

- The authenticated project can only read its own messages.
- Missing or cross-project message IDs return `404`.

### List

```http
GET /emails?page=1&limit=20
Authorization: Bearer <project-api-key>
```

Rules:

- Results are scoped to the authenticated project.

### Stats

```http
GET /emails/stats
Authorization: Bearer <project-api-key>
```

Rules:

- Counts are scoped to the authenticated project.

## Template Model

Template keys are project-scoped:

```text
project A -> auth.verify-email
project B -> auth.verify-email
```

Both are valid and independent.

### Tables

`email_templates`:

- `id`
- `project_id`
- `template_key`
- `name`
- `description`
- `created_at_millis`
- `updated_at_millis`

`email_template_versions`:

- `id`
- `project_id`
- `template_id`
- `version`
- `status`: `Draft`, `Active`, `Archived`
- `subject_template`
- `html_template`
- `text_template`
- `required_variables_json`
- `created_at_millis`
- `activated_at_millis`

Indexes and constraints:

- `unique(project_id, template_key)`
- `unique(template_id, version)`
- one active version per template, enforced by application logic for V1

### Placeholder Syntax

Use simple placeholders:

```text
{{name}}
{{verificationUrl}}
```

Variable name rules:

- Starts with a letter.
- Contains letters, numbers, `_`, `.`, or `-`.
- Max 64 characters.

Variable value rules:

- Max configured value length.
- Values are strings in V1.
- Complex product data should be flattened by the client product.

Rendering rules:

- Subject and text variables are inserted as plain text.
- HTML variables are escaped by default.
- Missing variable rejects the request.
- Unresolved placeholder rejects the request.
- Raw/trusted HTML variables are not supported in V1.

## Sender Identity Model

Every accepted message must use a sender identity owned by the authenticated project.

`sending_identities`:

- `id`
- `project_id`
- `email`
- `domain`
- `display_name`
- `status`: `Pending`, `Active`, `Disabled`
- `created_at_millis`
- `updated_at_millis`

V1 acceptance rule:

- If exact sender email is active for project, accept.
- Else if sender domain is active for project, accept.
- Otherwise reject with a stable validation error.

Production deliverability rule:

- Production readiness should require DKIM for active production sender domains.

## DKIM And Domain Verification

Move from one global DKIM config to project/domain signing identities.

`dkim_signing_keys`:

- `id`
- `project_id`
- `domain`
- `selector`
- `private_key_ref`
- `private_key_base64` for local/dev only if no secret backend exists
- `public_key_fingerprint`
- `status`: `Active`, `Disabled`
- `created_at_millis`
- `updated_at_millis`

V1 may keep local Base64 private-key config for development, but the domain model and
repository interfaces should make it possible to move to a secret manager later.

## Storage Model

All product-owned or product-visible data is project-scoped.

### `projects`

- `id`
- `project_id`
- `project_key`
- `name`
- `status`
- `created_at_millis`
- `updated_at_millis`

### `project_api_keys`

- `id`
- `project_id`
- `key_prefix`
- `key_hash`
- `name`
- `status`
- `created_at_millis`
- `last_used_at_millis`
- `revoked_at_millis`

### `email_messages`

- `id`
- `project_id`
- `message_id`
- `idempotency_key`
- `idempotency_hash`
- `sender_email`
- `sender_name`
- `envelope_from`
- `bounce_address`
- `template_key`
- `template_version`
- `subject`
- `text_body`
- `html_body`
- `reply_to_json`
- `custom_headers_json`
- `attachments_json` for V1 small attachment baseline
- `content_hash`
- `content_size_bytes`
- `priority`
- `scheduled_at_millis`
- `submitted_at_millis`
- `expires_at_millis`
- `source_ip`
- `tags_json`
- `metadata_json`

Indexes:

- `unique(project_id, message_id)`
- `unique(project_id, idempotency_key)` when idempotency key is not null
- `index(project_id, submitted_at_millis)`
- `index(project_id, scheduled_at_millis)`
- `index(project_id, sender_email)`

### `email_recipients`

- `id`
- `project_id`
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

- `unique(project_id, recipient_id)`
- `index(project_id, message_id)`
- `index(project_id, status, next_attempt_at_millis)`
- `index(project_id, status, lease_expires_at_millis)`
- `index(project_id, recipient_email)`

### `delivery_attempts`

- `id`
- `project_id`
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

### `suppression_entries`

- `id`
- `project_id`
- `email`
- `reason`
- `source`
- `created_at_millis`
- `expires_at_millis`

Suppression is project-scoped by default. Global suppression can be added later for
abuse/complaint policy.

### `domain_delivery_states`

- `id`
- `project_id`
- `domain`
- `status`
- `consecutive_temporary_failures`
- `consecutive_permanent_failures`
- `last_success_at_millis`
- `last_failure_at_millis`
- `paused_until_millis`
- `updated_at_millis`

Use `project_id + recipient domain` so one product's temporary failures do not pause
another product's delivery.

### `mx_records`

MX records may remain global by recipient domain because DNS results are not product-owned.

## Submission Pipeline

```text
HTTP request
  -> authenticate API key
  -> resolve project
  -> validate request shape
  -> validate sender identity for project
  -> resolve content
       -> direct content, or
       -> active template render
  -> validate rendered content
  -> persist email message
  -> persist recipients
  -> return 202 Accepted
```

SMTP network I/O must not happen on the HTTP request path.

## Delivery Pipeline

```text
scheduler
  -> claim due project-scoped recipients with leases
  -> check project-scoped suppression
  -> check project/domain delivery pause
  -> load message
  -> render MIME
  -> select DKIM identity from project + sender domain
  -> resolve MX records
  -> direct-MX SMTP transaction
  -> record delivery attempt
  -> update recipient state
  -> update project/domain delivery state
```

## Production Readiness Gates

`/ready/production` must fail when:

- Default development API key is configured.
- No active project exists.
- No active API key exists.
- No active sender identity exists for production sending.
- SMTP local hostname is still the development default.
- DKIM is required but no active signing key exists for active sender domains.
- Inbound SMTP is enabled without explicit production SMTP-server hardening config.

## Test Matrix

### Domain

- Project key validation.
- API key hash matching.
- Sender identity ownership validation.
- Template placeholder rendering.
- Missing variables reject.
- Unresolved placeholders reject.
- HTML escaping works.
- Direct content validation works.
- Content/template mutual exclusion rejects.

### Application

- Submit rendered email for authenticated project.
- Submit template email for authenticated project.
- Same template key can exist in two projects.
- Same idempotency key can exist in two projects.
- Same sender email cannot be used by another project unless configured there.
- Project cannot read another project's message.
- Project-scoped status aggregation works.
- Project-scoped stats work.
- Suppression only blocks within the same project.

### Storage

- Project round-trip.
- API key round-trip.
- Sender identity round-trip.
- Template active-version lookup.
- Message save/find scoped by project.
- Recipient queries scoped by project.
- Idempotency uniqueness scoped by project.
- Suppression lookup scoped by project.
- Domain delivery state scoped by project/domain.

### API

- Missing token returns 401.
- Invalid token returns 401.
- Valid token resolves project.
- Rendered content request returns 202.
- Template request returns 202.
- Both content and template returns 400.
- Neither content nor template returns 400.
- Missing template returns 400 or 404 with stable error code.
- Inactive template rejected.
- Unconfigured sender rejected.
- Status/list/stats scoped by project.

### E2E

- Bootstrap project.
- Bootstrap sender identity.
- Bootstrap active template.
- Send template email.
- Deliver through fake SMTP.
- Inspect final MIME body.
- Verify delivered status.
- Verify delivery attempt history.

## Implementation Order

1. Add this V1 plan.
2. Introduce project/auth domain objects and ports.
3. Replace constant global API-key auth with project-aware auth.
4. Add project/sender/template storage.
5. Replace public submit DTO with V1 content/template contract.
6. Add template rendering service.
7. Scope message, recipient, suppression, and stats queries by project.
8. Update delivery workflow to carry project ID.
9. Update DKIM selection to use project/domain identity.
10. Update tests and architecture guards.

## V1 Scope Boundary

In scope:

- HTTP-first product integration.
- Project-scoped API keys.
- Project-scoped sender identities.
- Project-scoped templates and variables.
- Project-scoped messages/status/stats.
- Rendered output persistence.
- Existing direct-MX delivery path adapted to project scope.

Out of scope for this implementation pass:

- Visual template editor.
- Full inbound SMTP provider compatibility.
- Bounce/complaint webhook ingestion.
- Secret manager integration for DKIM private keys.
- Object storage for large attachments.
- Admin UI.

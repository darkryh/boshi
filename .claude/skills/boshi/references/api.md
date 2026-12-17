# Boshi HTTP API

Every example was checked against a running Boshi. Base URL is the nginx address (`https://mail.example.com`) or `http://127.0.0.1:8090` on the server. All bodies are JSON with `Content-Type: application/json`. The Postman collection in `docs/Boshi.postman_collection.json` has the same requests.

## Contents

- Keys and access
- Routes
- Set up a project
- Send an email
- Templates
- Check delivery
- Errors
- Limits and behaviors to know

## Keys and access

| Key | Header | Used for |
| --- | --- | --- |
| Administrator key (`BOSHI_ADMIN_API_KEY`) | `Authorization: Bearer <key>` | Creating projects, project keys, activating sender domains |
| Project key (`BOSHI_API_KEY` for the first project, or created with the admin key) | `Authorization: Bearer <key>` | Sending, templates, status, sender domain requests |

A project key only sees its own project's emails. Keep the admin key away from apps and browsers.

## Routes

| Method and path | Key | Result |
| --- | --- | --- |
| `GET /health` | none | `200 {"status":"UP"}` |
| `GET /ready` | none | `200` or `503` with `components` and `failures` |
| `GET /ready/production` | none | Same, plus production setting checks |
| `POST /projects` | admin | `201` new project |
| `POST /projects/{projectId}/api-keys` | admin | `201` new project key, shown once |
| `POST /projects/{projectId}/sender-identities/activate` | admin | `200` sender domain or address activated |
| `POST /sender-identities` | project | `201` sender domain requested (`Pending`) |
| `POST /templates` | project | `201` template created |
| `POST /emails` | project | `202` email queued |
| `POST /emails/send` | project | Same as `POST /emails` |
| `GET /emails?page=1&limit=20` | project | List of the project's emails |
| `GET /emails/stats` | project | Counts by delivery state |
| `GET /emails/{messageId}` | project | Delivery details per recipient |
| `GET /emails/{messageId}/status` | project | Same as above |

Health and readiness have no key, so restrict them in nginx (see production-setup.md).

## Set up a project

The first project already exists after startup (key `BOSHI_API_KEY`, domain `BOSHI_BOOTSTRAP_SENDER_DOMAIN`). For another app or client:

```sh
# 1. Create the project (admin key)
curl -s https://mail.example.com/projects -H "Authorization: Bearer $ADMIN_KEY" \
  -H 'Content-Type: application/json' -d '{"projectKey":"shop","name":"Shop"}'
# → 201 {"projectId":"prj_…","projectKey":"shop","name":"Shop","status":"Active"}

# 2. Create a sending key for it (admin key). The "key" value is shown only once.
curl -s https://mail.example.com/projects/prj_…/api-keys -H "Authorization: Bearer $ADMIN_KEY" \
  -H 'Content-Type: application/json' -d '{"name":"web"}'
# → 201 {"projectId":"prj_…","name":"web","key":"boshi_live_…","prefix":"boshi_live_…"}

# 3. Activate the domain it may send from (admin key)
curl -s https://mail.example.com/projects/prj_…/sender-identities/activate \
  -H "Authorization: Bearer $ADMIN_KEY" -H 'Content-Type: application/json' \
  -d '{"domain":"shop.example.com"}'
# → 200 {"email":null,"domain":"shop.example.com","status":"Active"}
```

- Add `"email":"orders@shop.example.com"` to allow only that one address instead of the whole domain. The address must belong to the domain.
- A project can request a domain itself with `POST /sender-identities` and its own key; it stays `Pending`, and sending from it fails, until an administrator activates it. Check that the person controls the domain (and has published its SPF and DKIM records) before activating.
- `projectKey` must be unique; repeating it returns `400 "Project already exists"`.

## Send an email

```json
POST /emails
{
  "from": {"email": "billing@shop.example.com", "name": "Shop"},
  "to": [{"email": "ana@example.org", "name": "Ana"}],
  "cc": [{"email": "team@example.org"}],
  "bcc": [],
  "replyTo": [{"email": "help@shop.example.com"}],
  "content": {
    "subject": "Your invoice",
    "html": "<p>Your invoice is ready.</p>",
    "text": "Your invoice is ready."
  },
  "attachments": [{
    "filename": "invoice.pdf",
    "contentType": "application/pdf",
    "contentBase64": "<base64 of the file>"
  }],
  "headers": {"X-Campaign": "q4"},
  "tags": ["invoice"],
  "metadata": {"orderId": "1042"},
  "idempotencyKey": "invoice-1042"
}
```

Response: `202 {"messageId":"…","status":"Queued","recipients":2}`. `202` means Boshi accepted and queued it, not that it arrived.

- `from` and at least one recipient in `to`, `cc` or `bcc` are required. Duplicate addresses are sent once.
- Give exactly one of `content` or `template`. Inside `content`, `subject` is required; send both `html` and `text` when you can.
- For an image shown inside the HTML, add `"contentId":"logo","inline":true` to the attachment and use `<img src="cid:logo">`.
- `tags` and `metadata` are stored with the email for your own tracking.
- The `from` domain must be active for the project, or you get `400 SENDER_DOMAIN_NOT_VERIFIED`.

## Templates

```json
POST /templates
{"key":"welcome","name":"Welcome email","description":"Sent after sign-up",
 "subject":"Welcome, {{ name }}","html":"<p>Hi {{name}}</p>","text":"Hi {{name}}"}
```

Response: `201 {"key":"welcome","version":1,"status":"Active"}`. Send it by replacing `content` with:

```json
"template": {"key": "welcome", "variables": {"name": "Ana"}}
```

- Placeholders look like `{{name}}` or `{{ name }}`. Names start with a letter and may contain letters, digits, `_`, `.` and `-`, up to 64 characters.
- Values are inserted as plain text in `subject` and `text`, and HTML-escaped in `html` (so `<Ana>` shows literally, safely).
- Every placeholder needs a value, even when `variables` is left out. A missing one returns `400 Missing template variable 'name' for subject`. A template with no placeholders can be sent without `variables`.
- Up to 100 variables, each value up to 20,000 characters.
- A template key can't be changed or replaced: creating it again returns `400 Template already exists`. Use a new key (`welcome-v2`) for a new version.

## Check delivery

```sh
curl -s https://mail.example.com/emails/<messageId>/status -H "Authorization: Bearer $PROJECT_KEY"
```

```json
{"messageId":"…","status":"Delivered","recipients":[
  {"recipient":"ana@example.org","status":"Delivered","attempts":1,
   "nextAttemptAtMillis":null,"lastErrorKind":null,"lastErrorMessage":null,
   "deliveredAtMillis":1797549040093}]}
```

| Status | Meaning |
| --- | --- |
| `Queued` | Waiting to be sent |
| `Delivering` | Being sent right now |
| `Delivered` | The recipient's mail server accepted it. It may still land in spam |
| `TemporarilyFailed` | A temporary problem; Boshi retries at `nextAttemptAtMillis` |
| `PermanentlyFailed` | Rejected or out of retries; see `lastErrorKind` and `lastErrorMessage` |
| `Cancelled` | Stopped and will not be sent |

`lastErrorKind` is one of: `DnsFailure`, `ConnectionFailure`, `Timeout`, `TemporarySmtpFailure`, `PermanentSmtpFailure`, `PolicyRejected`, `InvalidRecipient`, `AuthenticationFailure`, `Suppressed`, `DomainThrottled`, `Unknown`. troubleshooting.md explains each.

Times are milliseconds since 1970 (UTC).

`GET /emails/stats` returns `totalMessages`, `queuedRecipients`, `deliveringRecipients`, `deliveredRecipients`, `temporaryFailedRecipients` and `permanentFailedRecipients`. `GET /emails?page=1&limit=20` returns a plain list with `messageId`, `sender`, `subject`, `submittedAtMillis`, `status`, `recipients` and `tagsJson`.

## Errors

Errors are JSON: `{"code":"…","error":"human-readable message"}`.

| HTTP | `code` | Typical cause |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | Body isn't valid JSON, a required field is missing, both or neither of content/template, no recipients, unknown template, missing template variable, duplicate project or template |
| 400 | `INVALID_EMAIL` | An address that isn't a valid email |
| 400 | `SENDER_DOMAIN_NOT_VERIFIED` | The `from` domain isn't active for this project |
| 401 | `UNAUTHORIZED` | Missing, wrong or revoked project key |
| 401 | `UNAUTHORIZED_ADMIN` | Missing or wrong admin key |
| 404 | `MESSAGE_NOT_FOUND` | Unknown message ID, or it belongs to another project |
| 409 | `IDEMPOTENCY_KEY_REUSED` | The `idempotencyKey` was already used for a different email |
| 429 | (no body) | Too many requests (see limits) |
| 500 | `INTERNAL_ERROR` | A server problem, such as the database being down; check `journalctl -u boshi` |
| 503 | (no body) | Outbound mail checks are failing, so sending is paused |

## Limits and behaviors to know

- **Request rate:** about 10 requests per second for the whole server, shared by all clients (`RATE_LIMIT_RPS`). Extra requests get `429`. Space bulk sends out or queue them in your app.
- **Idempotency key:** give each email its own `idempotencyKey` (an order number or a random ID) and send the same key when retrying after a timeout or network error. A retry with the same key and the same email returns the original receipt (`202`, same `messageId`) and sends nothing twice, even when retries arrive at the same moment. The same key with a different subject, body, sender or recipients returns `409 IDEMPOTENCY_KEY_REUSED`. Keys are kept per project for as long as the email is stored.
- **Missing fields:** a body that isn't valid JSON, or lacks a required field, returns `400 INVALID_REQUEST`; the message names the missing fields.
- **Retries:** temporary failures are tried again, up to 5 attempts in total: 5 minutes after the first, then 10, 20 and 40 minutes (the wait doubles, at most one day). After repeated temporary failures to one receiving domain, Boshi pauses that domain for 15 minutes (`DomainThrottled`).
- **Storage:** email bodies are deleted after 14 days, delivery attempts after 90, finished recipients after 30 (settings in production-setup.md). Status lookups for older emails return `404`.

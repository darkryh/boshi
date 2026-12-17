# Troubleshooting

Start with the facts: `journalctl -u boshi -n 100 --no-pager`, `curl -s http://127.0.0.1:8090/ready/production` on the server, and `scripts/check_setup.py`. Then find the symptom below.

## Boshi won't start

| Message in the log | Cause | Fix |
| --- | --- | --- |
| `Set BOSHI_API_KEY` | Missing, or still `12345` | Generate one with `openssl rand -hex 32` |
| `Set a separate BOSHI_ADMIN_API_KEY` | Missing, `admin-dev-key`, or equal to `BOSHI_API_KEY` | Generate a different key |
| `Set SMTP_LOCAL_HOSTNAME for live delivery` | Missing or contains invalid characters | Set it to the mail hostname, e.g. `mail.example.com` |
| `Set BOSHI_PROBE_HOSTS for live delivery` | Missing, empty, or more than two hosts | One or two hostnames, comma-separated |
| `Outbound SMTP preflight failed` | Neither probe host answered on port 25 with encryption | Outbound port 25 is blocked (most common), the probe host is wrong, or DNS fails. Test with `nc -vz -w 5 gmail-smtp-in.l.google.com 25` |
| Database connection errors | Wrong `DB_URL`, user or password, or PostgreSQL not running | `sudo systemctl status postgresql`; test with `psql -h 127.0.0.1 -U boshi boshi` |
| Exits right away with no clear message under systemd | The service can't read the settings file | `EnvironmentFile` path and permissions (`root:boshi`, `640`) |
| `Address already in use` | Something else uses port 8090 | Stop it, or set `BOSHI_SERVER_PORT` and update nginx |

## `/ready/production` says NOT_READY

Each entry in `failures`:

| Failure | Fix |
| --- | --- |
| `database connectivity check failed` | PostgreSQL down or unreachable |
| `scheduler heartbeat is stale or its latest execution failed` | The delivery loop stopped; check the log for errors around it, then restart |
| `outbound SMTP unavailable` | Probe hosts stopped answering on port 25. Sending is paused until two checks in a row (30 s apart) succeed |
| `SMTP listener is enabled but not running` | `SMTP_SERVER_ENABLED=true` but the port is taken. Remove that setting; the inbound listener isn't needed |
| `configuration: boshi.auth.apiKey must not use the default development value` | Set `BOSHI_API_KEY` |
| `configuration: boshi.admin.apiKey must not use the default development value` | Set `BOSHI_ADMIN_API_KEY` |
| `configuration: boshi.smtp.localHostname must be a real production hostname` | Set `SMTP_LOCAL_HOSTNAME` |
| `configuration: boshi.dkim.defaultSelector is required when DKIM is enabled` | Set `BOSHI_DKIM_SELECTOR` |
| `configuration: boshi.dkim.domain is required when DKIM is enabled` | Set `BOSHI_DKIM_DOMAIN` |
| `configuration: boshi.dkim.privateKeyBase64 is required when DKIM is enabled` | Set `BOSHI_DKIM_PRIVATE_KEY_BASE64` |

`components.scheduler` shows `STARTING` for up to two minutes after a start; that's normal.

## API errors

| Response | Meaning and fix |
| --- | --- |
| `401 UNAUTHORIZED` | Wrong project key, or missing `Authorization: Bearer <key>` |
| `401 UNAUTHORIZED_ADMIN` | Project routes need the admin key |
| `400 SENDER_DOMAIN_NOT_VERIFIED` | Activate the `from` domain for this project (api.md, "Set up a project"). A `Pending` domain still fails |
| `400 INVALID_EMAIL` | One of the addresses is malformed |
| `400 Exactly one of content or template is required` | Send `content` or `template`, not both or neither |
| `400 Missing template variable …` | Pass every placeholder in `variables` |
| `404 MESSAGE_NOT_FOUND` | Wrong ID, another project's key, or the email was deleted after the retention period |
| `429` | More than about 10 requests per second in total; slow down |
| `400 Request body is …` | The body isn't valid JSON, or the named fields are missing |
| `409 IDEMPOTENCY_KEY_REUSED` | That `idempotencyKey` was used for a different email; use a new key for a new email |
| `500 INTERNAL_ERROR` | A server error, often the database; check the log |
| `503` with no body | Outbound checks are failing, so sending is paused. See `outbound SMTP unavailable` above |
| `502` or `504` from nginx | Boshi isn't running or is restarting; `systemctl status boshi` |

## Accepted but not delivered

Look at `GET /emails/{messageId}/status`, especially `lastErrorKind` and `lastErrorMessage`:

| `lastErrorKind` | Meaning | Retried? | What to do |
| --- | --- | --- | --- |
| `DnsFailure` | No mail server found for the recipient's domain, or DNS failed | Yes | Check the address; check `DNS_SERVERS` |
| `ConnectionFailure` | Couldn't connect to the recipient's server | Yes | Usually port 25 blocked on your side, or the receiver is down |
| `Timeout` | The receiver didn't answer in time | Yes | Usually temporary |
| `TemporarySmtpFailure` | The receiver said "try later" (4xx), often greylisting or rate limits on a new IP | Yes | Wait; normal for new servers |
| `PermanentSmtpFailure` | The receiver refused it (5xx). The message text says why: unknown user, blocked IP, failed SPF/DKIM/DMARC | No | Read `lastErrorMessage`; fix DNS or reputation |
| `PolicyRejected` | Boshi stopped it, for example the stored email was already deleted | No | Send again |
| `InvalidRecipient` | The address can't receive mail | No | Remove it |
| `AuthenticationFailure` | Logging in to a relay server failed. Normal direct delivery doesn't log in, so this is rare | No | Check the log |
| `Suppressed` | The address is on the project's do-not-send list | No | Expected; don't retry |
| `DomainThrottled` | Too many temporary failures to that domain, so it's paused for 15 minutes | Yes | Wait |
| `Unknown` | Unexpected outcome | Yes | Check the log |

Temporary problems get up to 5 attempts in total over about 75 minutes, then become `PermanentlyFailed`.

## Delivered, but in spam or missing

`Delivered` only means the receiver accepted it. If it lands in spam:

1. Open the email's original source and check `SPF`, `DKIM` and `DMARC`. Any `fail` points to a DNS record (dns-and-dkim.md).
2. Reverse DNS must match `SMTP_LOCAL_HOSTNAME`, and that name must point back to the IP.
3. Check the server IP on a blocklist lookup site. A listed IP needs delisting, or a new one.
4. New IPs have no reputation. Start with small volumes to people who expect the mail, and grow slowly over weeks.
5. Make content look legitimate: a matching From domain, a real reply address, both HTML and text, no link shorteners, and an unsubscribe link for anything that isn't a direct transactional message.
6. For Gmail, register the domain in Google Postmaster Tools to see its reputation and spam rate.

## Local preview problems

| Symptom | Fix |
| --- | --- |
| `Cannot connect to the Docker daemon` | Start Docker Desktop or the Docker service |
| `Use GraalVM 25 with Native Image` | `./run.sh preview` needs GraalVM; use `./run.sh jvm-preview` instead, or set `GRAALVM_HOME` |
| Java version errors | Install JDK 25 and make sure `java -version` shows it |
| Port 8181 in use | Another preview is still running; stop it with `Ctrl+C` |

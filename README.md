# Boshi

Boshi is a self-hosted email delivery service built with Kotlin, Katalyst and PostgreSQL. Submit email over HTTP, track each recipient’s delivery status, and reuse templates across messages. Run it on the JVM or compile it into a standalone executable with GraalVM Native Image.

[Quick start](#quick-start) · [API guide](docs/api.md) · [Postman collection](docs/Boshi.postman_collection.json) · [Configuration](docs/configuration.md) · [Apache 2.0](LICENSE)

## Quick start

Try the mail playground locally with a disposable database and a local SMTP sink. Messages stay on your computer. You can use an example address and inspect the captured message count when you stop the preview.

Install Docker, Python 3.9+ and OpenSSL. Start Docker, clone the repository and choose a runtime.

| Runtime | Additional requirements | Start the playground |
| --- | --- | --- |
| JVM | JDK 25 on your path | `./run.sh jvm-preview` |
| GraalVM Native Image | GraalVM 25 with Native Image, a C toolchain and `GRAALVM_HOME` set | `./run.sh preview` |

Open the local URL printed by the launcher. Send a test message, then press Ctrl+C in the terminal to stop the preview and remove its database.

## Deliver email

The delivery API supports project-scoped keys, sender identities, DKIM signing, HTML and plain text, attachments, and per-recipient retries. It looks up the receiving domain’s mail servers and delivers directly over SMTP.

After [configuring a project and sender](docs/configuration.md), start the application using either command.

**JVM**

```sh
./gradlew :boshi-server:boshi-app:run
```

**GraalVM Native Image**

```sh
./run.sh app
```

Here’s a simple request for your own installation. Set `BOSHI_URL` and `PROJECT_TOKEN` locally. Replace the example addresses with an authorized sender and a consenting recipient.

```sh
curl --fail-with-body "$BOSHI_URL/emails" \
  -H "Authorization: Bearer $PROJECT_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "from": {"email": "billing@example.com", "name": "Billing"},
    "to": [{"email": "reader@example.org"}],
    "content": {"subject": "Invoice ready", "text": "Your invoice is ready."},
    "idempotencyKey": "invoice-1042"
  }'
```

HTTP `202` means Boshi queued the message. Use the returned `messageId` with `GET /emails/{messageId}/status` to check delivery attempts. Reuse the same idempotency key when retrying a single submission.

## Explore the API

Import the [Postman collection](docs/Boshi.postman_collection.json) for request bodies, authentication examples, response checks and pagination. The [API guide](docs/api.md) explains how to use the collection with your own environment.

## Development

Run `./gradlew clean build` with Docker available for integration tests. Run `python3 scripts/ci/check-postman.py` to check the collection against the Kotlin routes. For native validation, compile both applications and run the smoke tests.

```sh
./gradlew :boshi-server:boshi-app:nativeCompile :boshi-server:boshi-demo:nativeCompile
python3 scripts/ci/native-smoke.py
```

## License

Boshi is licensed under the [Apache License, Version 2.0](LICENSE). See [Security](SECURITY.md) for responsible disclosure.

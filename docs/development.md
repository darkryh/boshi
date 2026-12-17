# Developing Boshi

Boshi is built with Kotlin, [Katalyst](https://github.com/darkryh/katalyst) and PostgreSQL. It runs on the JVM or as a standalone executable compiled with GraalVM Native Image.

## Run the playground

Both options need Docker, Python 3.9+ and OpenSSL.

| Runtime | Additional requirements | Command |
| --- | --- | --- |
| JVM | JDK 25 on your path | `./run.sh jvm-preview` |
| GraalVM Native Image | GraalVM 25 with Native Image, a C toolchain and `GRAALVM_HOME` set | `./run.sh preview` |

## Run the delivery application

[Configure a project and sender](configuration.md) first, then choose a runtime.

**JVM**

```sh
./gradlew :boshi-server:boshi-app:run
```

**GraalVM Native Image**

```sh
./run.sh app
```

## Submit a message

Set `BOSHI_URL` and `PROJECT_TOKEN` locally. Replace the example addresses with an authorized sender and a consenting recipient.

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

## Build and test

Run the full build with Docker available for integration tests. Then check the Postman collection against the Kotlin routes.

```sh
./gradlew clean build
python3 scripts/ci/check-postman.py
```

For native validation, compile both applications and run the smoke tests.

```sh
./gradlew :boshi-server:boshi-app:nativeCompile :boshi-server:boshi-demo:nativeCompile
python3 scripts/ci/native-smoke.py
```

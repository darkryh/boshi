# Boshi HTTP API

Import [Boshi.postman_collection.json](Boshi.postman_collection.json) in Postman with **Import → Files**. Select an environment for your own installation. The collection ships with blank service URLs and credentials.

## Configure Postman

| Variable | Value |
| --- | --- |
| `baseUrl` | Application origin without a trailing slash |
| `adminToken` | Administrator bearer token for provisioning |
| `projectToken` | Project bearer token for delivery and templates |
| `projectId`, `messageId` | Saved automatically by successful create and submit requests |
| `projectKey`, `templateKey` | Unique names for your test project and template |
| `senderDomain`, `recipient` | An authorized sending domain and a mailbox you may contact |
| `page`, `limit` | Pagination, initially 1 and 20 |
| `deliveryKey`, `demoKey` | A new UUID by default. Set a fixed UUID before retrying the same operation |
| `demoUrl` | Playground web origin printed by the preview launcher |
| `demoServiceUrl` | Direct playground service origin for operator checks only |
| `turnstileProof` | Fresh single-use token for the configured hostname and send action. Leave blank in the local preview |

Store tokens only in unshared local values. Enter the token without the Bearer prefix. Remove any environment variables that shadow automatically captured IDs. Avoid exporting credentials, response bodies containing keys, or recipient data.

## Try the playground

Start a [local preview](../README.md#quick-start), set `demoUrl`, then run **Playground → Queue a fixed test email**. The request sends an origin header and a UUID idempotency key. The local preview captures mail. For a live challenge, use the browser form.

The playground accepts two submissions per UTC day per network and two per recipient, up to 50 across the service. A repeated request with the same key and recipient returns the original receipt. A different recipient with that key returns 409. Failed verification or an excluded recipient returns 403. A daily limit returns 429 with a Retry-After header.

## Try the application

Use a disposable installation with local mail capture for collection runs. Live requests may create persistent projects, grant access or send actual email. Run only the requests you intend to use. Allow at least 250 ms between requests with the default rate limits.

1. Check **Health** and **Readiness**. Production readiness can return 503 in a sandbox. Check the response for configuration failures.
2. Create a project and issue a key. Copy the returned `key` into your local `projectToken` for manual requests. In a collection run the key is scoped to that run.
3. Register a sender domain with the project token. An administrator should verify ownership before activating it.
4. Submit plain text, or create a template and use the alternate send route. Both examples enqueue mail.
5. Inspect the message status and per-recipient attempts. A successful submission alone does not confirm inbox placement.

## Route reference

| Service | Method and path | Authorization |
| --- | --- | --- |
| Application | `GET /health` | Service access |
| Application | `GET /ready` | Service access |
| Application | `GET /ready/production` | Operator access |
| Application | `POST /projects` | Administrator |
| Application | `POST /projects/{projectId}/api-keys` | Administrator |
| Application | `POST /sender-identities` | Project |
| Application | `POST /projects/{projectId}/sender-identities/activate` | Administrator |
| Application | `POST /templates` | Project |
| Application | `POST /emails` | Project |
| Application | `POST /emails/send` | Project |
| Application | `GET /emails` | Project |
| Application | `GET /emails/stats` | Project |
| Application | `GET /emails/{messageId}` | Project |
| Application | `GET /emails/{messageId}/status` | Project |
| Playground | `GET /ready` | Direct service access |
| Playground | `POST /v1/demo/send` | Browser proof in live mode |

Restrict health and readiness diagnostics at the network boundary. They do not require bearer tokens.

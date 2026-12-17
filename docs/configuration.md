# Configuring an installation

Use the [local preview](../README.md#quick-start) to try Boshi without live credentials. For delivery, provide settings through the process environment or a secret manager. Keep environment files outside Git.

## Delivery application

| Setting | Purpose |
| --- | --- |
| `KATALYST_PROFILE` | Use `prod` for live deployments |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `DB_DRIVER` | PostgreSQL JDBC connection, dedicated database user and driver `org.postgresql.Driver` |
| `BOSHI_API_KEY`, `BOSHI_ADMIN_API_KEY` | Separate strong bootstrap and administrator credentials |
| `BOSHI_BOOTSTRAP_SENDER_DOMAIN` | Domain controlled by the operator |
| `SMTP_LOCAL_HOSTNAME` | Fully qualified EHLO name with matching forward and reverse DNS |
| `BOSHI_PROBE_HOSTS` | One or two comma-separated SMTP endpoints authorized for recurring STARTTLS checks |
| `DNS_SERVERS` | Trusted recursive resolvers, separated by commas |
| `BOSHI_DKIM_ENABLED`, `BOSHI_DKIM_SELECTOR`, `BOSHI_DKIM_DOMAIN` | Enable signing and select the published key and domain |
| `BOSHI_DKIM_PRIVATE_KEY_BASE64` | Base64-encoded PKCS#8 DER signing key |
| `SMTP_DIRECT_REQUIRE_STARTTLS` | Set to `true` to require encryption for direct delivery |

Provision the database before starting the service. Publish and verify SPF, DKIM and DMARC for the sending domain. Confirm that the network provider allows direct outbound SMTP. Startup checks negotiate STARTTLS and quit without submitting mail. Delivery pauses when recurring checks fail.

Use a bootstrap project or follow the [Postman setup](api.md) to create another project. Use project credentials for submissions. Keep administrator credentials outside client applications.

## Operating a playground

The playground has its own configuration and limited HTTP contract. Isolate service accounts, databases, signing keys and deployment permissions. On shared infrastructure, enforce resource limits and outbound network restrictions for each workload. Block access to internal services and metadata. Sharing an outbound IP also shares mail reputation.

Use HTTPS and a trusted proxy that replaces the client address header. Only the fixed-message submission route and static assets should be public. Protect live submissions with server-verified Turnstile tokens. Start with an allowlist, monitor bounces and abuse reports, and verify opt-outs before opening access. Keep a tested backup and recovery procedure.

### Publish the website automatically

Changes to `site/` on `main` publish to the demo server through the **Publish demo website** workflow. Set it up once:

1. In the `native-demo` GitHub environment, set the variables `DEMO_HOST`, `DEMO_TURNSTILE_SITE_KEY` and `DEMO_ABUSE_ADDRESS`.
2. Run `ops/native/enable-site-deploy.sh user@demo-server` from your computer. It asks for the server password and lets the existing deployment key publish the website files.
3. Set the repository variable `SITE_DEPLOY_READY` to `true`.

The workflow compares the live pages with the published files and fails if they differ.

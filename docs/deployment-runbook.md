# Boshi Backend Deployment Runbook

## Deployment contract

Every pull request and push to `main` runs `.github/workflows/backend.yml` on an Ubuntu runner with
Docker. The workflow requires the complete Gradle suite, real PostgreSQL migration validation,
shell validation, and deployment failure-path tests. A push to `main` deploys the exact uploaded JAR
that passed those gates; the deploy job never rebuilds it.

The production host keeps immutable releases under `/opt/boshi/releases`. `current` is an atomic
symlink selected by `ops/deploy/deploy_boshi.sh`. Before switching, the host produces and verifies a
custom-format PostgreSQL dump. A deployment succeeds only when:

1. systemd reports `boshi.service` active;
2. `/ready/production` reports database, scheduler, SMTP configuration, and production config ready;
3. the response identifies the expected Git revision; and
4. when `BOSHI_REQUIRE_SMTP=true`, port 25 returns an SMTP banner and accepts `EHLO`.

Any failed gate restores the previous symlink, restarts the service, verifies that it recovered, and
returns failure to GitHub Actions.

## GitHub production environment

The `production` environment contains:

| Name | Kind | Purpose |
|---|---|---|
| `BOSHI_DEPLOY_HOST` | secret | SSH host or IP |
| `BOSHI_DEPLOY_USER` | secret | restricted deployment account |
| `BOSHI_DEPLOY_PORT` | secret | SSH port |
| `BOSHI_DEPLOY_SSH_KEY` | secret | private deployment key |
| `BOSHI_DEPLOY_KNOWN_HOSTS` | secret | pinned SSH host-key line |
| `BOSHI_REQUIRE_SMTP` | variable | `true` only when inbound SMTP is enabled and port 25 must gate deploys |

Do not use `StrictHostKeyChecking=accept-new`. Rotate the pinned known-host entry deliberately after
verifying a host-key change through the hosting provider console.

## Database migrations

Production uses `BoshiMigrationFeature`, an explicit catalog backed by Katalyst's checksum/history
runner. Migration `1_baseline_mail_schema` records the schema that existed before migration history.
It is idempotent for the existing host and creates the complete schema on a fresh database.

After every migration pass, `BoshiSchemaValidator` verifies the exact PostgreSQL table and sequence
catalog and rejects unexpected pending DDL. The generic Katalyst schema policy is set to `none()`:
Katalyst alpha04 does not expose auto-discovered migrations through the interface queried by its
stock migration feature, and Exposed 1.3.0 reports a false qualified-create/unqualified-drop pair
for every correctly placed identity sequence. Boshi ignores only those known pairs after proving
the authoritative sequence locations through `information_schema`; every other drift remains fatal.

Rules:

- Never edit an applied migration or its checksum.
- Add a new migration for every change.
- Add every new migration to `BoshiMigrationCatalog`; the real-PostgreSQL integration test executes
  that same catalog and validator.
- Use expand/contract changes so the previous JAR remains compatible after a code rollback.
- A JAR rollback never reverses database writes or schema migrations.
- Destructive contract migrations ship only after all runnable retained releases no longer depend
  on the old shape.

Backups are root-owned mode `0600` files in `/opt/boshi/backups` and are verified with
`pg_restore --list`. Restoring a backup is a deliberate maintenance operation because it discards
writes made after the dump; it is never part of automatic rollback.

## Host bootstrap

Copy both bootstrap files, then run once with root privileges:

```bash
scp ops/deploy/bootstrap_boshi.sh ops/deploy/boshi_db_backup.sh xtory:/tmp/
ssh -t xtory 'sudo bash /tmp/bootstrap_boshi.sh'
```

The bootstrap is idempotent. It installs the hardened systemd unit, the fixed-function backup
helper, scoped sudo permissions, release metadata for the existing baseline, memory limits, and the
`CAP_NET_BIND_SERVICE` capability needed if inbound SMTP binds port 25. If `BOSHI_ADMIN_API_KEY` is
missing or still `admin-dev-key`, it writes a random 256-bit root-only value without printing it;
an existing non-default value is preserved. It verifies a database dump before restarting the
existing service.

## Normal operation

- Push to `main`: validate and deploy automatically.
- Re-run a deployment: dispatch `Boshi Backend CI and Deployment` with `deploy=true`.
- Inspect live state: `curl http://127.0.0.1:8090/ready/production` on the host.
- List releases: `find /opt/boshi/releases -mindepth 1 -maxdepth 1 -type d -printf '%f\n' | sort`.
- View logs: `journalctl -u boshi.service --since today`.

## Manual rollback

Dispatch `Boshi Manual Rollback` and enter a release directory such as
`20260713T190000Z_8bae7c9a1234`. The workflow verifies the selected release. If that release cannot
become ready, the rollback script restores the release that was active when it started.

Legacy timestamp-only release directories remain selectable during the transition. They have no
Git revision metadata, so new automated releases are preferred.

## Recovery

If both the new and previous releases fail readiness:

1. Stop automatic retries and inspect `journalctl -u boshi.service`.
2. Confirm PostgreSQL is reachable and check migration checksum/schema errors.
3. Select the newest compatible retained release.
4. Prefer a forward-fix migration over restoring the database.
5. Restore a dump only after identifying the exact recovery point and accepting loss of later
   writes.

The host has limited memory and no swap, so Boshi uses a single-process restart rather than running
two JVM releases concurrently.

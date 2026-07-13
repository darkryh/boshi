#!/usr/bin/env bash
# One-time, idempotent root setup for automated Boshi releases.
set -Eeuo pipefail

[[ "$(id -u)" -eq 0 ]] || { echo "Run with sudo/root" >&2; exit 1; }

DEPLOY_USER="${DEPLOY_USER:-darkryh}"
SERVICE_NAME="${SERVICE_NAME:-boshi.service}"
APP_ROOT="${APP_ROOT:-/opt/boshi}"
RELEASES_DIR="$APP_ROOT/releases"
CURRENT_LINK="$APP_ROOT/current"
ENV_FILE="${ENV_FILE:-/etc/default/boshi-env}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

id "$DEPLOY_USER" >/dev/null 2>&1 || { echo "Deploy user does not exist: $DEPLOY_USER" >&2; exit 1; }
[[ -f "$SCRIPT_DIR/boshi_db_backup.sh" ]] || { echo "boshi_db_backup.sh must accompany bootstrap_boshi.sh" >&2; exit 1; }
command -v openssl >/dev/null || { echo "openssl is required" >&2; exit 1; }

ensure_secret() {
  local name="$1"
  local insecure_default="$2"
  local prefix="$3"
  local current=""
  local generated=""
  local temporary=""

  current="$(sed -n "s/^${name}=//p" "$ENV_FILE" | tail -n 1)"
  if [[ -n "$current" && "$current" != "$insecure_default" ]]; then
    echo "SECRET_OK name=$name action=preserved"
    return 0
  fi

  generated="${prefix}$(openssl rand -hex 32)"
  temporary="$(mktemp)"
  awk -v name="$name" -v value="$generated" '
    BEGIN { replaced = 0 }
    index($0, name "=") == 1 {
      if (!replaced) print name "=" value
      replaced = 1
      next
    }
    { print }
    END { if (!replaced) print name "=" value }
  ' "$ENV_FILE" >"$temporary"
  install -o root -g root -m 0600 "$temporary" "$ENV_FILE"
  rm -f "$temporary"
  echo "SECRET_OK name=$name action=generated"
}

echo "==> Preparing release layout"
install -d -m 0750 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "$APP_ROOT" "$RELEASES_DIR" "$APP_ROOT/state"
install -d -m 0700 -o root -g root "$APP_ROOT/backups"
if [[ -f "$APP_ROOT/deploy.lock" ]]; then
  rm -f "$APP_ROOT/deploy.lock"
fi

if [[ -L "$CURRENT_LINK" ]]; then
  target="$(readlink -f "$CURRENT_LINK")"
  if [[ -f "$target/boshi-server.jar" && ! -f "$target/release.env" ]]; then
    sha="$(sha256sum "$target/boshi-server.jar" | awk '{print $1}')"
    cat >"$target/release.env" <<LEGACY
BOSHI_RELEASE_SHA=legacy
BOSHI_ARTIFACT_SHA256=$sha
LEGACY
    chown "$DEPLOY_USER:$DEPLOY_USER" "$target/release.env"
    chmod 0640 "$target/release.env"
  fi
fi

echo "==> Installing fixed-function database backup helper"
install -o root -g root -m 0755 "$SCRIPT_DIR/boshi_db_backup.sh" /usr/local/sbin/boshi-db-backup

echo "==> Installing hardened systemd unit"
cat >"/etc/systemd/system/$SERVICE_NAME" <<UNIT
[Unit]
Description=Boshi production - SMTP mail platform
After=network-online.target postgresql.service
Wants=network-online.target

[Service]
Type=simple
User=$DEPLOY_USER
Group=$DEPLOY_USER
WorkingDirectory=$APP_ROOT
Environment=KATALYST_PROFILE=prod
Environment=KATALYST_TUI_ENABLED=false
Environment=KATALYST_TELEMETRY_ENABLED=true
Environment=XDG_STATE_HOME=$APP_ROOT/state
Environment="JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=70.0 -XX:+ExitOnOutOfMemoryError"
EnvironmentFile=$ENV_FILE
EnvironmentFile=-$CURRENT_LINK/release.env
ExecStart=/usr/bin/java -jar $CURRENT_LINK/boshi-server.jar
Restart=on-failure
RestartSec=5s
SuccessExitStatus=143
TimeoutStartSec=90s
TimeoutStopSec=45s
KillSignal=SIGTERM
LimitNOFILE=524288
MemoryHigh=1280M
MemoryMax=1536M
OOMPolicy=stop
UMask=0027

NoNewPrivileges=true
PrivateTmp=true
PrivateDevices=true
ProtectSystem=full
ProtectHome=true
ProtectKernelTunables=true
ProtectKernelModules=true
ProtectControlGroups=true
LockPersonality=true
RestrictAddressFamilies=AF_UNIX AF_INET AF_INET6
ReadWritePaths=$APP_ROOT
AmbientCapabilities=CAP_NET_BIND_SERVICE
CapabilityBoundingSet=CAP_NET_BIND_SERVICE

[Install]
WantedBy=multi-user.target
UNIT
chmod 0644 "/etc/systemd/system/$SERVICE_NAME"

echo "==> Locking secrets and installing scoped sudo policy"
chown root:root "$ENV_FILE"
chmod 0600 "$ENV_FILE"
ensure_secret BOSHI_ADMIN_API_KEY admin-dev-key boshi_admin_
cat >/etc/sudoers.d/boshi-deploy <<SUDOERS
# Managed by bootstrap_boshi.sh. The deploy account may only control Boshi and run the fixed backup helper.
$DEPLOY_USER ALL=(root) NOPASSWD: /usr/bin/systemctl restart $SERVICE_NAME, /usr/bin/systemctl start $SERVICE_NAME, /usr/bin/systemctl stop $SERVICE_NAME, /usr/local/sbin/boshi-db-backup
SUDOERS
chmod 0440 /etc/sudoers.d/boshi-deploy
visudo -cf /etc/sudoers.d/boshi-deploy

echo "==> Verifying a database backup before restarting"
/usr/local/sbin/boshi-db-backup "bootstrap_$(date -u +%Y%m%dT%H%M%SZ)"

systemctl daemon-reload
systemctl enable "$SERVICE_NAME"
systemctl restart "$SERVICE_NAME"
for _ in $(seq 1 45); do
  if curl --fail --silent --max-time 5 http://127.0.0.1:8090/health >/dev/null 2>&1; then
    echo "BOOTSTRAP_OK service=$SERVICE_NAME current=$(readlink -f "$CURRENT_LINK")"
    exit 0
  fi
  sleep 2
done

journalctl -u "$SERVICE_NAME" -n 80 --no-pager >&2 || true
echo "Boshi failed its bootstrap health gate" >&2
exit 1

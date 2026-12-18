# Production setup on a VPS

Follow the steps in order. Each one ends with a quick check, so a mistake shows up where it happens. Replace `example.com`, `mail.example.com` and `203.0.113.10` with the person's own domain, mail hostname and server IP.

## Contents

1. Choose a server and provider
2. Prepare Linux
3. Firewall and ports
4. PostgreSQL
5. Build Boshi
6. Settings file
7. Run as a service
8. nginx and HTTPS
9. DNS and DKIM
10. First project and first email
11. Validate, back up and update

## 1. Choose a server and provider

- **Size:** 1 vCPU and 1–2 GB RAM is enough to run Boshi and PostgreSQL for small volumes. Building the native executable needs much more (see native-builds.md); build elsewhere if the server is small.
- **OS:** a current Debian or Ubuntu LTS. Commands below use `apt` and `ufw`.
- **A dedicated IP** that has not been used for spam. Check it on a blocklist lookup site before you start; a listed IP will hurt delivery from day one.

### Port 25 and reverse DNS by provider

Boshi must connect **out** on TCP port 25. Many providers block it on new accounts, and the reverse DNS (PTR) record is always set in the provider's panel, not at your DNS host. Policies change, so confirm with the provider; `check_setup.py` tests port 25 directly.

| Provider | Outbound port 25 | Reverse DNS (PTR) |
| --- | --- | --- |
| Hetzner Cloud | Blocked on new accounts. Request unblocking in the console once the account has a paid invoice | Server → Networking → edit reverse DNS |
| DigitalOcean | Blocked; support rarely unblocks. Not a good fit | Set automatically from the Droplet name, so name it `mail.example.com` |
| AWS EC2 | Restricted. Submit the "remove email sending limitations" request, which also sets reverse DNS | Requested together with the port 25 form, needs an Elastic IP |
| Google Cloud | Always blocked. Not usable for direct delivery | — |
| Microsoft Azure | Blocked for most subscription types | — |
| Akamai / Linode | Blocked on new accounts; open a support ticket | Linode → Network → edit rDNS |
| Vultr | Blocked by default; request through support | Server → Settings → IPv4 → reverse DNS |
| OVHcloud | Usually open | Control panel → IP → modify reverse |
| Contabo, IONOS and others | Varies; ask support before buying | Usually in the panel or by ticket |

If the provider will not open port 25, Boshi cannot deliver from that server. Choose another provider rather than trying to work around it.

Also decide about **IPv6**: if the server has a public IPv6 address, the PTR, SPF and outbound checks must cover it too, or receivers like Gmail may reject mail sent over IPv6. If you cannot set an IPv6 PTR, disable IPv6 on the server.

## 2. Prepare Linux

```sh
sudo apt update && sudo apt upgrade -y
sudo apt install -y postgresql nginx certbot python3-certbot-nginx ufw dnsutils curl openssl
sudo hostnamectl set-hostname mail.example.com
sudo timedatectl set-ntp true
sudo useradd --system --user-group --home-dir /opt/boshi --shell /usr/sbin/nologin boshi
sudo install -d -o boshi -g boshi -m 0750 /opt/boshi
sudo install -d -m 0750 /etc/boshi
```

Use SSH keys, disable password login for SSH, and keep the system updated (`unattended-upgrades` on Debian/Ubuntu). An accurate clock matters for DKIM signatures and TLS.

## 3. Firewall and ports

| Port | Direction | Why | Open to the internet? |
| --- | --- | --- | --- |
| 22 TCP | in | SSH | Yes, ideally only from your IP |
| 80 TCP | in | HTTPS certificate renewal and redirect | Yes |
| 443 TCP | in | nginx in front of the Boshi API | Yes |
| 25 TCP | **out** | Delivering mail to recipients' servers | Outbound only |
| 53 UDP/TCP | out | DNS lookups for recipients' mail servers | Outbound only |
| 8090 TCP | local | Boshi API, `127.0.0.1` only | **No** |
| 5432 TCP | local | PostgreSQL | **No** |
| 25 TCP | in | Boshi's optional inbound SMTP listener | **No**, leave it disabled |

```sh
sudo ufw default deny incoming
sudo ufw default allow outgoing
sudo ufw allow OpenSSH
sudo ufw allow 'Nginx Full'
sudo ufw enable
nc -vz -w 5 gmail-smtp-in.l.google.com 25   # must say "succeeded" or "open"
```

If the last command times out, the provider still blocks outbound port 25 (see step 1). Some providers also have a cloud firewall in their panel; it must allow the same ports.

## 4. PostgreSQL

Boshi creates and updates its own tables on startup. It only needs an empty database and a user that owns it.

```sh
DB_PASSWORD=$(openssl rand -hex 24); echo "Save this: $DB_PASSWORD"
sudo -u postgres psql -c "CREATE USER boshi WITH PASSWORD '$DB_PASSWORD';"
sudo -u postgres psql -c "CREATE DATABASE boshi OWNER boshi;"
```

Keep PostgreSQL listening on localhost only (the Debian/Ubuntu default).

## 5. Build Boshi

**Download (recommended for x86-64 Linux servers).** Use the latest version from https://github.com/darkryh/boshi/releases:

```sh
VERSION=v1.0.0
cd /tmp
curl -fLO https://github.com/darkryh/boshi/releases/download/$VERSION/boshi-app-linux-x64
curl -fLO https://github.com/darkryh/boshi/releases/download/$VERSION/SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing      # must print: boshi-app-linux-x64: OK
sudo install -o root -g boshi -m 0750 boshi-app-linux-x64 /opt/boshi/boshi-app
```

Start command: `/opt/boshi/boshi-app`. It needs no Java. Check `uname -m` prints `x86_64` first; for ARM servers (`aarch64`), build from source.

**Or build from source.** Pick one:

- **JVM** (simplest, runs anywhere with Java 25): build with `./gradlew :boshi-server:boshi-app:installDist`, copy `boshi-server/boshi-app/build/install/boshi-app/` to `/opt/boshi/jvm/` on the server, and install JDK 25 there. Start command: `/opt/boshi/jvm/bin/boshi-app`.
- **Native** (faster start, less memory, no Java on the server): build on Linux with GraalVM as described in [native-builds.md](native-builds.md), then copy `boshi-server/boshi-app/build/native/nativeCompile/boshi-app` to `/opt/boshi/boshi-app`. Start command: `/opt/boshi/boshi-app`.

```sh
sudo chown -R root:boshi /opt/boshi && sudo chmod -R g+rX,o-rwx /opt/boshi
```

## 6. Settings file

Create `/etc/boshi/boshi.env`. Generate the keys, never reuse the examples.

```sh
openssl rand -hex 32   # run twice: one for BOSHI_API_KEY, one for BOSHI_ADMIN_API_KEY
```

```ini
KATALYST_PROFILE=prod
BOSHI_MAIL_MODE=live

# Database
DB_URL=jdbc:postgresql://127.0.0.1:5432/boshi
DB_USERNAME=boshi
DB_PASSWORD=<database password>
DB_DRIVER=org.postgresql.Driver

# Keys: different values, at least 32 random characters each
BOSHI_API_KEY=<first project's sending key>
BOSHI_ADMIN_API_KEY=<administrator key>
BOSHI_BOOTSTRAP_SENDER_DOMAIN=example.com

# Mail identity: must match the server's reverse DNS
SMTP_LOCAL_HOSTNAME=mail.example.com
BOSHI_PROBE_HOSTS=gmail-smtp-in.l.google.com,mx1.example.net
SMTP_DIRECT_REQUIRE_STARTTLS=false
DNS_SERVERS=1.1.1.1,9.9.9.9

# DKIM signing (step 9 creates the key)
BOSHI_DKIM_ENABLED=true
BOSHI_DKIM_SELECTOR=boshi1
BOSHI_DKIM_DOMAIN=example.com
BOSHI_DKIM_PRIVATE_KEY_BASE64=<one line of base64>
```

```sh
sudo chown root:boshi /etc/boshi/boshi.env && sudo chmod 640 /etc/boshi/boshi.env
```

What each part does:

- `BOSHI_PROBE_HOSTS`: one or two outside mail servers Boshi connects to on port 25 at startup and every 30 seconds. It only says hello, starts encryption and quits, never sending mail. Use large, stable receivers (a big provider's MX host, or your own mail provider's). If none respond, Boshi refuses to start, and while running it pauses sending.
- `SMTP_DIRECT_REQUIRE_STARTTLS=true` refuses to deliver to servers that don't support encryption. Safer, but a few small receivers will then fail.
- `DNS_SERVERS`: resolvers Boshi uses to find recipients' mail servers. Use trusted public ones or your provider's.
- Optional tuning, with defaults: `BOSHI_DELIVERY_MAX_ATTEMPTS=5` (attempts in total), `BOSHI_DELIVERY_INITIAL_RETRY_DELAY=300` (seconds, doubling each time up to `BOSHI_DELIVERY_MAX_RETRY_DELAY=86400`), `BOSHI_RETENTION_MESSAGE_BODY_DAYS=14`, `BOSHI_RETENTION_DELIVERY_ATTEMPT_DAYS=90`, `BOSHI_RETENTION_TERMINAL_RECIPIENT_DAYS=30`, `RATE_LIMIT_RPS=10`.
- `BOSHI_SERVER_HOST` and `BOSHI_SERVER_PORT` change where the API listens (default `127.0.0.1:8090`). Keep it on `127.0.0.1` behind nginx.
- Leave `SMTP_SERVER_ENABLED` unset. That inbound listener accepts mail without a password and is not meant to be exposed.

## 7. Run as a service

`/etc/systemd/system/boshi.service` (use `/opt/boshi/jvm/bin/boshi-app` for a JVM build):

```ini
[Unit]
Description=Boshi email server
Wants=network-online.target
After=network-online.target postgresql.service

[Service]
User=boshi
Group=boshi
WorkingDirectory=/opt/boshi
EnvironmentFile=/etc/boshi/boshi.env
ExecStart=/opt/boshi/boshi-app
Restart=on-failure
RestartSec=15
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
ReadWritePaths=/opt/boshi

[Install]
WantedBy=multi-user.target
```

```sh
sudo systemctl daemon-reload
sudo systemctl enable --now boshi
journalctl -u boshi -n 50 --no-pager
curl -s http://127.0.0.1:8090/ready/production
```

`/ready/production` answers `"status":"READY"` when everything is in place. Otherwise its `failures` list says what's missing (see troubleshooting.md).

## 8. nginx and HTTPS

Point an `A` record for `mail.example.com` at the server first (step 9), then:

`/etc/nginx/sites-available/boshi`:

```nginx
server {
    listen 80;
    server_name mail.example.com;
    location / { return 301 https://$host$request_uri; }
}

server {
    listen 443 ssl http2;
    server_name mail.example.com;
    # certbot fills in ssl_certificate lines

    client_max_body_size 25m;          # room for attachments
    add_header X-Content-Type-Options nosniff always;

    # Health and readiness reveal configuration: keep them local.
    location ~ ^/(health|ready) { allow 127.0.0.1; deny all; proxy_pass http://127.0.0.1:8090; }

    # Project administration: only from your own IP.
    location /projects { allow 198.51.100.7; deny all; proxy_pass http://127.0.0.1:8090; include proxy_params; }

    location / {
        proxy_pass http://127.0.0.1:8090;
        include proxy_params;
        proxy_read_timeout 30s;
    }
}
```

```sh
sudo ln -s /etc/nginx/sites-available/boshi /etc/nginx/sites-enabled/
sudo nginx -t && sudo systemctl reload nginx
sudo certbot --nginx -d mail.example.com
```

Replace `198.51.100.7` with the administrator's own IP, or remove that block and call `/projects` over an SSH tunnel to `127.0.0.1:8090`. Apps then call `https://mail.example.com/emails`.

## 9. DNS and DKIM

Create the DKIM key and publish the records in [dns-and-dkim.md](dns-and-dkim.md): `A` for the mail hostname, PTR at the provider, SPF, DKIM and DMARC. Restart Boshi after adding the DKIM settings: `sudo systemctl restart boshi`.

## 10. First project and first email

On startup Boshi creates a first project whose sending key is `BOSHI_API_KEY` and whose active sender domain is `BOSHI_BOOTSTRAP_SENDER_DOMAIN`. Send a test to an address you own:

```sh
curl --fail-with-body https://mail.example.com/emails \
  -H "Authorization: Bearer $BOSHI_API_KEY" -H 'Content-Type: application/json' \
  -d '{"from":{"email":"hello@example.com","name":"Example"},
       "to":[{"email":"you@your-mailbox.example"}],
       "content":{"subject":"Boshi test","text":"It works."}}'
```

Then check `GET /emails/{messageId}/status` until it says `Delivered`, and open the email's original source in the mailbox: look for `spf=pass`, `dkim=pass` and `dmarc=pass`. More projects, keys and sender domains are in [api.md](api.md).

## 11. Validate, back up and update

- **Validate:** run `python3 .claude/skills/boshi/scripts/check_setup.py --env /etc/boshi/boshi.env --domain example.com --hostname mail.example.com --public-url https://mail.example.com` on the server and fix every `FAIL`.
- **Back up** the database daily and keep copies off the server: `sudo -u postgres pg_dump -Fc boshi > /var/backups/boshi-$(date +%F).dump`. Test restoring one into a scratch database now and then. Also back up `/etc/boshi/boshi.env` somewhere safe, since it holds the DKIM key.
- **Update:** build the new version, stop Boshi, back up, replace the executable (or JVM folder), start it, and check `/ready/production`. Keep the previous executable to roll back. Boshi upgrades the database itself on start.
- **Watch:** `journalctl -u boshi -f`, `GET /emails/stats` for failures, and Google Postmaster Tools for reputation at Gmail.

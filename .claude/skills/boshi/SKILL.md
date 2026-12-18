---
name: boshi
description: Help people install, configure, run and use Boshi, the self-hosted email server in this repository. Covers trying it locally, preparing a VPS (Hetzner, DigitalOcean, AWS, OVH and others), opening port 25, DNS records (PTR, SPF, DKIM, DMARC), creating DKIM keys, PostgreSQL, nginx with HTTPS, systemd, JVM or GraalVM native builds, the HTTP API (projects, keys, sender domains, templates, sending, status), and fixing delivery or startup problems. Use it whenever someone asks how to set up, deploy, secure, check or troubleshoot Boshi, send email through it, or why mail is not arriving, even if they only mention "my email server", port 25, DKIM, SPF or "emails go to spam" in this project.
---

# Boshi for operators

Boshi is an email server people run on their own machine. Their app sends a message to Boshi over HTTP, and Boshi delivers it straight to each recipient's mail server over SMTP, retries when needed, and reports the result per recipient.

The people using this skill want a working, trustworthy setup. They usually don't care how Boshi is built. Talk about what they need to do, in plain words, and keep source-code details out unless they ask.

## Pick the path

| The person wants to | Read |
| --- | --- |
| Try Boshi without a server | "Try it locally" below |
| Put Boshi in production on a VPS | [references/production-setup.md](references/production-setup.md) |
| Understand DNS, DKIM, SPF, DMARC or reverse DNS | [references/dns-and-dkim.md](references/dns-and-dkim.md) |
| Build or run the native GraalVM executable | [references/native-builds.md](references/native-builds.md) |
| Send email or call any route | [references/api.md](references/api.md) |
| Fix an error, a startup failure or mail in spam | [references/troubleshooting.md](references/troubleshooting.md) |
| Check that a server is ready for production | `scripts/check_setup.py` (see "Validate a server") |

Read only the file for the current question. For a first production install, go through production-setup.md in order; it points to the others at the right moment.

## Facts to keep straight

- **nginx is recommended, not built in.** Boshi speaks plain HTTP on localhost; nginx (or another reverse proxy) adds HTTPS and limits who can reach admin and health routes.
- **Ports.** Boshi's API listens on `127.0.0.1:8090` by default, so it is only reachable through nginx on the same machine. Boshi delivers mail **out** on port 25, which many VPS providers block until you ask. Inbound SMTP is off by default; leave it off. The public firewall needs only 22 (SSH), 80 and 443.
- **Two keys.** `BOSHI_API_KEY` becomes the first project's sending key. `BOSHI_ADMIN_API_KEY` manages projects and must be different. Boshi refuses to start in live mode with the development defaults (`12345`, `admin-dev-key`) or with the two keys equal.
- **Live startup needs** `SMTP_LOCAL_HOSTNAME` (the server's mail hostname, matching its reverse DNS) and `BOSHI_PROBE_HOSTS` (one or two outside SMTP servers Boshi may check on port 25). If neither probe host answers with STARTTLS, Boshi exits with `Outbound SMTP preflight failed`. It rechecks every 30 seconds while running and pauses sending, with HTTP 503, while checks fail.
- **Sender domains.** Boshi only sends from addresses whose domain (or exact address) is active for the project. The first project gets `BOSHI_BOOTSTRAP_SENDER_DOMAIN` automatically; its default is `example.com`, so always set it.
- **Production profile.** Set `KATALYST_PROFILE=prod`. `GET /ready/production` then also checks that keys, hostname and DKIM settings are real, and lists anything missing.
- **Ready-made download for Linux x86-64.** Each release on GitHub (https://github.com/darkryh/boshi/releases) has `boshi-app-linux-x64`, a single executable that needs no Java, plus `SHA256SUMS`. For other systems (ARM servers, macOS), build from source: JVM with JDK 25, or native with GraalVM 25. A native build only runs on the operating system and CPU type it was built on.

## Try it locally

Needs Docker running, JDK 25, Python 3.9+ and OpenSSL.

```sh
git clone https://github.com/darkryh/boshi.git
cd boshi
./run.sh jvm-preview
```

It starts a throwaway database and a fake mail server, then prints a local link. Messages never leave the computer. `Ctrl+C` stops everything and deletes the database. `./run.sh preview` does the same with the native build (needs GraalVM, see native-builds.md).

## Validate a server

`scripts/check_setup.py` checks a real installation and prints a pass, warn or fail line for each item, with the fix. Run it on the VPS itself, because only the server can test its own outbound port 25:

```sh
python3 .claude/skills/boshi/scripts/check_setup.py \
  --env /etc/boshi/boshi.env --domain example.com --hostname mail.example.com \
  --public-url https://mail.example.com
```

If the repository isn't on the server, copy just that one file there; it needs only Python 3 and the `dig` command (`dnsutils`). It checks the settings file, the server's public IP and matching reverse DNS, SPF, DKIM (and that the published key matches the private key), DMARC, outbound port 25, the local firewall, nginx, the systemd service and `/ready/production`. Every option is optional except `--domain`; it skips what it cannot reach and says so. It never sends an email or changes anything.

When helping someone, prefer running this and explaining its output over guessing. If they can't run it, ask for the output of the specific command it would have used.

## How to help well

- Ask which provider and Linux distribution they use when it changes the steps (port 25 unblocking and reverse DNS are set in the provider's panel).
- Never invent values. Use placeholders such as `example.com`, `mail.example.com` and `203.0.113.10`, and tell the person to replace them.
- Treat API keys, the DKIM private key and the database password as secrets: keep them in the env file with `chmod 600`, never in Git, chat logs or client apps.
- Suggest testing with an address the person owns before real users, and warming up slowly: new servers and IPs have no reputation, and big first batches land in spam.

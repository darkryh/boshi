#!/usr/bin/env python3
"""Check that a Boshi installation is ready for production.

Run it on the server. It only reads files, asks DNS, opens test connections to the
probe hosts on port 25 (saying hello and quitting, like Boshi does) and calls Boshi's
own readiness endpoint. It never sends email and never changes anything.

    python3 check_setup.py --domain example.com --hostname mail.example.com \
        --env /etc/boshi/boshi.env --public-url https://mail.example.com

Exit code 0 when nothing failed, 1 otherwise.
"""
import argparse
import base64
import ipaddress
import json
import os
import re
import shutil
import socket
import ssl
import stat
import subprocess
import urllib.error
import urllib.request

RESULTS = []
COLORS = {"PASS": "\033[32m", "WARN": "\033[33m", "FAIL": "\033[31m", "SKIP": "\033[90m"}


def report(level, title, detail=""):
    RESULTS.append(level)
    color = COLORS[level] if os.isatty(1) else ""
    reset = "\033[0m" if color else ""
    print(f"{color}{level:4}{reset}  {title}")
    if detail:
        for line in detail.splitlines():
            print(f"      {line}")


def section(name):
    print(f"\n== {name}")


def run(*command, data=None):
    try:
        done = subprocess.run(command, input=data, capture_output=True, timeout=20)
        return done.returncode, done.stdout.decode(errors="replace"), done.stderr.decode(errors="replace")
    except (OSError, subprocess.TimeoutExpired) as error:
        return 127, "", str(error)


def dig(kind, name):
    if not shutil.which("dig"):
        return None
    code, out, _ = run("dig", "+short", kind, name)
    if code != 0:
        return []
    return [line.strip() for line in out.splitlines() if line.strip()]


def txt(name):
    records = dig("TXT", name)
    if records is None:
        return None
    # dig prints long records as several quoted chunks; join them.
    return ["".join(re.findall(r'"((?:[^"\\]|\\.)*)"', r)) or r for r in records]


def read_env(path):
    values = {}
    with open(path) as handle:
        for raw in handle:
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            values[key.strip()] = value.strip().strip('"').strip("'")
    return values


def check_env(path, args):
    section("Settings file")
    if not path:
        report("SKIP", "No --env given", "Pass the settings file, usually /etc/boshi/boshi.env")
        return {}
    try:
        env = read_env(path)
    except OSError as error:
        report("FAIL", f"Can't read {path}", f"{error}\nRun with sudo, or check the path.")
        return {}
    mode = stat.S_IMODE(os.stat(path).st_mode)
    if mode & 0o007:
        report("FAIL", f"{path} is readable by every user", "Run: sudo chown root:boshi FILE && sudo chmod 640 FILE")
    else:
        report("PASS", f"{path} is private")

    def need(key, title, fix, ok=lambda v: bool(v)):
        value = env.get(key, "")
        report("PASS" if ok(value) else "FAIL", title, "" if ok(value) else fix)
        return value

    need("KATALYST_PROFILE", "Production profile (KATALYST_PROFILE=prod)", "Add KATALYST_PROFILE=prod", lambda v: v == "prod")
    if env.get("BOSHI_MAIL_MODE", "live") != "live":
        report("FAIL", "BOSHI_MAIL_MODE is not live", "Remove BOSHI_MAIL_MODE or set it to live")
    for key in ("DB_URL", "DB_USERNAME", "DB_PASSWORD"):
        need(key, f"{key} is set", f"Add {key}; see production-setup.md step 4")
    api = need("BOSHI_API_KEY", "BOSHI_API_KEY is a strong, non-default key",
               "Generate one with: openssl rand -hex 32", lambda v: len(v) >= 32 and v != "12345")
    admin = need("BOSHI_ADMIN_API_KEY", "BOSHI_ADMIN_API_KEY is strong and different from BOSHI_API_KEY",
                 "Generate a different one with: openssl rand -hex 32",
                 lambda v: len(v) >= 32 and v != "admin-dev-key" and v != api)
    del admin
    bootstrap = env.get("BOSHI_BOOTSTRAP_SENDER_DOMAIN", "example.com")
    if bootstrap == "example.com" and args.domain != "example.com":
        report("FAIL", "BOSHI_BOOTSTRAP_SENDER_DOMAIN is unset or example.com", f"Set it to {args.domain}")
    elif args.domain and bootstrap.lower() != args.domain.lower():
        report("WARN", f"First project's sender domain is {bootstrap}, not {args.domain}")
    else:
        report("PASS", f"First project's sender domain is {bootstrap}")
    hostname = env.get("SMTP_LOCAL_HOSTNAME", "")
    if not hostname or hostname == "mail.boshi.local" or not re.fullmatch(r"[A-Za-z0-9.-]+\.[A-Za-z]{2,}", hostname):
        report("FAIL", "SMTP_LOCAL_HOSTNAME is a real hostname", "Set it to the mail hostname, e.g. mail.example.com")
    elif args.hostname and hostname.lower() != args.hostname.lower():
        report("FAIL", f"SMTP_LOCAL_HOSTNAME is {hostname}, not {args.hostname}", "They must match the reverse DNS name")
    else:
        report("PASS", f"SMTP_LOCAL_HOSTNAME is {hostname}")
    probes = [p.strip() for p in env.get("BOSHI_PROBE_HOSTS", "").split(",") if p.strip()]
    if 1 <= len(probes) <= 2:
        report("PASS", "BOSHI_PROBE_HOSTS lists " + ", ".join(probes))
    else:
        report("FAIL", "BOSHI_PROBE_HOSTS needs one or two hosts", "Example: BOSHI_PROBE_HOSTS=gmail-smtp-in.l.google.com")
    if env.get("BOSHI_DKIM_ENABLED", "false").lower() == "true":
        missing = [k for k in ("BOSHI_DKIM_SELECTOR", "BOSHI_DKIM_DOMAIN", "BOSHI_DKIM_PRIVATE_KEY_BASE64") if not env.get(k)]
        if missing:
            report("FAIL", "DKIM is enabled but incomplete", "Add " + ", ".join(missing))
        else:
            report("PASS", "DKIM signing is enabled")
        if args.domain and env.get("BOSHI_DKIM_DOMAIN", "").lower() not in ("", args.domain.lower()):
            report("WARN", f"DKIM signs as {env['BOSHI_DKIM_DOMAIN']}, not {args.domain}",
                   "DMARC passes only when the DKIM domain matches the From domain")
    else:
        report("FAIL", "DKIM signing is off", "Without DKIM most mail goes to spam. See dns-and-dkim.md")
    if env.get("SMTP_SERVER_ENABLED", "false").lower() == "true":
        report("FAIL", "Inbound SMTP listener is enabled", "It accepts mail without a password. Remove SMTP_SERVER_ENABLED")
    host = env.get("BOSHI_SERVER_HOST", "127.0.0.1")
    if host not in ("127.0.0.1", "localhost", "::1"):
        report("WARN", f"API listens on {host}", "Keep it on 127.0.0.1 behind nginx")
    return env


def local_addresses():
    found = set()
    code, out, _ = run("ip", "-o", "addr", "show", "scope", "global")
    if code == 0:
        found.update(m.split("/")[0] for m in re.findall(r"inet6? (\S+)", out))
    return found


def check_dns(args, env):
    section("DNS")
    if shutil.which("dig") is None:
        report("SKIP", "dig is not installed", "Install it: sudo apt install dnsutils")
        return
    hostname = args.hostname or env.get("SMTP_LOCAL_HOSTNAME")
    ips = []
    if hostname:
        ips = [ip for ip in dig("A", hostname) if re.fullmatch(r"[\d.]+", ip)]
        ips6 = [ip for ip in dig("AAAA", hostname) if ":" in ip]
        if ips:
            report("PASS", f"{hostname} points to {', '.join(ips)}")
        else:
            report("FAIL", f"{hostname} has no A record", "Add an A record for it at your DNS host")
        mine = local_addresses()
        if mine and ips and not set(ips) & mine:
            report("WARN", f"{hostname} doesn't point to this server", f"This server has: {', '.join(sorted(mine))}")
        public_v6 = [a for a in mine if ":" in a and ipaddress.ip_address(a).is_global]
        if public_v6 and not ips6:
            report("WARN", "This server has public IPv6 but the hostname has no AAAA record",
                   "Add AAAA and an IPv6 PTR, include it in SPF, or disable IPv6 for sending")
        for ip in ips + ips6:
            names = [n.rstrip(".").lower() for n in dig("PTR", ipaddress.ip_address(ip).reverse_pointer)]
            if hostname.lower() in names:
                report("PASS", f"Reverse DNS of {ip} is {hostname}")
            else:
                report("FAIL", f"Reverse DNS of {ip} is {', '.join(names) or 'missing'}",
                       f"Set the PTR for {ip} to {hostname} in your VPS provider's panel")
    else:
        report("SKIP", "No --hostname given, so A and reverse DNS weren't checked")

    domain = args.domain
    records = [r for r in txt(domain) if r.lower().startswith("v=spf1")]
    if len(records) == 1:
        spf = records[0]
        covered = any(f"ip4:{ip}" in spf for ip in ips) or re.search(r"\s(a|mx)(\s|$)", spf)
        if covered:
            report("PASS", f"SPF allows this server: {spf}")
        elif "include:" in spf or "redirect=" in spf:
            report("WARN", f"SPF doesn't list {', '.join(ips) or 'the server IP'} directly: {spf}",
                   "Fine if an include: covers it; otherwise add ip4:<server IP>")
        else:
            report("FAIL", f"SPF doesn't allow this server: {spf}", "Add ip4:<server IP> before the ~all or -all")
        if spf.rstrip().endswith("+all"):
            report("FAIL", "SPF ends with +all, which lets anyone send as you", "Use ~all or -all")
    elif not records:
        report("FAIL", f"{domain} has no SPF record", f"Add TXT @: v=spf1 ip4:<server IP> ~all")
    else:
        report("FAIL", f"{domain} has {len(records)} SPF records", "Merge them into one")

    selector = env.get("BOSHI_DKIM_SELECTOR") or args.selector
    if selector:
        name = f"{selector}._domainkey.{env.get('BOSHI_DKIM_DOMAIN') or domain}"
        found = [r for r in txt(name) if "p=" in r]
        if not found:
            report("FAIL", f"No DKIM record at {name}", "Publish the public key (dns-and-dkim.md)")
        else:
            published = re.search(r"p=([A-Za-z0-9+/=]+)", found[0].replace(" ", ""))
            expected = dkim_public_key(env.get("BOSHI_DKIM_PRIVATE_KEY_BASE64", ""))
            if not published:
                report("FAIL", f"DKIM record at {name} has an empty key")
            elif expected is None:
                report("PASS", f"DKIM record found at {name}", "Pass --env to also compare it with the private key")
            elif expected == published.group(1):
                report("PASS", f"DKIM record at {name} matches the private key")
            else:
                report("FAIL", f"DKIM record at {name} doesn't match the private key",
                       "Republish the public key made from BOSHI_DKIM_PRIVATE_KEY_BASE64")
    else:
        report("SKIP", "No DKIM selector known", "Pass --env or --selector")

    dmarc = [r for r in txt(f"_dmarc.{domain}") if r.lower().startswith("v=dmarc1")]
    if dmarc:
        policy = re.search(r"p=(\w+)", dmarc[0])
        report("PASS", f"DMARC: {dmarc[0]}",
               "Policy is none: fine to start, tighten once reports look clean" if policy and policy.group(1) == "none" else "")
    else:
        report("FAIL", f"No DMARC record at _dmarc.{domain}", "Add TXT _dmarc: v=DMARC1; p=none; rua=mailto:dmarc@" + domain)


def dkim_public_key(private_b64):
    if not private_b64 or not shutil.which("openssl"):
        return None
    try:
        der = base64.b64decode(private_b64)
    except ValueError:
        return None
    try:
        done = subprocess.run(["openssl", "pkey", "-inform", "DER", "-pubout", "-outform", "DER"],
                              input=der, capture_output=True, timeout=20)
    except (OSError, subprocess.TimeoutExpired):
        return None
    return base64.b64encode(done.stdout).decode() if done.returncode == 0 and done.stdout else None


def check_port25(env):
    section("Outbound port 25")
    hosts = [p.strip() for p in env.get("BOSHI_PROBE_HOSTS", "").split(",") if p.strip()] or ["gmail-smtp-in.l.google.com"]
    for host in hosts:
        try:
            with socket.create_connection((host, 25), timeout=8) as sock:
                banner = sock.recv(512).decode(errors="replace").strip()
                sock.sendall(b"QUIT\r\n")
            if banner.startswith("220"):
                report("PASS", f"Connected to {host}:25", banner[:90])
            else:
                report("WARN", f"{host}:25 answered unexpectedly", banner[:90])
        except OSError as error:
            report("FAIL", f"Can't reach {host} on port 25 ({error})",
                   "Your provider probably blocks outbound port 25. Ask them to open it (production-setup.md)")


def check_machine(env):
    section("This machine")
    if not shutil.which("ss"):
        report("SKIP", "ss is not available, so listening ports weren't checked")
    else:
        _, out, _ = run("ss", "-ltnH")
        port = env.get("BOSHI_SERVER_PORT", "8090")
        listeners = [line.split()[3] for line in out.splitlines() if len(line.split()) > 3]
        for name, number in (("Boshi API", port), ("PostgreSQL", "5432")):
            bound = [l for l in listeners if l.rsplit(":", 1)[-1] == number]
            public = [l for l in bound if not re.match(r"(127\.|\[::1\]|::1|localhost)", l)]
            if not bound:
                report("WARN" if name == "PostgreSQL" else "FAIL", f"Nothing listens on port {number} ({name})")
            elif public:
                report("FAIL", f"{name} listens on {', '.join(public)}", "Bind it to 127.0.0.1 only")
            else:
                report("PASS", f"{name} listens only locally")
        if any(l.rsplit(":", 1)[-1] == "25" for l in listeners):
            report("WARN", "Something listens on port 25 here", "Boshi doesn't need inbound SMTP; close it unless you run a mail inbox")
    code, out, _ = run("ufw", "status")
    if code == 0 and "Status: active" in out:
        risky = [line for line in out.splitlines() if re.match(r"\s*(8090|5432|25)(/tcp)?\s+ALLOW", line)]
        report("FAIL" if risky else "PASS", "Firewall is active" + (" but opens internal ports" if risky else ""),
               "\n".join(risky))
    elif code == 0:
        report("WARN", "ufw firewall is inactive", "See production-setup.md step 3")
    else:
        report("SKIP", "ufw not found or needs sudo; check your firewall manually")
    code, out, _ = run("systemctl", "is-active", "boshi")
    if code == 127:
        report("SKIP", "systemctl not available")
    else:
        report("PASS" if out.strip() == "active" else "FAIL", f"boshi service is {out.strip() or 'missing'}",
               "" if out.strip() == "active" else "sudo systemctl enable --now boshi; journalctl -u boshi -n 50")
    if shutil.which("nginx"):
        code, _, err = run("nginx", "-t")
        if code == 0:
            report("PASS", "nginx configuration is valid")
        elif "permission" in err.lower():
            report("SKIP", "nginx -t needs sudo")
        else:
            report("FAIL", "nginx configuration has errors", err.strip()[-300:])
    else:
        report("WARN", "nginx is not installed", "Apps need HTTPS in front of Boshi (production-setup.md step 8)")


def http(url, timeout=8):
    request = urllib.request.Request(url, headers={"User-Agent": "boshi-check"})
    try:
        with urllib.request.urlopen(request, timeout=timeout, context=ssl.create_default_context()) as response:
            return response.status, response.read().decode(errors="replace")
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode(errors="replace")


def check_boshi(env, args):
    section("Boshi")
    port = env.get("BOSHI_SERVER_PORT", "8090")
    try:
        code, body = http(f"http://127.0.0.1:{port}/ready/production")
        data = json.loads(body)
        if code == 200:
            report("PASS", "Boshi reports READY for production", json.dumps(data.get("components", {})))
        else:
            report("FAIL", "Boshi reports NOT_READY", "\n".join(data.get("failures", [])) + "\nSee troubleshooting.md")
    except (OSError, ValueError) as error:
        report("FAIL", f"Can't reach Boshi on 127.0.0.1:{port} ({error})", "Is the service running?")
    if not args.public_url:
        report("SKIP", "No --public-url given, so HTTPS wasn't checked")
        return
    base = args.public_url.rstrip("/")
    try:
        code, _ = http(base + "/emails")
        report("PASS" if code == 401 else "WARN", f"{base}/emails answers {code} over valid HTTPS",
               "" if code == 401 else "Expected 401 without a key")
    except (OSError, ssl.SSLError) as error:
        report("FAIL", f"Can't reach {base} over HTTPS ({error})", "Check nginx, the certificate and the firewall")
        return
    for path in ("/ready/production", "/health"):
        try:
            code, _ = http(base + path)
            report("WARN" if code == 200 else "PASS", f"{path} is {'public' if code == 200 else 'not public'}",
                   "Restrict it in nginx (production-setup.md step 8)" if code == 200 else "")
        except OSError:
            pass


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--domain", required=True, help="Domain you send from, e.g. example.com")
    parser.add_argument("--hostname", help="Mail hostname, e.g. mail.example.com")
    parser.add_argument("--env", help="Boshi settings file, e.g. /etc/boshi/boshi.env")
    parser.add_argument("--selector", help="DKIM selector, if --env isn't given")
    parser.add_argument("--public-url", help="HTTPS address apps use, e.g. https://mail.example.com")
    parser.add_argument("--skip", action="append", default=[], choices=["port25", "machine", "boshi"],
                        help="Skip a group of checks (repeatable), e.g. when not running on the server")
    args = parser.parse_args()
    env = check_env(args.env, args)
    check_dns(args, env)
    if "port25" not in args.skip:
        check_port25(env)
    if "machine" not in args.skip:
        check_machine(env)
    if "boshi" not in args.skip:
        check_boshi(env, args)
    failed, warned = RESULTS.count("FAIL"), RESULTS.count("WARN")
    print(f"\n{failed} failed, {warned} warnings, {RESULTS.count('PASS')} passed")
    raise SystemExit(1 if failed else 0)


if __name__ == "__main__":
    main()

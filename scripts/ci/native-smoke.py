"""Exercise the built executables with disposable Postgres and loopback SMTP only."""
import base64
import concurrent.futures
import contextlib
import http.client
import http.server
import json
import os
from pathlib import Path
import secrets
import socket
import socketserver
import subprocess
import sys
import threading
import time
import uuid

messages = []
unavailable = threading.Event()


class Sink(socketserver.StreamRequestHandler):
    def handle(self):
        if unavailable.is_set():
            self.wfile.write(b"421 maintenance\r\n")
            return
        self.wfile.write(b"220 sink.test ready\r\n")
        for line in self.rfile:
            command = line.split()[0]
            if command == b"QUIT":
                self.wfile.write(b"221 bye\r\n")
                return
            if command == b"DATA":
                self.wfile.write(b"354 send\r\n")
                body = bytearray()
                for part in self.rfile:
                    if part == b".\r\n":
                        break
                    body.extend(part)
                messages.append(bytes(body))
            self.wfile.write(b"250 ok\r\n")


def docker(*args):
    return subprocess.check_output(["docker", *args], text=True).strip()


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def request(path, body=None, headers=None):
    conn = http.client.HTTPConnection("127.0.0.1", port, timeout=10)
    try:
        conn.request("POST" if body else "GET", path, json.dumps(body) if body else None,
                     {"Content-Type": "application/json", **(headers or {})})
        response = conn.getresponse()
        return response.status, response.read()
    finally:
        conn.close()


@contextlib.contextmanager
def running(legacy_jar=None):
    command = [exe]
    runtime = env
    if legacy_jar:
        # A fresh PostgreSQL instance contains no pending mail. Never submit to the old worker.
        command = [os.environ.get("LEGACY_JAVA", "java"), "-jar", legacy_jar]
        runtime = dict(env, KATALYST_PROFILE="dev", SERVER_HOST="127.0.0.1",
                       KATALYST_TUI_ENABLED="false", KATALYST_TELEMETRY_ENABLED="false")
    with subprocess.Popen(command, env=runtime) as proc:
        try:
            for _ in range(100):
                assert proc.poll() is None, "Exited during startup"
                try:
                    if request("/ready")[0] == 200:
                        break
                except OSError:
                    pass
                time.sleep(.2)
            else:
                raise RuntimeError("Readiness timed out")
            rss = subprocess.check_output(["ps", "-o", "rss=", "-p", str(proc.pid)], text=True).strip()
            print("Ready RSS KiB", rss)
            yield
        finally:
            if proc.poll() is None:
                proc.terminate()
                try:
                    proc.wait(timeout=12)
                except subprocess.TimeoutExpired:
                    proc.kill()
                    raise


class Playground(http.server.BaseHTTPRequestHandler):
    """Local-only proxy for manual testing with a disposable SMTP sink."""

    def do_GET(self):
        name = "index.html" if self.path == "/" else self.path[1:]
        types = {"index.html": "text/html", "site.js": "text/javascript",
                 "site.css": "text/css", "privacy.html": "text/html",
                 "favicon.svg": "image/svg+xml"}
        if name not in types:
            return self.send_error(404)
        self.send_response(200)
        self.send_header("Content-Type", types[name] + "; charset=utf-8")
        self.end_headers()
        self.wfile.write((Path("site") / name).read_bytes())

    def do_POST(self):
        if self.path != "/v1/demo/send":
            return self.send_error(404)
        if self.headers.get("Origin") != "http://127.0.0.1:8181":
            return self.send_error(403)
        size = int(self.headers.get("Content-Length", 0))
        if not 0 < size <= 4096:
            return self.send_error(413)
        code, body = request(self.path, json.loads(self.rfile.read(size)), {
            "X-Real-IP": self.client_address[0], "Idempotency-Key": self.headers["Idempotency-Key"]})
        self.send_response(code)
        self.send_header("Content-Type", "application/json" if code == 202 else "text/plain")
        self.end_headers()
        self.wfile.write(body)


def preview():
    with running(), http.server.ThreadingHTTPServer(("127.0.0.1", 8181), Playground) as server:
        print("Local SMTP sink at http://127.0.0.1:8181 · Ctrl+C to stop", flush=True)
        if browser_test:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            try:
                subprocess.run(["node", "scripts/ci/browser/playground.cjs"], check=True, timeout=60)
                for _ in range(60):
                    if len(messages) >= 2:
                        break
                    time.sleep(.25)
                assert len(messages) == 2 and all(b"DKIM-Signature:" in msg for msg in messages)
                print("BROWSER_SMOKE_OK")
            finally:
                server.shutdown()
            return
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            print("Captured messages:", len(messages))


def send(index):
    return request("/v1/demo/send", {"recipient": "tester@example.com", "proof": ""},
                   {"X-Real-IP": "192.0.2.1", "Idempotency-Key": str(uuid.UUID(int=index))})


def recovery():
    # Exercise the production polling interval and hysteresis without changing service settings.
    with running():
        for down, expected in ((True, 503), (False, 200)):
            if down:
                unavailable.set()
            else:
                unavailable.clear()
            for _ in range(80):
                if request("/ready")[0] == expected:
                    break
                time.sleep(1)
            else:
                raise AssertionError(f"Readiness did not become {expected}")
            if down:
                assert send(11)[0] == 503
                assert not messages
            else:
                assert send(11)[0] == 202
            print("Recovery readiness", expected, flush=True)
    print("SMTP_RECOVERY_OK")


def exercise(module):
    if module == "app" and os.environ.get("LEGACY_JAR"):
        with running(os.environ["LEGACY_JAR"]):
            assert request("/health")[0] == 200
        print("LEGACY_SCHEMA_READY")
    with running():
        if module == "demo":
            assert request("/projects", {"name": "deny"})[0] == 404
            assert request("/emails", {"name": "deny"})[0] == 404
            assert request("/v1/demo/send", {"recipient": "test@example.com"})[0] == 400
            for invalid in ({"recipient": "tester@example.com", "proof": "", "from": "bad@example.org"},
                            {"recipient": "a@x.org,b@y.org", "proof": ""}, ["unexpected"]):
                assert request("/v1/demo/send", invalid, {"X-Real-IP": "192.0.2.1",
                               "Idempotency-Key": str(uuid.uuid4())})[0] == 400
            with concurrent.futures.ThreadPoolExecutor(max_workers=10) as pool:
                results = list(pool.map(send, range(20)))
            assert sorted(code for code, _ in results) == [202]*2 + [429]*18, results
            accepted = next(i for i, result in enumerate(results) if result[0] == 202)
            assert send(accepted) == results[accepted]
            assert request("/v1/demo/send", {"recipient": "other@example.com", "proof": ""}, {
                "X-Real-IP": "192.0.2.1", "Idempotency-Key": str(uuid.UUID(int=accepted))})[0] == 409
            assert request("/v1/demo/send", {"recipient": "other@example.com", "proof": ""}, {
                "X-Real-IP": "192.0.2.1", "X-Forwarded-For": "192.0.2.99",
                "Idempotency-Key": str(uuid.uuid4())})[0] == 429
        else:
            assert request("/v1/demo/send", {"name": "deny"})[0] == 404
            code, result = request("/emails", {
                "from": {"email": "sender@example.com"},
                "to": [{"email": "tester@example.com"}],
                "content": {"subject": "Smoke", "text": "Native test"}
            }, {"Authorization": "Bearer " + env["BOSHI_API_KEY"]})
            assert code == 202, (code, result)
        expected = 2 if module == "demo" else 1
        for _ in range(160):
            if len(messages) >= expected:
                break
            time.sleep(.25)
        assert all(b"DKIM-Signature:" in m for m in messages)
        assert len(messages) == expected and all(b"tester@example.com" in m for m in messages)
    # Restore the dump into a separate disposable DB, then start the exact same executable on it.
    docker("exec", db, "pg_dump", "-U", "postgres", "-Fc", "-f", "/tmp/backup", "postgres")
    docker("exec", db, "createdb", "-U", "postgres", "restored")
    docker("exec", db, "pg_restore", "-U", "postgres", "-d", "restored", "--exit-on-error", "/tmp/backup")
    for name in ("DB_URL", "DEMO_DB_URL"):
        env[name] = url.rsplit("/", 1)[0] + "/restored"
    with running():
        if module == "demo":
            assert send(42)[0] == 429
        else:
            assert request("/health")[0] == 200


jvm_preview = sys.argv[1:] == ["--jvm-preview"]
browser_test = sys.argv[1:] == ["--browser"]
interactive = browser_test or jvm_preview or sys.argv[1:] == ["--preview"]
recovery_test = sys.argv[1:] == ["--recovery"]
modules = ["demo"] if interactive or recovery_test else sys.argv[1:] or ["app", "demo"]
for module in modules:
    assert module in ("app", "demo")
    exe = Path(f"boshi-server/boshi-{module}/build/native/nativeCompile/boshi-{module}").resolve()
    if jvm_preview:
        exe = Path("boshi-server/boshi-demo/build/install/boshi-demo/bin/boshi-demo").resolve()
    if module == "demo":
        subprocess.run([sys.executable, "scripts/ci/check-mx.py", exe], check=True)
    messages.clear()
    port = free_port()
    password = secrets.token_hex(24)
    db = docker("run", "--rm", "-d", "-p", "127.0.0.1::5432",
                "-e", "POSTGRES_PASSWORD=" + password, "postgres:17-alpine")
    try:
        db_port = docker("port", db, "5432/tcp").split(":")[-1]
        url = f"jdbc:postgresql://127.0.0.1:{db_port}/postgres"
        env = dict(PATH=os.environ["PATH"], HOME=os.environ["HOME"],
                   BOSHI_SERVER_HOST="127.0.0.1", BOSHI_SERVER_PORT=str(port), BOSHI_DEMO_PORT=str(port),
                   KATALYST_PROFILE="test", BOSHI_MAIL_MODE="sink", SMTP_DIRECT_PORT=str(free_port()),
                   DB_USERNAME="postgres", DB_PASSWORD=password, DB_URL=url,
                   BOSHI_API_KEY=secrets.token_hex(20), BOSHI_ADMIN_API_KEY=secrets.token_hex(20),
                   DEMO_DB_USER="postgres", DEMO_DB_PASSWORD=password, DEMO_DB_URL=url,
                   DEMO_QUOTA_SECRET=secrets.token_hex(32))
        key = subprocess.check_output(["openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt",
                                       "rsa_keygen_bits:2048"], stderr=subprocess.DEVNULL)
        der = subprocess.check_output(["openssl", "pkcs8", "-topk8", "-nocrypt", "-outform", "DER"], input=key)
        env.update(BOSHI_DKIM_ENABLED="true", BOSHI_DKIM_SELECTOR="test", BOSHI_DKIM_DOMAIN="example.com",
                   BOSHI_DKIM_PRIVATE_KEY_BASE64=base64.b64encode(der).decode())
        blocked = subprocess.run([exe], env=env, timeout=12, capture_output=True)
        assert blocked.returncode != 0 and b"Outbound SMTP preflight failed" in blocked.stderr, blocked.stderr
        for _ in range(60):
            if "accepting connections" in docker("exec", db, "sh", "-c", "pg_isready -h 127.0.0.1 || true"):
                break
            time.sleep(.25)
        with socketserver.ThreadingTCPServer(("127.0.0.1", 0), Sink) as sink:
            env["SMTP_DIRECT_PORT"] = str(sink.server_address[1])
            threading.Thread(target=sink.serve_forever, daemon=True).start()
            if recovery_test:
                recovery()
            elif interactive:
                preview()
            else:
                exercise(module)
            sink.shutdown()
        if not interactive:
            print("NATIVE_SMOKE_OK", module)
    finally:
        docker("rm", "-f", db)

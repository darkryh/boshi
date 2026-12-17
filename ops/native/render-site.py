"""Prepare public static files and an nginx site. Never copy the server environment."""
import argparse
import re
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("hostname")
parser.add_argument("public_site_key")
parser.add_argument("abuse_address")
parser.add_argument("output", type=Path)
args = parser.parse_args()
if not re.fullmatch(r"[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+", args.hostname):
    parser.error("expected DNS hostname")
if not re.fullmatch(r"[A-Za-z0-9_-]{8,128}", args.public_site_key):
    parser.error("expected the public Turnstile site key")
if not re.fullmatch(r"[A-Za-z0-9_.+-]+@[A-Za-z0-9.-]+\.[A-Za-z]+", args.abuse_address):
    parser.error("expected abuse contact mailbox")
root = Path(__file__).resolve().parents[2]
static = args.output / "site"
static.mkdir(parents=True, exist_ok=True)
for name in ("index.html", "privacy.html", "site.js", "site.css", "favicon.svg"):
    text = (root / "site" / name).read_text()
    text = text.replace('content="local"', f'content="{args.public_site_key}"')
    (static / name).write_text(text.replace("abuse@example.org", args.abuse_address))
nginx = (root / "ops/native/demo.conf").read_text()
(args.output / "demo.conf").write_text(nginx.replace("demo.example.org", args.hostname))

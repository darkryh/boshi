"""Run under the demo operator with the demo environment loaded. No recipient in argv."""
import getpass
import hmac
import os
import subprocess

recipient = getpass.getpass("Address to suppress: ").strip().lower()
if recipient.count("@") != 1 or not recipient.isascii():
    raise SystemExit("Expected one address")
target = hmac.digest(os.environ["DEMO_QUOTA_SECRET"].encode(), ("recipient:" + recipient).encode(), "sha256").hex()
subprocess.run(["psql", "-X", "-v", "ON_ERROR_STOP=1", "service=boshi-demo"], check=True,
               input=f"""BEGIN;
INSERT INTO demo_suppression VALUES ('{target}') ON CONFLICT DO NOTHING;
UPDATE demo_jobs SET recipient=NULL, state='suppressed'
WHERE target='{target}' AND state='queued';
COMMIT;
""", text=True)

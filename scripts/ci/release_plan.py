"""Classify trusted refs before granting a job release or deployment permissions."""
import json
import os
import re

NUMBER = r"(?:0|[1-9][0-9]*)"
VERSION = re.compile(rf"v{NUMBER}\.{NUMBER}\.{NUMBER}(?P<preview>-(?:alpha|beta|RC)[0-9]+)?")


def plan(event, ref, target="validate", release="", app=False, demo=False):
    result = dict(tag="", publish=False, preview=False, targets=[])
    if event == "push" and ref.startswith("refs/tags/"):
        tag = ref[len("refs/tags/"):]
        match = VERSION.fullmatch(tag)
        if not match:
            raise ValueError("Expected vX.Y.Z or vX.Y.Z-RC1, -alpha1, -beta1")
        result.update(tag=tag, publish=True, preview=bool(match["preview"]))
        if not result["preview"]:
            result["targets"] = [name for name, ready in (("demo", demo), ("app", app)) if ready]
    elif event == "workflow_dispatch" and target != "validate":
        if ref != "refs/heads/main" or target not in ("app", "demo"):
            raise ValueError("Manual deployment must run from main with a named target")
        if not VERSION.fullmatch(release):
            raise ValueError("Select a published version tag")
        if not (app if target == "app" else demo):
            raise ValueError("Target is disabled until native provisioning is complete")
        result.update(tag=release, targets=[target])
    return result


if __name__ == "__main__":
    env = os.environ
    result = plan(env["GITHUB_EVENT_NAME"], env["GITHUB_REF"], env.get("TARGET", ""),
                  env.get("RELEASE", ""), env.get("APP_READY") == "true", env.get("DEMO_READY") == "true")
    with open(env["GITHUB_OUTPUT"], "a") as output:
        for key, value in result.items():
            print(key, value if isinstance(value, str) else json.dumps(value), sep="=", file=output)

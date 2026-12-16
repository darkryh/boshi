"""Check the exported collection against Boshi's literal Ktor routes."""
import json
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
doc = json.loads((root / "docs/Boshi.postman_collection.json").read_text())
variables = {entry["key"]: entry["value"] for entry in doc["variable"]}
origins = {"baseUrl": "app", "demoUrl": "demo", "demoServiceUrl": "demo"}
for name in [*origins, "projectToken", "adminToken", "turnstileProof"]:
    assert variables[name] == "", f"Remove the exported value of {name}"

expected = set()
for source in (root / "boshi-server").glob("*/src/main/kotlin/**/*.kt"):
    code = source.read_text()
    if "katalystRouting" not in code:
        continue
    service = "demo" if "boshi-demo" in source.parts else "app"
    for method, path in re.findall(r'^\s*(get|post|delete|put|patch|head|options)\("(/[^"]*)"\)\s*\{', code, re.M):
        expected.add((service, method.upper(), path))

actual = set()
for folder in doc["item"]:
    for item in folder["item"]:
        request = item["request"]
        url = request["url"]
        origin = url["host"][0]
        assert origin in {"{{" + name + "}}" for name in origins}
        service = origins[origin[2:-2]]
        path = "/" + "/".join(url["path"])
        assert url["raw"].split("?")[0] == origin + path
        route = (service, request["method"], re.sub(r"\{\{(\w+)\}\}", r"{\1}", path))
        assert route not in actual, route
        actual.add(route)
        if "body" in request:
            json.loads(request["body"]["raw"])
        if request["auth"]["type"] == "bearer":
            assert service == "app"
            assert request["auth"]["bearer"][0]["value"] in ("{{projectToken}}", "{{adminToken}}")
        else:
            assert request["auth"]["type"] == "noauth"
assert actual == expected and expected, f"Missing {expected - actual}, extra {actual - expected}"
print(f"Postman covers all {len(actual)} Boshi routes")

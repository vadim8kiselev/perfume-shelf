"""Verify the running registry knows the catalog and Gateway routes via it."""
import json
import sys
import time
import urllib.error
import urllib.request

registry = sys.argv[1].rstrip("/") if len(sys.argv) > 1 else "http://127.0.0.1:8761"
gateway = sys.argv[2].rstrip("/") if len(sys.argv) > 2 else "http://127.0.0.1:8088"

def read(url):
    req = urllib.request.Request(url, headers={"Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=5) as r:
        return json.load(r)

deadline = time.monotonic() + 75
last_error = None
while time.monotonic() < deadline:
    try:
        instances = read(registry + "/eureka/apps/CATALOG-SERVICE")["application"]["instance"]
        if isinstance(instances, dict):
            instances = [instances]
        assert any(i["status"] == "UP" for i in instances)
        items = read(gateway + "/api/perfumes?note=bergamot&brand=example%20atelier")
        assert len(items) == 1 and items[0]["id"] == "citrus-switch"
        print("Eureka registered catalog; Gateway resolved it through discovery")
        break
    except (OSError, AssertionError, KeyError) as e:
        last_error = e
        time.sleep(1)
else:
    raise RuntimeError("Discovery did not converge") from last_error

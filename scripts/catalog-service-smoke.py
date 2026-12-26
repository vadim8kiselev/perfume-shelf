"""Check the separately packaged catalog API without touching personal data."""
import json
import sys
import urllib.error
import urllib.request
from urllib.parse import urlencode

base = sys.argv[1].rstrip("/") if len(sys.argv) > 1 else "http://localhost:8081"

def get(path):
    with urllib.request.urlopen(base + path, timeout=5) as response:
        return json.load(response)

assert get("/actuator/health/readiness") == {"status": "UP"}
all_items = get("/api/perfumes")
assert {row["id"] for row in all_items} == {"citrus-switch", "quiet-library", "rain-garden"}
items = get("/api/perfumes?" + urlencode({"note": " BERGAMOT ", "brand": "example atelier"}))
assert len(items) == 1 and items[0]["id"] == "citrus-switch"
assert items[0]["notes"] == ["bergamot", "cedar"]
assert get("/api/perfumes?note=unknown") == []
try:
    get("/api/collection")
    raise AssertionError("Catalog service exposes personal API")
except urllib.error.HTTPError as error:
    assert error.code == 404
print("Independent catalog API, readiness, and service boundary passed")

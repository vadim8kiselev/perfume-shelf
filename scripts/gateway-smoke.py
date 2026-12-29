"""Exercise the local gateway against separate catalog and shelf applications."""
import http.cookiejar
import json
import sys
import urllib.error
import urllib.request

base = sys.argv[1].rstrip("/") if len(sys.argv) > 1 else "http://localhost:8088"
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

def call(path, method="GET", payload=None, headers=None):
    data = None if payload is None else json.dumps(payload).encode()
    request_headers = dict(headers or {})
    if data is not None:
        request_headers["Content-Type"] = "application/json"
    with opener.open(urllib.request.Request(base + path, data, request_headers, method=method), timeout=5) as response:
        body = response.read()
        return response.status, json.loads(body) if body and "json" in response.headers.get("Content-Type", "") else body

assert call("/actuator/health/readiness")[1] == {"status": "UP"}
assert b"Perfume Shelf" in call("/")[1]
items = call("/api/perfumes?note=bergamot&brand=example%20atelier")[1]
assert len(items) == 1 and items[0]["id"] == "citrus-switch"
assert call("/api/perfumes/barcode?code=2000000000015")[1]["id"] == "citrus-switch"
facets = call("/api/perfumes/facets")[1]
assert facets["brands"] == [{"value":"Example Atelier","count":2},{"value":"Fictional Studio","count":1}]
assert facets["notes"][0]["count"] == 2 and len(facets["notes"]) == 4
filtered = call("/api/perfumes/facets?note=vanilla&brand=Fictional%20Studio")[1]
assert filtered["brands"] == [{"value":"Example Atelier","count":1}]
assert {row["value"] for row in filtered["notes"]} == {"bergamot", "green tea"}
assert call("/api/perfumes/facets?brand=nonexistent")[1]["notes"] == []
label = call("/api/perfumes/label", "POST", {"text": "EXAMPLE atelier\nCitrus-Switch 50ml"})[1]
assert [row["id"] for row in label] == ["citrus-switch"] and label[0]["brandMatched"]
assert call("/api/perfumes/label", "POST", {"text": "Citrus Switch"})[1][0]["brandMatched"] is False
assert call("/api/perfumes/label", "POST", {"text": "Example Atelier"})[1] == []
assert call("/api/perfumes/label", "POST", {"text": "Citrus Switcheroo"})[1] == []
assert call("/api/perfumes/label", "POST", {"text": "Citrus Switch Rain Garden Fictional Studio"})[1][0]["id"] == "rain-garden"
for invalid in ["", "x" * 513]:
    try:
        call("/api/perfumes/label", "POST", {"text": invalid})
        raise AssertionError("Invalid label accepted")
    except urllib.error.HTTPError as e:
        assert e.code == 400
assert call("/api/collection")[1] == []
assert call("/api/collection/citrus-switch", "PUT")[0] == 204
assert call("/api/collection")[1][0]["id"] == "citrus-switch"
assert call("/api/collection/profile")[1] == {
    "fragrances":1, "brands":[{"value":"Example Atelier","count":1}],
    "notes":[{"value":"bergamot","count":1},{"value":"cedar","count":1}],
    "families":[{"value":"citrus","count":1},{"value":"woody","count":1}]}
assert call("/api/preference-graph")[1]["nodes"][0]["id"] == "citrus-switch"
quote = call("/api/quotes", "POST", {"perfumeId": "citrus-switch"})[1]
headers = {"Idempotency-Key": "gateway-smoke"}
order1 = call("/api/demo-orders", "POST", {"quoteId": quote["id"]}, headers)
order2 = call("/api/demo-orders", "POST", {"quoteId": quote["id"]}, headers)
assert order1[0] == 201 and order2[0] == 200
assert order1[1] == order2[1]
assert call("/api/demo-orders")[1][0]["id"] == order1[1]["id"]
for path in ["/actuator/env", "/unknown-path"]:
    try:
        call(path)
        raise AssertionError("Unexpected route: " + path)
    except urllib.error.HTTPError as e:
        assert e.code == 404
print("Gateway routes, catalog search, session forwarding and idempotent order passed")

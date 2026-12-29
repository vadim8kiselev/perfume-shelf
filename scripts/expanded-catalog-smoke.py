"""Check expanded fixture consistency, lookup, prices and isolation through real HTTP."""
import http.cookiejar
import json
import sys
import urllib.request
import urllib.error

gateway, core = [v.rstrip("/") for v in sys.argv[1:3]]

def client(base):
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    def call(path, method="GET", payload=None):
        data = json.dumps(payload).encode() if payload is not None else None
        headers = {"Content-Type": "application/json"} if data is not None else {}
        with opener.open(urllib.request.Request(base + path, data, headers, method=method), timeout=5) as r:
            return json.loads(r.read()) if r.headers.get("Content-Type", "").startswith("application/json") else r.status
    return call

call, direct = client(gateway), client(core)
items = call("/api/perfumes")
assert len(items) == 15
assert sorted(items, key=lambda i: i["id"]) == sorted(direct("/api/perfumes"), key=lambda i: i["id"])
assert len(call("/api/perfumes/facets")["brands"]) == 4
assert {row["id"] for row in call("/api/perfumes?family=citrus")} == {
    "citrus-switch", "rain-garden", "salt-horizon", "tea-veranda", "mint-window"}
combined = call("/api/perfumes?family=woody&note=vanilla&brand=Example%20Atelier")
assert [r["id"] for r in combined] == ["quiet-library"] and "vanilla" in combined[0]["notes"]
facets = call("/api/perfumes/facets?family=woody&brand=Example%20Atelier")
assert {v["value"] for v in facets["notes"]} == {"bergamot", "cedar", "vanilla", "cardamom", "black pepper"}
assert call("/api/perfumes?family=woody") == direct("/api/perfumes?family=woody")
for path in ("/api/perfumes?family=unknown", "/api/perfumes/facets?family=unknown"):
    try:
        call(path)
        raise AssertionError("Unknown family accepted")
    except urllib.error.HTTPError as e:
        assert e.code == 400
assert {r["id"] for r in call("/api/perfumes?note=vetiver")} == {"cedar-trail", "smoke-and-resin"}
assert call("/api/perfumes/barcode?code=02000000000046")["id"] == "amber-dusk"
assert call("/api/perfumes/label", "POST", {"text": "Paper & Petal Rose Ink"})[0]["id"] == "rose-ink"
for item in items:
    assert call("/api/offers/" + item["id"])
    assert call("/api/offers/" + item["id"] + "/history")
assert call("/api/collection/amber-dusk", "PUT") == 204
assert call("/api/collection")[0]["id"] == "amber-dusk"
assert client(gateway)("/api/collection") == []
assert call("/api/collection/profile") == {
    "fragrances":1, "brands":[{"value":"Example Atelier","count":1}],
    "notes":[{"value":"amber","count":1},{"value":"tonka bean","count":1},{"value":"vanilla","count":1}],
    "families":[{"value":"amber","count":1}]}
assert client(gateway)("/api/collection/profile") == {
    "fragrances":0,"brands":[],"notes":[],"families":[]}
assert call("/api/collection/quiet-library", "PUT") == 204
profile = call("/api/collection/profile")
assert profile["fragrances"] == 2
assert profile["families"] == [{"value":"amber","count":2},{"value":"woody","count":1}]
assert profile["notes"][0] == {"value":"vanilla","count":2}
assert call("/api/collection/quiet-library", "DELETE") == 204
assert call("/api/collection/profile")["fragrances"] == 1
assert call("/api/recommendations?mode=different")
assert call("/api/preference-graph")["nodes"]
assert call("/api/quotes", "POST", {"perfumeId":"amber-dusk"})["id"]
print("Expanded catalog, shared fixture, offers, collection, recommendations and quote passed")

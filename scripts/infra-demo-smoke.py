"""Prove the optional infrastructure is used, not silently replaced by the DB fallback."""
import hashlib
import http.cookiejar
import json
import subprocess
import sys
import time
import urllib.parse
import urllib.request
import uuid

base = sys.argv[1].rstrip("/") if len(sys.argv) > 1 else "http://127.0.0.1:8088"
compose = ["docker", "compose", "-f", "compose.demo.yaml", "-f", "compose.demo-infra.yaml"]
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

def execute(service, *args):
    return subprocess.check_output(compose + ["exec", "-T", service, *args], text=True, timeout=15).strip()

def call(path, method="GET", body=None, headers=None):
    data = None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(base + path, data=data, method=method,
        headers={"Content-Type": "application/json", **(headers or {})})
    with opener.open(request, timeout=8) as response:
        return json.load(response)

def query_count():
    stats = json.loads(execute("elasticsearch", "curl", "-fsS",
        "http://localhost:9200/perfume-catalog-v1-*/_stats/search"))
    assert len(stats["indices"]) == 1, "Expected one immutable synthetic index"
    return stats["_all"]["total"]["search"]["query_total"]

def check_search():
    note, brand = "green tea", "fictional studio"
    path = "/api/perfumes?" + urllib.parse.urlencode({"note": note, "brand": brand})
    cache_key = "perfume:catalog:v1:" + hashlib.sha256(f"{len(note)}:{note}{brand}".encode()).hexdigest()
    assert execute("redis", "redis-cli", "EXISTS", cache_key) == "0"
    before = query_count()
    results = call(path)
    assert [row["id"] for row in results] == ["rain-garden"]
    assert query_count() > before, "Gateway search did not execute an Elasticsearch query"
    print("Elasticsearch indexed query: verified")

def cache_hits():
    stats = execute("redis", "redis-cli", "INFO", "stats")
    return int(next(line.split(":")[1] for line in stats.splitlines() if line.startswith("keyspace_hits:")))

def check_cache():
    note, brand = "vanilla", "example atelier"
    path = "/api/perfumes?" + urllib.parse.urlencode({"note": note, "brand": brand})
    cache_key = "perfume:catalog:v1:" + hashlib.sha256(f"{len(note)}:{note}{brand}".encode()).hexdigest()
    assert execute("redis", "redis-cli", "EXISTS", cache_key) == "0"
    results = call(path)
    assert [row["id"] for row in results] == ["quiet-library"]
    assert json.loads(execute("redis", "redis-cli", "GET", cache_key)) == results
    ttl = int(execute("redis", "redis-cli", "TTL", cache_key))
    assert 0 < ttl <= 60, "Redis cache missing or invalid TTL"
    before = cache_hits()
    assert call(path) == results and cache_hits() > before, "Repeated lookup did not use Redis"
    print("Redis value, TTL and repeated cache hit: verified")

def check_broker():
    quote = call("/api/quotes", "POST", {"perfumeId": "rain-garden"})
    order = call("/api/demo-orders", "POST", {"quoteId": quote["id"]}, {"Idempotency-Key": "infra-demo-smoke"})
    order_id = str(uuid.UUID(order["id"]))
    assert call("/api/demo-orders", "POST", {"quoteId": quote["id"]}, {"Idempotency-Key": "infra-demo-smoke"}) == order
    for attempt in range(45):
        record = execute("core-db", "psql", "-U", "perfume", "-d", "perfume", "-At", "-c",
            f"""select count(*)
            from order_outbox o join received_order_event e on e.event_id = o.id and e.order_id = o.order_id
            where o.order_id = '{order_id}' and o.published_at is not null
            and e.quote_id = '{str(uuid.UUID(quote["id"]))}' and e.amount_cents = {int(order["amountCents"])}""")
        if record == "1":
            print("Kafka broker relay and matching transactional consumer projection: verified")
            break
        time.sleep(2)
    else:
        raise AssertionError("Matching outbox and consumer projection not found")

checks = {"search": check_search, "cache": check_cache, "broker": check_broker}
if len(sys.argv) != 3 or sys.argv[2] not in checks:
    raise SystemExit("Usage: infra-demo-smoke.py GATEWAY_URL search|cache|broker")
checks[sys.argv[2]]()

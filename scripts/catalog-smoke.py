"""Exercise the packaged catalog twice against the same disposable database."""

from concurrent.futures import ThreadPoolExecutor
from http.cookiejar import CookieJar
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
from zipfile import ZipFile
from urllib.error import HTTPError
from urllib.request import HTTPCookieProcessor, Request, build_opener, urlopen


EXPECTED = {
    "citrus-switch": ["bergamot", "cedar"],
    "quiet-library": ["cedar", "vanilla"],
    "rain-garden": ["bergamot", "green tea"],
}


def fetch(port, query):
    with urlopen(f"http://127.0.0.1:{port}/api/perfumes{query}", timeout=5) as response:
        return [(row["id"], row["notes"]) for row in json.load(response)]


def check_collection(port):
    first = build_opener(HTTPCookieProcessor(CookieJar()))
    second = build_opener(HTTPCookieProcessor(CookieJar()))

    def call(browser, method="GET", perfume_id=""):
        path = "/api/collection" + ("/" + perfume_id if perfume_id else "")
        request = Request(f"http://127.0.0.1:{port}{path}", method=method)
        try:
            with browser.open(request, timeout=5) as response:
                if method == "GET":
                    if response.headers.get("Cache-Control") != "no-store":
                        raise AssertionError("Collection should not be cached")
                    return (response.status, [row["id"] for row in json.load(response)])
                return (response.status, None)
        except HTTPError as error:
            return (error.code, None)

    def expect(actual, expected):
        if actual != expected:
            raise AssertionError(f"Collection: expected {expected}, got {actual}")

    def recommend(browser, mode="similar"):
        with browser.open(f"http://127.0.0.1:{port}/api/recommendations?mode={mode}", timeout=5) as response:
            if response.headers.get("Cache-Control") != "no-store":
                raise AssertionError("Recommendations must not be cached")
            return json.load(response)

    def graph(browser):
        with browser.open(f"http://127.0.0.1:{port}/api/preference-graph", timeout=5) as response:
            expect(response.headers.get("Cache-Control"), "no-store")
            return json.load(response)

    expect(graph(first), {"nodes": [], "links": []})
    expect(recommend(first), [])
    expect(call(first), (200, []))
    expect(call(first, "PUT", "citrus-switch"), (204, None))
    expect(call(first, "PUT", "citrus-switch"), (204, None))
    expect(call(first, "PUT", "unknown"), (404, None))
    expect(call(second), (200, []))
    expect(call(second, "PUT", "quiet-library"), (204, None))
    expect(call(second, "DELETE", "citrus-switch"), (204, None))
    expect(call(second), (200, ["quiet-library"]))
    expect(call(first), (200, ["citrus-switch"]))
    first_graph = graph(first)
    second_graph = graph(second)
    expect([n["id"] for n in first_graph["nodes"] if n["owned"]], ["citrus-switch"])
    expect([n["id"] for n in second_graph["nodes"] if n["owned"]], ["quiet-library"])
    expect(len(first_graph["links"]), 3)
    link = next(l for l in first_graph["links"] if l["source"] == "citrus-switch" and l["target"] == "quiet-library")
    expect(link["sharedNotes"], ["cedar"])
    expect(link["sameBrand"], True)
    expect(link["similarity"], 1 / 3)
    dissimilar = next(l for l in first_graph["links"] if l["source"] == "quiet-library" and l["target"] == "rain-garden")
    expect(dissimilar["similarity"], 0.0)
    expect(dissimilar["sharedNotes"], [])
    matches = recommend(first)
    expect([row["id"] for row in matches], ["quiet-library", "rain-garden"])
    expect(matches[0]["sharedNotes"], ["cedar"])
    expect(matches[0]["newNotes"], ["vanilla"])
    expect(matches[1]["sharedNotes"], ["bergamot"])
    if abs(matches[0]["score"] - 1 / 3) > 1e-9:
        raise AssertionError("Incorrect Jaccard score")
    expect([row["id"] for row in recommend(second)], ["citrus-switch", "rain-garden"])
    expect([row["id"] for row in recommend(second, "different")], ["rain-garden", "citrus-switch"])
    expect(recommend(second, "different")[0]["newNotes"], ["bergamot", "green tea"])
    try:
        recommend(second, "unknown")
        raise AssertionError("Unexpected recommendation mode accepted")
    except HTTPError as error:
        expect(error.code, 400)
    expect(call(first, "DELETE", "citrus-switch"), (204, None))
    expect(call(first), (200, []))
    expect(recommend(first), [])
    expect(graph(first), {"nodes": [], "links": []})


def database_check(driver, *args):
    source = Path(__file__).with_name("DemoDatabaseCheck.java")
    subprocess.run(["java", "-cp", str(driver), str(source), *args], check=True, timeout=20)


def check_orders(port, driver):
    jar = CookieJar()
    browser = build_opener(HTTPCookieProcessor(jar))

    def call(opener, path, data=None, key=None, cookie=None):
        headers = {}
        if data is not None:
            headers["Content-Type"] = "application/json"
        if key:
            headers["Idempotency-Key"] = key
        if cookie:
            headers["Cookie"] = cookie
        request = Request(f"http://127.0.0.1:{port}{path}", headers=headers,
                          data=None if data is None else json.dumps(data).encode())
        try:
            with opener.open(request, timeout=8) as response:
                return response.status, json.load(response)
        except HTTPError as error:
            return error.code, None

    code, offer = call(browser, "/api/offers/citrus-switch")
    assert code == 200 and offer["costCents"] == 5000 and offer["marketCents"] == 7200
    assert offer["amountCents"] == 6000 and offer["currency"] == "USD"
    assert call(browser, "/api/offers/unknown")[0] == 404
    status, history = call(browser, "/api/offers/citrus-switch/history")
    assert status == 200 and len(history) == 3
    assert [(row["seller"], row["costCents"]) for row in history] == [
        ("Demo Sample Shop", 5000), ("Fictional Counter", 5300), ("Demo Sample Shop", 4800)]
    assert call(browser, "/api/offers/citrus-switch/history?limit=1")[1] == history[:1]
    assert call(browser, "/api/offers/unknown/history") == (200, [])
    assert call(browser, "/api/offers/citrus-switch/history?limit=0")[0] == 400
    code, quote = call(browser, "/api/quotes", {"perfumeId": "citrus-switch"})
    assert code == 201 and quote["amountCents"] == 6000 and quote["currency"] == "USD", (code, quote)
    request = {"quoteId": quote["id"]}
    cookie = "; ".join(f"{c.name}={c.value}" for c in jar)

    def submit():
        return call(build_opener(), "/api/demo-orders", request, "demo-retry", cookie)

    with ThreadPoolExecutor(max_workers=2) as pool:
        results = list(pool.map(lambda _: submit(), range(2)))
    assert sorted(code for code, _ in results) == [200, 201], results
    order = results[0][1]
    assert order == results[1][1] and order["amountCents"] == 6000, results
    database_check(driver, "order", quote["id"], order["id"], "6000")
    database_check(driver, "outbox", order["id"], quote["id"], "6000")
    try:
        database_check(driver, "price", "5100")
        assert call(browser, "/api/offers/citrus-switch")[1]["amountCents"] == 6120
        assert submit() == (200, order), "Replay repriced order"
        code, new_quote = call(browser, "/api/quotes", {"perfumeId": "citrus-switch"})
        assert code == 201 and new_quote["amountCents"] == 6120, (code, new_quote)
        assert call(browser, "/api/demo-orders", {"quoteId": new_quote["id"]}, "demo-retry")[0] == 409
        assert call(browser, "/api/demo-orders", request, "another-key")[0] == 409
    finally:
        database_check(driver, "price", "5000")
    assert call(browser, "/api/demo-orders/" + order["id"]) == (200, order)
    status, history = call(browser, "/api/demo-orders?limit=1")
    assert status == 200 and len(history) == 1 and history[0]["id"] == order["id"]
    assert history[0]["createdAt"] is not None
    assert call(browser, "/api/demo-orders?limit=0")[0] == 400
    assert call(browser, "/api/demo-orders?limit=101")[0] == 400
    assert call(build_opener(), "/api/demo-orders") == (200, [])
    assert call(build_opener(), "/api/demo-orders/" + order["id"])[0] == 404
    assert call(build_opener(), "/api/demo-orders", request, "demo-retry")[0] == 404
    second = build_opener(HTTPCookieProcessor(CookieJar()))
    code, their_quote = call(second, "/api/quotes", {"perfumeId": "quiet-library"})
    assert code == 201 and their_quote["amountCents"] == 7600
    assert call(second, "/api/demo-orders/" + order["id"])[0] == 404
    assert call(second, "/api/demo-orders", request, "demo-retry")[0] == 404
    code, their_order = call(second, "/api/demo-orders", {"quoteId": their_quote["id"]}, "demo-retry")
    assert code == 201 and their_order["id"] != order["id"]
    assert [entry["id"] for entry in call(second, "/api/demo-orders")[1]] == [their_order["id"]]
    assert [entry["id"] for entry in call(browser, "/api/demo-orders")[1]] == [order["id"]]
    return order


def check(jar, launch, driver):
    with tempfile.TemporaryDirectory() as directory:
        log = Path(directory) / "app.log"
        with log.open("wb") as output:
            app = subprocess.Popen(
                ["java", "-jar", jar, "--server.address=127.0.0.1", "--server.port=0"],
                stdout=output,
                stderr=subprocess.STDOUT,
            )
        try:
            deadline = time.monotonic() + 45
            while time.monotonic() < deadline:
                if app.poll() is not None:
                    raise RuntimeError(f"Application exited: {app.returncode}")
                match = re.search(r"Tomcat started on port (\d+)", log.read_text())
                if match:
                    port = int(match.group(1))
                    break
                time.sleep(0.2)
            else:
                raise TimeoutError("Application did not start within 45 seconds")

            cases = {
                "": list(EXPECTED.items()),
                "?note=bergamot": [(key, EXPECTED[key]) for key in ("citrus-switch", "rain-garden")],
                "?note=does-not-exist": [],
                "?brand=example%20atelier": [(key, EXPECTED[key]) for key in ("citrus-switch", "quiet-library")],
                "?note=bergamot&brand=Example%20Atelier": [("citrus-switch", EXPECTED["citrus-switch"])],
                "?note=vanilla&brand=Fictional%20Studio": [],
            }
            for query, expected in cases.items():
                actual = fetch(port, query)
                if actual != expected:
                    raise AssertionError(f"{query or 'unfiltered'}: expected {expected}, got {actual}")
            check_collection(port)
            order = check_orders(port, driver)
            print(f"{launch}: catalog, collection, recommendations, and concurrent order replay passed", flush=True)
            return order
        except Exception:
            print(log.read_text(), file=sys.stderr)
            raise
        finally:
            if app.poll() is None:
                app.terminate()
                try:
                    app.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    app.kill()
                    app.wait()


if __name__ == "__main__":
    if len(sys.argv) != 2 or not Path(sys.argv[1]).is_file() or not os.environ.get("DATABASE_URL"):
        sys.exit("Usage: DATABASE_URL=<local disposable PostgreSQL JDBC URL> python3 scripts/catalog-smoke.py <jar>")
    with tempfile.TemporaryDirectory() as directory, ZipFile(sys.argv[1]) as archive:
        name = next(n for n in archive.namelist() if n.startswith("BOOT-INF/lib/postgresql-") and n.endswith(".jar"))
        driver = Path(archive.extract(name, directory))
        first = check(sys.argv[1], "First start", driver)
        second = check(sys.argv[1], "Restart with the same database", driver)
        assert first["id"] != second["id"], "Distinct sessions should not share orders"
        for order in (first, second):
            database_check(driver, "order", order["quoteId"], order["id"], "6000")
            database_check(driver, "outbox", order["id"], order["quoteId"], "6000")
        print("Original orders survived restart at their accepted price", flush=True)

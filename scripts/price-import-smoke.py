"""Exercise the one-shot synthetic importer and the live demo API on disposable PostgreSQL."""
import concurrent.futures
import http.cookiejar
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import urllib.request

jar = str(Path(sys.argv[1]).resolve())
fixture = Path(__file__).resolve().parents[1] / "fixtures" / "price-observations.json"
assert os.environ.get("DATABASE_URL", "").startswith("jdbc:postgresql://127.0.0.1:"), "Use a disposable local database"
base = "http://127.0.0.1:18085"
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

def call(path, data=None, headers=None):
    request = urllib.request.Request(base + path,
        data=None if data is None else json.dumps(data).encode(),
        headers={"Content-Type": "application/json", **(headers or {})})
    with opener.open(request, timeout=6) as response:
        return json.load(response)

def ingest(path, expected=None):
    result = subprocess.run(["java", "-jar", jar, "--spring.profiles.active=price-import",
        "--shelf.price-import.file=" + str(path)], stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, text=True, timeout=35)
    if expected is None:
        assert result.returncode != 0, "Invalid fixture was accepted"
    else:
        assert result.returncode == 0, result.stdout[-3000:]
        assert f"{expected} inserted" in result.stdout, result.stdout[-3000:]

def with_rows(path, rows):
    path.write_text(json.dumps({"version": 1, "source": "synthetic", "observations": rows}))
    return path

with tempfile.TemporaryDirectory() as temp:
    path = Path(temp)
    with (path / "web.log").open("w+") as log:
        server = subprocess.Popen(["java", "-jar", jar, "--server.port=18085"], stdout=log, stderr=log)
        try:
            for _ in range(60):
                try:
                    assert call("/actuator/health/readiness")["status"] == "UP"
                    break
                except OSError:
                    if server.poll() is not None:
                        log.seek(0)
                        raise AssertionError(log.read()[-3000:])
                    time.sleep(.5)
            else:
                raise AssertionError("Demo application did not start")
            offer_path = "/api/offers/citrus-switch"
            quote = call("/api/quotes", {"perfumeId": "citrus-switch"})
            assert quote["amountCents"] == 6000
            ingest(fixture, 2)
            ingest(fixture, 0)
            assert call(offer_path)["amountCents"] == 4680
            assert call(offer_path)["seller"] == "Fictional Counter"
            history = call(offer_path + "/history?limit=100")
            assert len(history) == 5, history
            order = call("/api/demo-orders", {"quoteId": quote["id"]}, {"Idempotency-Key": "import-smoke"})
            assert order["amountCents"] == 6000
            new_quote = call("/api/quotes", {"perfumeId": "citrus-switch"})
            assert new_quote["amountCents"] == 4680

            row = json.loads(fixture.read_text())["observations"][1]
            stale = {**row, "observedAt": "2026-12-20T12:00:00Z", "costCents": 1000, "marketCents": 2000}
            ingest(with_rows(path / "stale.json", [stale]), 1)
            assert call(offer_path)["amountCents"] == 4680
            # Equivalent timestamp with a different UTC offset is the same observation.
            ingest(with_rows(path / "offset.json", [{**row, "observedAt": "2026-12-21T07:00:00-05:00"}]), 0)
            history = call(offer_path + "/history?limit=100")
            valid = {**row, "observedAt": "2026-12-22T12:00:00Z", "costCents": 3000}
            conflict = {**row, "costCents": 3800}
            ingest(with_rows(path / "conflict.json", [valid, conflict]))
            assert call(offer_path + "/history?limit=100") == history
            assert call(offer_path)["amountCents"] == 4680
            ingest(with_rows(path / "currency.json", [{**valid, "currency": "EUR"}]))
            ingest(with_rows(path / "unknown.json", [{**valid, "perfumeId": "unknown"}]))
            assert call(offer_path + "/history?limit=100") == history

            # Two simultaneous runs of the exact same new batch must add one observation in total.
            batch = with_rows(path / "new.json", [valid])
            def run_import():
                result = subprocess.run(["java", "-jar", jar, "--spring.profiles.active=price-import",
                    "--shelf.price-import.file=" + str(batch)], stdout=subprocess.PIPE,
                    stderr=subprocess.STDOUT, text=True, timeout=35)
                assert result.returncode == 0, result.stdout[-3000:]
                return 1 if "1 inserted" in result.stdout else 0
            with concurrent.futures.ThreadPoolExecutor(2) as executor:
                assert sum(executor.map(lambda _: run_import(), range(2))) == 1
            assert call(offer_path)["amountCents"] == 3600
            assert len(call(offer_path + "/history?limit=100")) == len(history) + 1
            print("Synthetic price intake: replay, stale observations, conflicts, validation, concurrency and quote snapshots passed")
        finally:
            server.terminate()
            server.wait(timeout=15)

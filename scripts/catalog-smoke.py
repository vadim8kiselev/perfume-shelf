"""Exercise the packaged catalog twice against the same disposable database."""

from http.cookiejar import CookieJar
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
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

    def recommend(browser):
        with browser.open(f"http://127.0.0.1:{port}/api/recommendations", timeout=5) as response:
            if response.headers.get("Cache-Control") != "no-store":
                raise AssertionError("Recommendations must not be cached")
            return json.load(response)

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
    matches = recommend(first)
    expect([row["id"] for row in matches], ["quiet-library", "rain-garden"])
    expect(matches[0]["sharedNotes"], ["cedar"])
    expect(matches[0]["newNotes"], ["vanilla"])
    expect(matches[1]["sharedNotes"], ["bergamot"])
    if abs(matches[0]["score"] - 1 / 3) > 1e-9:
        raise AssertionError("Incorrect Jaccard score")
    expect([row["id"] for row in recommend(second)], ["citrus-switch", "rain-garden"])
    expect(call(first, "DELETE", "citrus-switch"), (204, None))
    expect(call(first), (200, []))
    expect(recommend(first), [])


def check(jar, launch):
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
            }
            for query, expected in cases.items():
                actual = fetch(port, query)
                if actual != expected:
                    raise AssertionError(f"{query or 'unfiltered'}: expected {expected}, got {actual}")
            check_collection(port)
            print(f"{launch}: catalog filters and collection isolation passed", flush=True)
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
    check(sys.argv[1], "First start")
    check(sys.argv[1], "Restart with the same database")

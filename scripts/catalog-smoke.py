"""Exercise the packaged catalog twice against the same disposable database."""

import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
from urllib.request import urlopen


EXPECTED = {
    "citrus-switch": ["bergamot", "cedar"],
    "quiet-library": ["cedar", "vanilla"],
    "rain-garden": ["bergamot", "green tea"],
}


def fetch(port, query):
    with urlopen(f"http://127.0.0.1:{port}/api/perfumes{query}", timeout=5) as response:
        return [(row["id"], row["notes"]) for row in json.load(response)]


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
            print(f"{launch}: catalog, bergamot, and unknown note passed", flush=True)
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

"""Exercise the actual gateway circuit breaker against a controllable local upstream."""
import http.server
import json
import socket
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.request

jar = sys.argv[1] if len(sys.argv) > 1 else "services/gateway/target/shelf-gateway-0.1.0-SNAPSHOT.jar"

class Handler(http.server.BaseHTTPRequestHandler):
    failed = True
    requests = 0

    def do_GET(self):
        type(self).requests += 1
        status = 503 if type(self).failed else 200
        body = b'{"upstream":"temporary failure"}' if status == 503 else b'[]'
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *_):
        pass

srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
threading.Thread(target=srv.serve_forever, daemon=True).start()
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    port = sock.getsockname()[1]

with tempfile.TemporaryFile() as log:
    command = ["java", "-jar", jar, f"--server.port={port}",
        f"--spring.cloud.discovery.client.simple.instances.catalog-service[0].uri=http://127.0.0.1:{srv.server_port}",
        "--resilience4j.circuitbreaker.instances.catalogCircuit.wait-duration-in-open-state=2s"]
    app = subprocess.Popen(command, stdout=log, stderr=subprocess.STDOUT)
    base = f"http://127.0.0.1:{port}"
    try:
        for _ in range(40):
            if app.poll() is not None:
                raise RuntimeError("Gateway exited")
            try:
                with urllib.request.urlopen(base + "/actuator/health/readiness", timeout=1):
                    break
            except OSError:
                time.sleep(0.5)
        else:
            raise RuntimeError("Gateway not ready")

        def unavailable():
            try:
                urllib.request.urlopen(base + "/api/perfumes", timeout=6)
                raise AssertionError("Expected explicit failure")
            except urllib.error.HTTPError as error:
                assert error.code == 503
                assert json.load(error) == {"error": "Catalog temporarily unavailable"}
                assert error.headers["Retry-After"] == "10"
                assert "no-store" in error.headers["Cache-Control"]

        for _ in range(4):
            unavailable()
        count = Handler.requests
        assert count == 4, count
        unavailable()
        assert Handler.requests == count, "Open circuit still forwarded a request"
        Handler.failed = False
        time.sleep(2.5)
        for _ in range(2):
            with urllib.request.urlopen(base + "/api/perfumes", timeout=6) as response:
                assert json.load(response) == []
        assert Handler.requests == count + 2
        print("Catalog circuit opened, rejected traffic, then recovered")
    except Exception:
        log.seek(0)
        print(log.read().decode(errors="replace")[-4000:])
        raise
    finally:
        app.terminate()
        app.wait(timeout=10)
        srv.shutdown()
        srv.server_close()

"""Run the packaged Gateway with two local HTTP stubs and check load balancing."""
import contextlib
import http.server
import json
import os
import socket
import subprocess
import sys
import tempfile
import threading
import time
import urllib.request

jar = sys.argv[1] if len(sys.argv) > 1 else "services/gateway/target/shelf-gateway-0.1.0-SNAPSHOT.jar"

def server(marker):
    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            assert self.path == "/api/perfumes?note=cedar"
            body = json.dumps({"instance": marker}).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *_):
            pass
    srv = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv

with contextlib.ExitStack() as stack:
    a, b = server("a"), server("b")
    for srv in (a, b):
        stack.callback(srv.server_close)
        stack.callback(srv.shutdown)
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    with tempfile.TemporaryFile() as log:
        command = ["java", "-jar", jar, f"--server.port={port}",
            f"--spring.cloud.discovery.client.simple.instances.catalog-service[0].uri=http://127.0.0.1:{a.server_port}",
            f"--spring.cloud.discovery.client.simple.instances.catalog-service[1].uri=http://127.0.0.1:{b.server_port}"]
        app = subprocess.Popen(command, stdout=log, stderr=subprocess.STDOUT, env=os.environ.copy())
        try:
            base = f"http://127.0.0.1:{port}"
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
            seen = set()
            for _ in range(8):
                with urllib.request.urlopen(base + "/api/perfumes?note=cedar", timeout=5) as response:
                    seen.add(json.load(response)["instance"])
            assert seen == {"a", "b"}, seen
            print("Gateway distributed requests across both catalog instances")
        except Exception:
            log.seek(0)
            print(log.read().decode(errors="replace")[-3000:])
            raise
        finally:
            app.terminate()
            app.wait(timeout=10)

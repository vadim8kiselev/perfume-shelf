"""Disposable loopback OIDC issuer and real HTTP login test; never a production identity provider."""
import base64
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.parse
import urllib.request

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import padding, rsa

assert os.environ.get("DATABASE_URL", "").startswith("jdbc:postgresql://127.0.0.1:"), "Use disposable PostgreSQL"
jar = str(Path(sys.argv[1]).resolve())
gateway_jar = str(Path(sys.argv[2]).resolve()) if len(sys.argv) == 3 else None
base = "http://127.0.0.1:18088" if gateway_jar else "http://127.0.0.1:18085"
issuer = "http://127.0.0.1:18086"
redirect = base + "/login/oauth2/code/shelf"
client_id = "shelf-synthetic-test"
client_secret = secrets.token_urlsafe(32)

def b64(raw):
    return base64.urlsafe_b64encode(raw).decode().rstrip("=")

def encode(data):
    return b64(json.dumps(data, separators=(",", ":")).encode())

class Issuer:
    def __init__(self):
        self.key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        self.other_key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        self.codes = {}
        self.actor = "alice"
        self.mode = "valid"
        self.last_callback = None
        self.lock = threading.Lock()

    def metadata(self):
        return {"issuer": issuer, "authorization_endpoint": issuer + "/authorize",
                "token_endpoint": issuer + "/token", "jwks_uri": issuer + "/jwks",
                "response_types_supported": ["code"], "subject_types_supported": ["public"],
                "id_token_signing_alg_values_supported": ["RS256"],
                "token_endpoint_auth_methods_supported": ["client_secret_basic"],
                "scopes_supported": ["openid", "profile"], "grant_types_supported": ["authorization_code"]}

    def jwks(self):
        numbers = self.key.public_key().public_numbers()
        def integer(value): return b64(value.to_bytes((value.bit_length() + 7) // 8, "big"))
        return {"keys": [{"kty": "RSA", "kid": "fixture-key", "use": "sig", "alg": "RS256",
                          "n": integer(numbers.n), "e": integer(numbers.e)}]}

    def authorize(self, params):
        if (params.get("client_id") != [client_id] or params.get("redirect_uri") != [redirect]
            or params.get("response_type") != ["code"] or not params.get("state") or not params.get("nonce")):
            raise ValueError("Invalid fixture authorization request")
        if "openid" not in params.get("scope", [""])[0].split():
            raise ValueError("OIDC scope required")
        code = secrets.token_urlsafe(32)
        with self.lock:
            self.codes[code] = (self.actor, self.mode, params["nonce"][0])
        state = params["state"][0] if self.mode != "bad-state" else secrets.token_urlsafe(32)
        self.last_callback = redirect + "?" + urllib.parse.urlencode({"code": code, "state": state})
        return self.last_callback

    def token(self, headers, params):
        expected = "Basic " + base64.b64encode((client_id + ":" + client_secret).encode()).decode()
        if (headers.get("Authorization") != expected or params.get("grant_type") != ["authorization_code"]
            or params.get("redirect_uri") != [redirect] or len(params.get("code", [])) != 1):
            raise ValueError("Invalid fixture token request")
        with self.lock:
            receipt = self.codes.pop(params["code"][0], None)
        if receipt is None:
            raise ValueError("Unknown or consumed authorization code")
        actor, mode, nonce = receipt
        now = int(time.time())
        claims = {"iss": issuer, "sub": "fixture-" + actor, "aud": client_id,
                  "iat": now, "exp": now + 180, "name": actor,
                  "nonce": nonce if mode != "bad-nonce" else "wrong-nonce"}
        token = encode({"alg": "RS256", "typ": "JWT", "kid": "fixture-key"}) + "." + encode(claims)
        key = self.other_key if mode == "bad-signature" else self.key
        signature = key.sign(token.encode(), padding.PKCS1v15(), hashes.SHA256())
        return {"access_token": secrets.token_urlsafe(32), "token_type": "Bearer",
                "expires_in": 180, "scope": "openid profile", "id_token": token + "." + b64(signature)}

provider = Issuer()

class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass  # No state, code, token or credential logs.

    def body(self, status, payload):
        raw = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self):
        path = urllib.parse.urlsplit(self.path)
        try:
            if path.path == "/.well-known/openid-configuration":
                self.body(200, provider.metadata())
            elif path.path == "/jwks":
                self.body(200, provider.jwks())
            elif path.path == "/authorize":
                location = provider.authorize(urllib.parse.parse_qs(path.query))
                self.send_response(302)
                self.send_header("Location", location)
                self.send_header("Content-Length", "0")
                self.end_headers()
            else:
                self.body(404, {"error": "not_found"})
        except ValueError:
            self.body(400, {"error": "invalid_request"})

    def do_POST(self):
        if self.path != "/token":
            return self.body(404, {"error": "not_found"})
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if not 0 < size <= 4096:
                raise ValueError("Invalid form size")
            params = urllib.parse.parse_qs(self.rfile.read(size).decode())
            self.body(200, provider.token(self.headers, params))
        except ValueError:
            self.body(400, {"error": "invalid_grant"})

server = ThreadingHTTPServer(("127.0.0.1", 18086), Handler)
thread = threading.Thread(target=server.serve_forever, daemon=True)
thread.start()

class LocalRedirects(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        target = urllib.parse.urlsplit(newurl)
        origin = target.scheme + "://" + target.netloc
        assert origin in (base, issuer), "Unexpected redirect origin: " + origin
        return super().redirect_request(req, fp, code, msg, headers, newurl)

def browser():
    return urllib.request.build_opener(LocalRedirects(), urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

def call(agent, path, method="GET", body=None, headers=None):
    request = urllib.request.Request(base + path, data=body, method=method, headers=headers or {})
    try:
        with agent.open(request, timeout=8) as response:
            data = response.read()
            return response.status, json.loads(data) if data and "json" in response.headers.get("Content-Type", "") else data
    except urllib.error.HTTPError as error:
        return error.code, None

def session(agent):
    return call(agent, "/api/session")[1]

def sign_in(actor, mode="valid"):
    provider.actor, provider.mode = actor, mode
    agent = browser()
    status, _ = call(agent, "/oauth2/authorization/shelf")
    assert status == 200
    assert session(agent)["signedIn"] == (mode == "valid"), mode
    return agent

def csrf(agent):
    current = session(agent)
    return {current["csrfHeader"]: current["csrfToken"]}

def json_post(agent, path, payload, extra=None):
    return call(agent, path, "POST", json.dumps(payload).encode(),
                {"Content-Type": "application/json", **csrf(agent), **(extra or {})})

def sign_out(agent):
    current = session(agent)
    assert call(agent, "/logout", "POST",
                urllib.parse.urlencode({current["csrfParameter"]: current["csrfToken"]}).encode(),
                {"Content-Type": "application/x-www-form-urlencoded"})[0] == 200
    assert not session(agent)["signedIn"]

with tempfile.TemporaryDirectory() as directory, (Path(directory) / "app.log").open("w+") as log:
    environment = {**os.environ, "SPRING_PROFILES_ACTIVE": "oidc", "OIDC_CLIENT_ID": client_id,
                   "OIDC_CLIENT_SECRET": client_secret, "OIDC_ISSUER": issuer}
    if gateway_jar:
        environment["OIDC_REDIRECT_URI"] = redirect
    else:
        environment.pop("OIDC_REDIRECT_URI", None)
    app = subprocess.Popen(["java", "-jar", jar, "--server.port=18085", "--server.address=127.0.0.1"],
        env=environment, stdout=log, stderr=log)
    gateway = None
    try:
        if gateway_jar:
            gateway = subprocess.Popen(["java", "-jar", gateway_jar, "--server.address=127.0.0.1"],
                env={**os.environ, "SPRING_PROFILES_ACTIVE": "static-discovery", "GATEWAY_PORT": "18088",
                     "SHELF_SERVICE_URL": "http://127.0.0.1:18085", "CATALOG_SERVICE_URL": "http://127.0.0.1:18085"},
                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        for _ in range(60):
            try:
                if call(browser(), "/actuator/health/readiness")[0] == 200 and call(browser(), "/api/session")[0] == 200:
                    break
            except OSError:
                pass
            if app.poll() is not None or (gateway and gateway.poll() is not None):
                raise AssertionError("Test application or gateway stopped during startup")
            time.sleep(.5)
        else:
            raise AssertionError("Test application did not start")
        anonymous = browser()
        assert session(anonymous)["loginRequired"] and not session(anonymous)["signedIn"]
        assert call(anonymous, "/api/collection")[0] == 401
        assert call(anonymous, "/api/collection/profile")[0] == 401
        for failure in ("bad-state", "bad-nonce", "bad-signature"):
            rejected = sign_in("alice", failure)
            assert call(rejected, "/api/collection")[0] == 401

        alice = sign_in("alice")
        callback = urllib.parse.urlsplit(provider.last_callback)
        code = urllib.parse.parse_qs(callback.query)["code"][0]
        assert code not in provider.codes, "Code must be consumed"
        assert call(alice, "/api/collection/citrus-switch", "PUT")[0] == 403
        assert call(alice, "/api/collection/citrus-switch", "PUT", headers=csrf(alice))[0] == 204
        assert call(alice, "/api/collection")[1][0]["id"] == "citrus-switch"
        assert call(alice, "/api/collection/profile")[1]["families"] == [
            {"value":"citrus","count":1},{"value":"woody","count":1}]
        quote = json_post(alice, "/api/quotes", {"perfumeId": "citrus-switch"})[1]
        bob = sign_in("bob")
        assert call(bob, "/api/collection")[1] == []
        assert call(bob, "/api/collection/profile")[1]["fragrances"] == 0
        assert json_post(bob, "/api/demo-orders", {"quoteId": quote["id"]}, {"Idempotency-Key": "not-bob"})[0] == 404

        first = json_post(alice, "/api/demo-orders", {"quoteId": quote["id"]}, {"Idempotency-Key": "oidc-smoke"})
        assert first[0] == 201
        assert json_post(alice, "/api/demo-orders", {"quoteId": quote["id"]}, {"Idempotency-Key": "oidc-smoke"}) == (200, first[1])
        assert not call(bob, "/api/demo-orders")[1]
        sign_out(alice)
        assert call(alice, "/api/collection")[0] == 401
        assert call(alice, "/api/collection/profile")[0] == 401
        # Replaying a consumed callback in a logged-out session must not restore identity.
        call(alice, callback.path + "?" + callback.query)
        assert not session(alice)["signedIn"]
        again = sign_in("alice")
        assert call(again, "/api/collection")[1][0]["id"] == "citrus-switch"
        assert call(again, "/api/collection/profile")[1]["fragrances"] == 1
        assert call(again, "/api/demo-orders")[1][0]["id"] == first[1]["id"]
        print("OIDC HTTP discovery, signed JWT, state/nonce/signature rejection, CSRF, isolation, order replay and re-login passed" + (" through Gateway" if gateway_jar else " directly"))
    finally:
        if gateway:
            gateway.terminate()
            gateway.wait(timeout=15)
        app.terminate()
        app.wait(timeout=15)
        server.shutdown()
        server.server_close()

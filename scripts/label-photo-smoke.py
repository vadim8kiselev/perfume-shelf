"""Generate artificial label photos and scan them via the local gateway."""
import json
import http.client
from urllib.parse import urlsplit
from pathlib import Path
import subprocess
import sys
import tempfile
import urllib.request
import urllib.error

base = sys.argv[1].rstrip("/")
root = Path(__file__).resolve().parents[1]

def scan(image, expected):
    boundary = "perfume-label-image-test"
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"image\"; filename=\"fixture.png\"\r\n"
            "Content-Type: application/octet-stream\r\n\r\n").encode() + image + f"\r\n--{boundary}--\r\n".encode()
    request = urllib.request.Request(base + "/api/perfumes/label/image", body,
        {"Content-Type": "multipart/form-data; boundary=" + boundary})
    try:
        with urllib.request.urlopen(request, timeout=8) as response:
            assert response.status == expected
            return json.load(response)
    except urllib.error.HTTPError as error:
        assert error.code == expected, (expected, error.code, error.read()[:300])

with tempfile.TemporaryDirectory() as temp:
    for name, text in [("known.png", "known"), ("known.jpg", "known"), ("unknown.png", "unknown"), ("blank.png", "blank")]:
        target = Path(temp) / name
        subprocess.run(["java", str(root / "scripts/LabelImageFixture.java"), text, str(target)], check=True,
                       timeout=15, stdout=subprocess.DEVNULL)
        candidates = scan(target.read_bytes(), 200)
        if text == "known":
            assert len(candidates) == 1 and candidates[0]["id"] == "citrus-switch" and candidates[0]["brandMatched"], candidates
        else:
            assert candidates == [], candidates
    scan(b"invalid image", 400)
    # The gateway rejects the declared length before reading a large body.
    # Send headers only so a fast rejection cannot race a full socket write.
    url = urlsplit(base)
    conn = http.client.HTTPConnection(url.hostname, url.port or 80, timeout=5)
    try:
        conn.putrequest("POST", "/api/perfumes/label/image")
        conn.putheader("Content-Type", "multipart/form-data; boundary=oversized")
        conn.putheader("Content-Length", str(2305 * 1024))
        conn.endheaders()
        rejected = conn.getresponse()
        assert rejected.status == 413, rejected.status
        rejected.read()
    finally:
        conn.close()
print("Real Tesseract label OCR: PNG/JPEG, unknown text, blank image and invalid upload passed")

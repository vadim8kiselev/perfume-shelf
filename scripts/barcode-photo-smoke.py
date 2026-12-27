"""Upload generated labels only; use a running test gateway and disposable fixture DB."""
import json
import http.client
from urllib.parse import urlsplit
from pathlib import Path
import subprocess
import sys
import tempfile
import urllib.request
import urllib.error
from zipfile import ZipFile

base = sys.argv[1].rstrip("/")
jar = Path(sys.argv[2])
root = Path(__file__).resolve().parents[1]

def scan(image, expected):
    boundary = "perfume-synthetic-image-fixture"
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"image\"; filename=\"fixture.png\"\r\n"
            "Content-Type: application/octet-stream\r\n\r\n").encode() + image + f"\r\n--{boundary}--\r\n".encode()
    request = urllib.request.Request(base + "/api/perfumes/barcode/image", body,
        {"Content-Type": "multipart/form-data; boundary=" + boundary})
    try:
        with urllib.request.urlopen(request, timeout=10) as response:
            assert response.status == expected
            return json.load(response)
    except urllib.error.HTTPError as error:
        assert error.code == expected, (expected, error.code, error.read()[:500])

with tempfile.TemporaryDirectory() as folder:
    folder = Path(folder)
    with ZipFile(jar) as archive:
        dependency = next(p for p in archive.namelist() if p.startswith("BOOT-INF/lib/core-3.5.3") and p.endswith(".jar"))
        decoder = folder / "zxing.jar"
        decoder.write_bytes(archive.read(dependency))
    for name, code, status in [("match.png", "2000000000015", 200), ("match.jpg", "2000000000022", 200),
                               ("unknown.png", "2000000000107", 404), ("blank.png", "blank", 422)]:
        target = folder / name
        subprocess.run(["java", "-cp", str(decoder), str(root / "scripts/BarcodeImageFixture.java"), code, str(target)],
                       timeout=15, check=True)
        result = scan(target.read_bytes(), status)
        if status == 200:
            assert result["id"] == ("citrus-switch" if name.endswith(".png") else "quiet-library")
    scan(b"Not an image", 400)
    # The gateway rejects the declared length before reading a large body.
    # Send headers only so a fast rejection cannot race a full socket write.
    url = urlsplit(base)
    conn = http.client.HTTPConnection(url.hostname, url.port or 80, timeout=5)
    try:
        conn.putrequest("POST", "/api/perfumes/barcode/image")
        conn.putheader("Content-Type", "multipart/form-data; boundary=oversized")
        conn.putheader("Content-Length", str(2305 * 1024))
        conn.endheaders()
        rejected = conn.getresponse()
        assert rejected.status == 413, rejected.status
        rejected.read()
    finally:
        conn.close()
    print("Synthetic PNG/JPEG labels, unknown barcode, unreadable and over-limit upload passed")

"""Exercise a disposable, initialized demo database pair with services stopped."""
import os
import re
import subprocess
import sys
from pathlib import Path

driver = sys.argv[1]
script = Path(__file__).with_name("SyncDemoCatalog.java")
command = ["java", "-cp", driver, str(script)]

def run(args, env=None):
    return subprocess.run(command + args, env=env, text=True, capture_output=True, check=False)

assert run([]).returncode != 0, "Missing explicit apply flag accepted"
same_url = dict(os.environ, CATALOG_DATABASE_URL=os.environ["DATABASE_URL"])
assert run(["--apply-demo"], same_url).returncode != 0, "Same source and target accepted"

first = run(["--apply-demo"])
second = run(["--apply-demo"])
pattern = r"catalog-v1 sha256=([0-9a-f]{64}) perfumes=15 notes=42 barcodes=15 changed=(true|false)"
one = re.fullmatch(pattern, first.stdout.strip())
two = re.fullmatch(pattern, second.stdout.strip())
assert first.returncode == 0 and one, first.stderr
assert second.returncode == 0 and two, second.stderr
assert one[1] == two[1], "Snapshot versions differ"
assert one[2] == "true" and two[2] == "false", "Expected first import then a no-op"
print(f"Expanded reference snapshot imported once: {one[1]}")

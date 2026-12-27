"""Validate the demo topology with the Compose CLI (no daemon required)."""
import json
import subprocess
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[1]
command = [sys.argv[1]] if len(sys.argv) > 1 else ["docker", "compose"]

def config(*files):
    args = command + [item for file in files for item in ("-f", file)]
    subprocess.run(args + ["config", "--quiet"], cwd=root, check=True)
    return json.loads(subprocess.check_output(args + ["config", "--format", "json"], cwd=root))

base = config("compose.demo.yaml")["services"]
full = config("compose.demo.yaml", "compose.demo-infra.yaml")["services"]
assert set(base) == {"core", "catalog", "gateway", "core-db", "catalog-db"}
assert set(full) == set(base) | {"redis", "elasticsearch", "kafka"}
for services in (base, full):
    assert {name for name, service in services.items() if service.get("ports")} == {"gateway"}
    assert services["gateway"]["ports"][0]["host_ip"] == "127.0.0.1"
    assert "core-db" in services["core"]["environment"]["DATABASE_URL"]
    assert "catalog-db" in services["catalog"]["environment"]["CATALOG_DATABASE_URL"]
    for source, target in (("core", "core-db"), ("catalog", "catalog-db"),
                           ("gateway", "core"), ("gateway", "catalog")):
        assert services[source]["depends_on"][target]["condition"] == "service_healthy"
for source, target in (("core", "kafka"), ("catalog", "redis"), ("catalog", "elasticsearch")):
    assert full[source]["depends_on"][target]["condition"] == "service_healthy"
assert full["core"]["environment"]["SPRING_PROFILES_ACTIVE"] == "kafka-outbox"
assert full["catalog"]["environment"]["SPRING_PROFILES_ACTIVE"] == "redis-catalog,elasticsearch-catalog"
kafka = full["kafka"]
assert kafka["environment"]["KAFKA_LOG_DIRS"] == "/var/lib/kafka/data"
assert any(volume["source"] == "kafka-store" and volume["target"] == "/var/lib/kafka/data"
           for volume in kafka["volumes"])
assert not kafka.get("privileged") and not kafka.get("user")
print("Compose topology and non-root Kafka data mount valid; only loopback gateway is published")

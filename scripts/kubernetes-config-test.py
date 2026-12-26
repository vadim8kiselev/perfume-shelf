"""Cross-check the demo manifests (requires PyYAML; no live cluster)."""
from pathlib import Path
import yaml

root = Path(__file__).resolve().parents[1] / "k8s"
docs = [doc for path in root.glob("*.yaml") for doc in yaml.safe_load_all(path.read_text())]
services = {doc["metadata"]["name"]: doc for doc in docs if doc["kind"] == "Service"}
workloads = {doc["metadata"]["name"]: doc for doc in docs if doc["kind"] in {"Deployment", "StatefulSet"}}
assert set(services) == set(workloads) == {"core", "catalog", "gateway", "core-db", "catalog-db"}
for name, service in services.items():
    spec = service["spec"]
    assert spec.get("type", "ClusterIP") == "ClusterIP" and "externalIPs" not in spec
    pod = workloads[name]["spec"]["template"]
    assert spec["selector"] == pod["metadata"]["labels"]
    container = pod["spec"]["containers"][0]
    assert spec["ports"][0]["targetPort"] == container["ports"][0]["containerPort"]
    assert pod["spec"]["automountServiceAccountToken"] is False
    if name in {"core", "catalog", "gateway"}:
        assert pod["spec"]["securityContext"]["runAsNonRoot"]
        assert container["securityContext"]["readOnlyRootFilesystem"]
        for probe in ("startupProbe", "readinessProbe", "livenessProbe"):
            assert container[probe]["httpGet"]["path"].startswith("/actuator/health/")
for name, secret in (("core", "core-db-credentials"), ("catalog", "catalog-db-credentials")):
    app_env = workloads[name]["spec"]["template"]["spec"]["containers"][0]["env"]
    db_env = workloads[name + "-db"]["spec"]["template"]["spec"]["containers"][0]["env"]
    assert {e["valueFrom"]["secretKeyRef"]["name"] for e in app_env if "valueFrom" in e} == {secret}
    assert {e["valueFrom"]["secretKeyRef"]["name"] for e in db_env if "valueFrom" in e} == {secret}
    assert workloads[name + "-db"]["spec"]["volumeClaimTemplates"][0]["spec"]["resources"]["requests"]["storage"] == "1Gi"
assert workloads["core"]["spec"]["replicas"] == 1
gateway_env = {e["name"]: e["value"] for e in workloads["gateway"]["spec"]["template"]["spec"]["containers"][0]["env"]}
assert gateway_env["CATALOG_SERVICE_URL"] == "http://catalog:8081"
assert gateway_env["SHELF_SERVICE_URL"] == "http://core:8080"
assert gateway_env["SPRING_PROFILES_ACTIVE"] == "static-discovery"
assert all(d["kind"] != "Secret" for d in docs)
print("Kubernetes topology, secret references, probes and service ports valid")

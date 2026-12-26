# Kubernetes demo

These manifests deploy the anonymous synthetic demo. They use native Service
DNS, not a Eureka registry. The gateway is a ClusterIP; nothing is exposed
publicly. The application images run as non-root with read-only root
filesystems, bounded resources, startup/readiness/liveness checks and no
service account token.

## Local cluster

Use an existing local cluster with a default StorageClass. Build images
using the Compose file from the repo root and make them available to the
cluster (for kind, for example):

    docker compose -f compose.demo.yaml build
    kind load docker-image perfume-shelf:demo perfume-catalog:demo perfume-gateway:demo

Create the namespace and two database Secrets. The values below are examples
for a disposable local database; do not use them for real deployments.
Replace them with local passwords of your choice.

    kubectl apply -f k8s/namespace.yaml
    kubectl -n perfume-demo create secret generic core-db-credentials \
      --from-literal=username=perfume \
      --from-literal=password=local-core-demo \
      --from-literal=url=jdbc:postgresql://core-db:5432/perfume
    kubectl -n perfume-demo create secret generic catalog-db-credentials \
      --from-literal=username=perfume \
      --from-literal=password=local-catalog-demo \
      --from-literal=url=jdbc:postgresql://catalog-db:5432/perfume_catalog

Bring up the two isolated local PostgreSQL instances first, then the apps:

    kubectl apply -f k8s/local-postgres.yaml
    kubectl -n perfume-demo rollout status statefulset/core-db --timeout=180s
    kubectl -n perfume-demo rollout status statefulset/catalog-db --timeout=180s
    kubectl apply -f k8s/apps.yaml
    kubectl -n perfume-demo rollout status deployment/core --timeout=180s
    kubectl -n perfume-demo rollout status deployment/catalog --timeout=180s
    kubectl -n perfume-demo rollout status deployment/gateway --timeout=180s
    kubectl -n perfume-demo port-forward svc/gateway 8088:8088

In a second terminal, run `python3 scripts/gateway-smoke.py`. The catalog can
be scaled after its schema has initialized; keep the core at one replica
until the application uses shared session storage. Schema initialization is
for the synthetic demo, not concurrent production migrations.

    kubectl -n perfume-demo scale deployment/catalog --replicas=2

The database volumes persist across pod restarts. For a disposable cluster,
cleanup is explicit: remove the namespace only when its demo data is no
longer needed.

## AWS deployment mapping

For a future EKS deployment, use ECR images instead of local tags and managed
PostgreSQL (RDS) instead of local StatefulSets. Supply the same database
credentials and URLs through an approved secret management integration; do
not put real credentials in YAML or images. Use an authorized ALB/Ingress
with TLS in front of the gateway, private networking, restricted security
groups, and an OIDC provider configured for the actual HTTPS callback host.
Redis caching can use ElastiCache; Kafka can use MSK with appropriate
authentication/TLS, and Elasticsearch requires a compatible approved
deployment. Those integrations are not provisioned or validated here.
Do not expose the local PostgreSQL, Redis, Kafka or Elasticsearch settings
as production configuration. Cost review and explicit deployment approval
are required before creating AWS resources.

## Validation

    kubeconform -strict -summary -kubernetes-version 1.31.0 k8s/*.yaml
    python3 scripts/kubernetes-config-test.py  # requires PyYAML

The manifests were schema-validated; a Kubernetes cluster was not available
for a live rollout in the development environment. The corresponding JVM
services and health/gateway contracts have separate local smoke tests.

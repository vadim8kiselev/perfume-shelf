# Perfume Shelf Architecture

Perfume Shelf helps people choose their next fragrance sample and, eventually, place an order. The public demo uses only fictional fragrances, sellers, and orders. Production data and live purchases are separate release gates.

## Start with one application

Use Java 21, Spring Boot, Maven, PostgreSQL, and REST. Organize code under dev.perfumeshelf by feature: catalog, collection, discovery, offers, orders, identity, and integrations. Within a feature, separate HTTP or Telegram adapters, application use cases, domain logic, and persistence. Do not add infrastructure dependencies until a milestone actually uses them.

Start with a single Maven module. Extract catalog-service, orders-service, and ingestion-worker into independently deployable Spring Boot modules only when contracts and tests are stable. A lightweight module may hold event and API schemas but must not share domain entities or repositories. Give each service ownership of its data; avoid cross-service joins and synchronous fan-out for search.

## Workflows and storage

- **Catalog and collection:** PostgreSQL stores canonical fragrances, variants, normalized notes, barcodes, provenance and owner-scoped collections. Search and recommendation results explain their note or brand matches. Derive a preference graph from confirmed collection items; never infer an ownership record from a photo.
- **Offers and pricing:** Start with synthetic feeds. Ingest approved sources through independent adapters; retain seller, variant, currency, observed time, and availability. Compare the same volume and concentration. Price from acquisition cost, configurable margin, and a comparable market reference. Surface missing or stale offers explicitly; freeze the accepted price and rule version when ordering.
- **Search:** Use Elasticsearch for note and brand filters, text search and ranked results. Build the index asynchronously from durable events and support a replay by canonical ID. Redis caches repeated queries with bounded TTL and versioned keys; PostgreSQL remains authoritative. Scope personal recommendation keys by owner and collection revision.
- **Orders:** Website REST and Telegram enter the same order service. Store an order, actor-bound idempotency key and outbox event atomically in PostgreSQL. Kafka publishes events from the outbox; consumers tolerate redelivery and key by order ID. A reused key with different input is an explicit conflict. Test price changes and duplicate delivery with fictional orders before considering payments.
- **Photos and barcodes:** Map known barcodes to variants. Photos offer candidates for user confirmation. Limit uploads, strip unnecessary metadata, and never include private data or unlicensed catalog images in public fixtures.

## Authentication and external access

Use OAuth 2.0 / OpenID Connect for web authentication. Validate issuer and audience; use the provider subject to identify the local account and authorize each private collection and order request. Bind Telegram users to accounts with short-lived single-use codes and verify webhook authentication. Do not trust usernames or client-supplied account IDs. Keep credentials and tokens outside Git, and do not record them in logs.

## Deployment and operations

1. **Local:** Compose for PostgreSQL first. Add Kafka, Elasticsearch and Redis as features use them. An optional Spring Cloud Netflix Eureka profile can demonstrate service discovery and Spring Cloud LoadBalancer in the non-Kubernetes environment.
2. **Kubernetes:** use native Services and DNS for discovery rather than running a redundant Eureka registry. An ingress or gateway fronts a load balancer. Configure health and readiness probes, resource requests and controlled migrations.
3. **AWS:** consider EKS, Application Load Balancer, RDS PostgreSQL, ElastiCache, MSK, and S3 for authorized media after local acceptance. Amazon OpenSearch is a separate compatibility choice, not a claim that it is Elasticsearch. No paid deployment without a budget and approval.

Measure request latency, ingestion lag, index freshness, stale offers and order retries. Correlate events across REST and Kafka without exposing personal data. The first cross-service acceptance case: ingest a new price, find the offer in search, submit the same order twice, and verify that one order persists at the original accepted price.

# Perfume Shelf

Browse a fictional fragrance catalog and filter by exact note. Matches retain
all of their notes, not just the note used to find them. Combine an exact
note and a case-insensitive brand filter on the catalog page.

## Run locally

Requirements: Java 21, Maven, and Docker Compose.

    docker compose up -d --wait db
    mvn spring-boot:run

Open http://localhost:8080 and search for **bergamot**. You should see Citrus
Switch and Rain Garden; clear the filter to see all three fragrances.

    curl 'http://localhost:8080/api/perfumes?note=bergamot'
    mvn test

## Expanded demo catalog

For a richer fictional dataset, start both the shelf app and the standalone
catalog service (if used) with the Spring profile `expanded-catalog`.
The profile adds twelve fragrances, notes, fictional GTINs, offers and price
history to the three default fixtures. Use a fresh disposable database for
each service. Seed inserts are idempotent; disabling the profile does not
delete existing rows or their saved collections.

    SPRING_PROFILES_ACTIVE=expanded-catalog mvn spring-boot:run

The standalone catalog service uses the same profile and shared catalog
fixture. All names, sellers, prices and codes are demonstrative, not a real
product catalog. To test both databases through the running demo gateway,
run `python3 scripts/expanded-catalog-smoke.py http://localhost:8088 http://localhost:8080`.

## Browse note families

Choose a note family to explore fragrances that have at least one note in
that family, together with optional exact note and brand filters. The eight
families are an explicit fictional-demo taxonomy, not authoritative industry
classifications. Each matching fragrance retains all of its notes. Family
filtering is applied to the results of the existing search, including the
optional cache and index; the note and brand suggestions reflect the family.
For example: `/api/perfumes?family=woody&note=vanilla`.

## Demo collection

Click **Save** on a catalog item and **Remove** in **My collection**.
Search your saved fragrances by name or brand and sort them by name or brand;
these controls filter the already-loaded private collection without new requests.
The same actions are available over the API:

    curl -c shelf.cookies -b shelf.cookies -X PUT http://localhost:8080/api/collection/citrus-switch
    curl -b shelf.cookies http://localhost:8080/api/collection
    curl -b shelf.cookies -X DELETE http://localhost:8080/api/collection/citrus-switch

Collection entries are isolated per anonymous session. This is a local demo,
not an account: a new session starts empty, including after an app restart.
Do not use the demo with real customer data. Default mode uses anonymous
sessions; optional OIDC was tested against a local issuer, not an external
provider. Cleanup of abandoned demo rows is not implemented.

The private `GET /api/collection/profile` endpoint reports counts of distinct
saved fragrances by brand, note and note family. A fragrance with several
notes in one family contributes only once to that family. The collection
page shows the full family breakdown and the five most frequent notes and
brands; an empty collection returns empty lists. Counts describe the saved
collection, not a prediction about personality or future purchases.

## Recommendations

After saving a fragrance, fetch `/api/recommendations` with the same cookie.
The score is the Jaccard similarity between the candidate's notes and all
distinct notes in your collection (shared notes divided by their union).
Matching and unfamiliar notes explain the score; already-owned items are
excluded. An empty collection returns no recommendations.

`GET /api/preference-graph` returns up to 12 saved fragrances and 12 candidates
ranked by shared notes. Each pair includes note-set Jaccard similarity, the
shared notes and a same-brand indicator. Zero-overlap pairs remain visible;
an empty collection returns no graph. This endpoint is private to the current
session or signed-in account. The browser map lets you choose any displayed
saved fragrance as the reference and shows closer notes nearer to the center.

## Import synthetic seller prices

Import a local version-1 USD fixture into the shelf database without starting
an HTTP server or contacting sellers:

    mvn package
    java -jar target/perfume-shelf-0.1.0-SNAPSHOT.jar --spring.profiles.active=price-import --shelf.price-import.file=fixtures/price-observations.json

The importer accepts at most 1,000 observations (1 MiB). An identical
fragrance/seller/timestamp observation is a no-op; conflicting values or an
unknown fragrance reject the whole batch. Each seller's newest observation
competes for the lowest demo selling price; stale data does not replace newer
prices. Existing quotes and orders keep their accepted price. Data remains
fictional; no real sellers are contacted.

With a fresh disposable local PostgreSQL database running, set `DATABASE_URL`
and run `python3 scripts/price-import-smoke.py target/perfume-shelf-0.1.0-SNAPSHOT.jar`
to verify the CLI and its effect on the HTTP API.

## Explore familiar or different fragrances

Recommendations use Jaccard note overlap with your saved collection.
Choose similar (higher overlap first) or different (lowest overlap first,
then more new notes). Both rank only fragrances you have not saved and
explain shared/new notes. The API accepts
`GET /api/recommendations?mode=different` or the default `similar`.

## Catalog discovery

The search form suggests available note and brand values with counts. A
facet counts fragrances matching the opposite filter, leaving alternative
values visible instead of hiding them. `GET /api/perfumes/facets?note=...&brand=...`
uses PostgreSQL and caps each list at 100 entries. If suggestions fail,
ordinary typed search still works.

## Add by barcode

Try the fictional internal barcode `2000000000015` in the collection form.
The catalog validates the check digit, normalizes GTIN-8/12/13/14 to 14 digits
and displays a matching fictional fragrance. The candidate is not saved until
you explicitly choose **Save to collection**. The API
`GET /api/perfumes/barcode?code=2000000000015` also works through the gateway.
No real barcode registry or real product mapping is included.

The photo form accepts PNG/JPEG images of a barcode (up to 2 MiB and
8 million pixels), decodes locally with ZXing and presents the same candidate.
It does not recognize the visual design of a bottle or contact an external
image service. Images are not retained; use the synthetic label generator
in `scripts/BarcodeImageFixture.java` for testing.
Run `python3 scripts/barcode-photo-smoke.py http://localhost:8088 target/perfume-shelf-0.1.0-SNAPSHOT.jar`
with the local test stack running and Java 21 available.

## Add by label text

When no barcode is available, enter the text visible on the fictional
fragrance label. The candidate lookup matches complete name phrases and
ranks confirmed brand matches first. Brand-only text or a partial name does
not create a candidate. The user must explicitly save a suggested fragrance.
Use `POST /api/perfumes/label` with JSON `{"text":"Example Atelier Citrus Switch"}`
through the local gateway.

The label photo form reads English text using local Tesseract OCR, then
uses the same candidate lookup. Images are validated, downscaled and passed
through an in-memory pipe; no image files or external vision API are used.
OCR has a bounded time and concurrency limit; a failed recognition falls
back to entering the label text manually. It recognizes printed text, not
the appearance of an unlabelled bottle. Bare-JVM setup requires Tesseract
with English language data installed; Docker images for the catalog and
core include it. Run `python3 scripts/label-photo-smoke.py http://localhost:8088`
against the demo stack with a local JDK 21. All test images are generated.

## Local Telegram checkout fixture

This demo accepts a small subset of Telegram-shaped updates from a local
file, not a live bot. It verifies the numeric sender, private chat and
configured synthetic bot ID. Quote and explicit confirmation use the same
quote/order/outbox service as the website, but Telegram fixture accounts
are separate from browser and OIDC accounts.

    java -jar target/perfume-shelf-0.1.0-SNAPSHOT.jar --spring.profiles.active=telegram-fixture --shelf.telegram.bot-id=9000000001 --shelf.telegram.fixture=fixtures/telegram/quote.json

The result line contains a quote and `confirmationData`. Use a new
`update_id` and a `callback_query` whose `from.id` and private
`message.chat.id` are the sender's numeric ID, whose `message.from.id`
is the configured bot (with `is_bot: true`), and whose `data` is the
returned confirmation string. Re-run with this local JSON file. An exact
update replay returns the stored receipt; a conflicting update is rejected.
A second confirmation of the same quote cannot create another order.
No credentials, public webhook, network calls or actual purchases.
Real Telegram transport still needs trusted update delivery; numeric IDs
in an arbitrary HTTP request are not proof of identity.

With a fresh disposable local PostgreSQL database:
`python3 scripts/telegram-fixture-smoke.py target/perfume-shelf-0.1.0-SNAPSHOT.jar`.

## Synthetic quotes and orders

Inspect the current fictional cost, market price and proposed selling price at
`GET /api/offers/{perfumeId}`. The price can change before creating a quote.
`GET /api/offers/{perfumeId}/history?limit=20` returns up to 100 fictional
seller observations, newest first. These dated samples are synthetic fixtures
for comparing prices; real seller ingestion is not implemented. Choose **Compare prices**
on a catalog card to view the current fixture price and its historical observations.

Use **Get demo quote** on a fragrance, then **Place demo order** to confirm.
A quote snapshots the fictional offer: acquisition cost plus 20%, capped at
the fictional market price. Amounts are in integer USD cents. Submit a quote
with the same session cookie and an idempotency key to create a simulated order.

    curl -c shelf.cookies -b shelf.cookies -H 'Content-Type: application/json' -d '{"perfumeId":"citrus-switch"}' http://localhost:8080/api/quotes

Use the returned quote ID as `quoteId`:

    curl -b shelf.cookies -H 'Content-Type: application/json' -H 'Idempotency-Key: sample-1' -d '{"quoteId":"REPLACE_WITH_QUOTE_ID"}' http://localhost:8080/api/demo-orders

Repeating the same request returns the original order and price. Reusing the
key for another quote, or consuming the same quote with another key, returns
409. Orders are durable in PostgreSQL, but the anonymous session is not
durable across app restarts. No payments or real purchases are made.

`GET /api/demo-orders?limit=20` lists up to 100 of the current session's
demo orders, newest first, with creation timestamps when known. The catalog
page refreshes My demo orders after checkout and on request.

## Order events

Each newly accepted demo order and its `OrderPlaced` event are committed
in the same PostgreSQL transaction. Replays do not enqueue another event.
The outbox stores the accepted amount, currency and IDs, not session data.
The outbox dispatcher claims one pending record using a PostgreSQL row lock
with SKIP LOCKED, waits for acknowledgement from its publisher, then marks the
record published. A failed attempt rolls back; a crash after acknowledgement
can redeliver the same event ID (at-least-once, not exactly-once).
Events remain pending by default. With a local Kafka broker and an existing
`perfume.orders.v1` topic, enable the optional publisher:

    SPRING_PROFILES_ACTIVE=kafka-outbox KAFKA_BOOTSTRAP_SERVERS=127.0.0.1:9092 mvn spring-boot:run

Events contain a versioned JSON envelope, stable event ID, and accepted order
payload, keyed by order ID. Acknowledgements are required before the database
row is marked published. Consumers must deduplicate by event ID; producer
idempotence alone does not prevent duplicates across a crash. The scheduler
drains at most 20 records per pass and waits before retrying a failed send.
The consumer commits offsets only after its PostgreSQL projection succeeds.
Repeated event IDs with identical payloads are harmless; a conflicting event ID
or invalid event is rejected and retried without advancing the offset. An
operator must resolve a poison record rather than silently omit it.

For the complete producer → embedded Kafka broker → consumer integration test,
use a fresh disposable PostgreSQL database:

    OUTBOX_TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/perfume_test mvn -Dtest=KafkaOrderFlowIntegrationTest test

The test checks real broker delivery and duplicate redelivery, including the
projection's rejection of conflicting payloads.

To run the dispatcher integration test, point it at a **fresh disposable**
PostgreSQL database with no pending events:

    OUTBOX_TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/perfume_test mvn -Dtest=OrderOutboxIntegrationTest test

The test checks failure/retry and competing dispatchers against real PostgreSQL.

## PostgreSQL smoke test

With the local Compose database running, use Java 21, Maven, and Python 3:

    mvn -B verify
    DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/perfume python3 scripts/catalog-smoke.py target/perfume-shelf-0.1.0-SNAPSHOT.jar

Point this only at the disposable demo database. The script starts the packaged
app twice against that database. It checks the three fixture rows, bergamot
matches with their full notes, and an empty result for an unknown note. It also
checks duplicate saves, removals, recommendations, session isolation, concurrent
order replay, price changes, key conflicts and database durability.

For the optional client-logic test with Node.js (mock DOM, not a browser):

    node scripts/catalog-ui-test.cjs

The database and its example password are for local use only. No external
catalog, customer data, real prices, account authentication, or live orders are included.

See [Architecture](docs/ARCHITECTURE.md) for the planned services and deployment.

## Catalog cache

The optional Redis cache stores only public catalog search responses, including
empty responses. It normalizes note and brand filters, uses versioned keys,
and expires entries after 60 seconds. PostgreSQL remains authoritative;
unavailable Redis or malformed cached JSON falls back to a database query.
No collections, sessions, or orders are cached.

    docker compose --profile redis up -d db redis
    SPRING_PROFILES_ACTIVE=redis-catalog mvn spring-boot:run

Run the integration test with a disposable local database and Redis instance:

    OUTBOX_TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/perfume_test CATALOG_TEST_REDIS_PORT=6379 mvn -Dtest=CatalogCacheIntegrationTest test

The test checks a real cache hit after the backing row changes, normalized
filters, cache misses, expiry configuration, and malformed-cache recovery.

## Elasticsearch catalog search

The optional search profile builds a versioned immutable index from the
fictional PostgreSQL catalog at startup and serves note/brand filters through
Elasticsearch. It replays identical snapshots using stable document IDs,
retains all notes, and uses sorted search-after pagination. Runtime search
failures fall back to PostgreSQL. PostgreSQL is still the source of truth.
A new catalog snapshot is built on restart; live change ingestion and old
snapshot retention management are future work.

    docker compose --profile search up -d db elasticsearch
    SPRING_PROFILES_ACTIVE=elasticsearch-catalog mvn spring-boot:run

This is an isolated local demo, not a production Elasticsearch deployment.
To test against a disposable Elasticsearch instance and PostgreSQL database:

    OUTBOX_TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/perfume_test CATALOG_TEST_ELASTIC_PORT=9200 mvn -Dtest=ElasticsearchCatalogIntegrationTest test

The HTTP contract test uses a local stub to exercise index replay, pagination
and unavailable-index handling. Live-server acceptance remains pending: the
Elasticsearch distribution could not attach its entitlement agent in the
restricted development environment. The integration test is provided for a
supported local runtime; the stub is not a substitute for that test.

## OIDC accounts (optional)

The default offline mode still uses fictional anonymous session data. The
`oidc` profile requires a configured OpenID Connect provider for personal
collection, recommendations, quotes and orders. Accounts resolve to stable
PostgreSQL IDs using verified issuer and subject, not email or client input.
Anonymous and authenticated collections are separate; no automatic migration.
The catalog and current offer prices remain public.

    OIDC_ISSUER=https://your-provider.example OIDC_CLIENT_ID=... OIDC_CLIENT_SECRET=... SPRING_PROFILES_ACTIVE=oidc mvn spring-boot:run

Register the redirect URI `http://localhost:8080/login/oauth2/code/shelf` for
local use, then open `/oauth2/authorization/shelf`. Never commit credentials.
For API writes send the CSRF header and token from `GET /api/session`; the
OIDC profile requires CSRF protection. The browser shows sign-in and sign-out controls, retrieves
the CSRF token and disables personal actions while signed out. Tests use simulated OIDC principals and a disposable PostgreSQL
database. A separate real HTTP flow test starts an ephemeral loopback
issuer with newly generated RSA keys and synthetic identities. It exercises
discovery, authorization-code exchange, signed ID tokens, wrong
state/nonce/signature, replay of a consumed callback, CSRF, order isolation,
logout and re-login. No external identity provider is contacted.

    python3 -m pip install cryptography
    DATABASE_URL=jdbc:postgresql://127.0.0.1:15432/postgres python3 scripts/oidc-flow-smoke.py target/perfume-shelf-0.1.0-SNAPSHOT.jar

Run against a fresh disposable local PostgreSQL database with Java 21;
the fixture uses local ports 18085/18086 and is not a production provider.

For a reverse-proxy deployment set `OIDC_REDIRECT_URI` to the exact
registered external callback URL, for example
`http://localhost:8088/login/oauth2/code/shelf` for the local gateway.
A real public HTTPS deployment must use its own HTTPS callback. Do not
enable broad forwarded-header trust just to generate a redirect. The OIDC profile
uses relative local redirects so failures, login success and logout remain
on the gateway origin, not on the internal service host.
To exercise the entire login and session flow through the packaged gateway,
pass its jar as a second argument to the smoke script; it starts the gateway
on loopback port 18088 and rejects redirects to any unexpected origin.

    mvn -f services/gateway/pom.xml package
    DATABASE_URL=jdbc:postgresql://127.0.0.1:15432/postgres python3 scripts/oidc-flow-smoke.py target/perfume-shelf-0.1.0-SNAPSHOT.jar services/gateway/target/shelf-gateway-0.1.0-SNAPSHOT.jar

Use a fresh disposable database for each run.

The UI test can exercise anonymous, signed-in and signed-out mock states:

    node scripts/catalog-ui-test.cjs
    node scripts/catalog-ui-test.cjs signed-in
    node scripts/catalog-ui-test.cjs signed-out

    OUTBOX_TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/perfume_test mvn -Dtest=OidcAccountIntegrationTest test

## Health probes

Spring Boot Actuator exposes only health. Kubernetes and local deployment
checks can use:

    curl http://localhost:8080/actuator/health/liveness
    curl http://localhost:8080/actuator/health/readiness

Liveness reflects application state; readiness includes the required
PostgreSQL connection and application readiness state. The optional Redis
and Elasticsearch paths degrade to the database, so they are not readiness
dependencies. Responses expose status without component or configuration
details. The probes also work without login in the OIDC profile.

## Independent catalog service

The catalog read API can now be packaged separately from the application.
It compiles the same bounded catalog package and fixture SQL without including
accounts, quotes, collections or order code. Use a **separate** local
PostgreSQL database (for example, `perfume_catalog`), not the app database.

    mvn -f services/catalog-service/pom.xml package
    CATALOG_DATABASE_URL=jdbc:postgresql://localhost:5432/perfume_catalog java -jar services/catalog-service/target/catalog-service-0.1.0-SNAPSHOT.jar
    python3 scripts/catalog-service-smoke.py

The service listens on port 8081 by default, exposes the existing
`/api/perfumes` contract and supports the same optional search/cache profiles.
The original app retains its catalog endpoint and local reference rows for
orders and collections while the read API is extracted. Both initially use shared fictional fixture SQL. For a disposable local demo,
the offline snapshot utility can synchronize the catalog-only database from
the core's current fictional reference records. It uses a read-only,
repeatable-read source snapshot and a transactional target projection. It
copies only perfume, note and barcode rows, never accounts, collections,
prices or orders. The printed `catalog-v1` SHA-256 identifies the exact
sorted content; repeating the import is a no-op when the snapshot matches.

### Synchronize the demo catalog

Initialize both databases by launching the applications normally. For an
example of drift, initialize the core with `expanded-catalog` and the catalog
without it (15 versus 3 perfumes). Stop both applications and the gateway
before synchronization; run with the JDBC driver already in your local
Maven repository:

    export DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/perfume
    export CATALOG_DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/perfume_catalog
    export DATABASE_USER=perfume DATABASE_PASSWORD=local-demo-only
    DRIVER=$(find ~/.m2/repository/org/postgresql/postgresql -name 'postgresql-*.jar' | head -1)
    java -cp "$DRIVER" scripts/SyncDemoCatalog.java --apply-demo
    java -cp "$DRIVER" scripts/SyncDemoCatalog.java --apply-demo

The first run reports `changed=true`; the second reports `changed=false`
with the same digest. On a fresh 15-versus-3 initialized database pair,
`python3 scripts/catalog-sync-smoke.py "$DRIVER"` checks the same workflow
and rejection of unsafe invocation (run instead of the two manual calls).
The destination must be a distinct loopback database
named `perfume_catalog` (or with a test suffix), containing only the three
catalog tables; core databases and non-fixture brands/barcodes are rejected.
The utility replaces stale catalog-only reference rows within one transaction,
verifies the result, and rolls back on failure. It is deliberately not an
HTTP endpoint or a continuously running replication service.

Restart the core with the same expanded profile and the catalog with its
baseline profile. The baseline seed does not overwrite synchronized rows.
With fresh disposable databases and without the optional Redis and
Elasticsearch profiles, run the existing expanded-catalog smoke through
the gateway:

    python3 scripts/expanded-catalog-smoke.py http://localhost:8088 http://localhost:8080

Optional search/cache indexes need a separate rebuild/invalidation lifecycle;
this demo does not claim live replication or synchronize external catalogs.

## Gateway and load balancing

The independent Spring Cloud Gateway uses a load-balanced catalog route
(`lb://catalog-service`) and forwards strictly listed shelf routes to the
core application. Start both applications using separate databases, then:

    mvn -f services/gateway/pom.xml package
    java -jar services/gateway/target/shelf-gateway-0.1.0-SNAPSHOT.jar
    python3 scripts/gateway-smoke.py

Open `http://localhost:8088` for the anonymous demo. The gateway uses Spring
Cloud LoadBalancer with local static discovery; additional instances can be
added with the command-line property
`--spring.cloud.discovery.client.simple.instances.catalog-service[1].uri=http://127.0.0.1:8082`. The gateway does not expose arbitrary
service paths or Actuator administration. The smoke test covers the public
catalog, same-origin session cookies, collection and idempotent order.
OIDC through a reverse proxy still needs a trusted forwarding configuration
and an actual provider acceptance test.

To verify load balancing against two deterministic local HTTP stubs:

    python3 scripts/gateway-loadbalancer-test.py

## Netflix Eureka (optional local profile)

Static discovery is the gateway default. For a local, registry-based demo,
build and run the standalone Netflix Eureka server:

    mvn -f services/discovery-server/pom.xml package
    java -jar services/discovery-server/target/discovery-server-0.1.0-SNAPSHOT.jar

Start the catalog and gateway with `SPRING_PROFILES_ACTIVE=eureka` (rebuild
their jars first). In this profile the gateway does not use the static
catalog address. The catalog registers under `catalog-service`, and the
gateway resolves the available instances via Eureka and Spring Cloud
LoadBalancer. The core app URL remains explicitly configured.

    python3 scripts/eureka-smoke.py

The registry binds to loopback by default and is intended only for a local
demo; do not expose it publicly without authentication and transport security.
Allow time for registration and registry refresh. In Kubernetes, use native
Service discovery instead of running Eureka.

## Catalog circuit breaker

Gateway applies Resilience4j to the read-only catalog route. Repeated
upstream failures and timeouts open the circuit; after the wait window,
half-open probes allow recovery. A failure returns 503 with Retry-After,
not a misleading successful empty search. Order writes are not automatically
retried by the gateway.

    python3 scripts/gateway-circuit-test.py

The test runs the packaged gateway against a local HTTP upstream, verifies
the open circuit stops forwarding requests, then verifies recovery.

## Container demo

The original `compose.yaml` is still available for starting only the
development database and optional infrastructure. To build the three
application images and start the complete anonymous demo with two separate
PostgreSQL databases:

    docker compose -f compose.demo.yaml up -d --build --wait
    python3 scripts/gateway-smoke.py

The gateway is exposed only on loopback at `http://localhost:8088`.
Databases and application internals have no published host ports. To add
the local Kafka broker, Redis cache, and Elasticsearch index:

    docker compose -f compose.demo.yaml -f compose.demo-infra.yaml up -d --build --wait
    python3 scripts/gateway-smoke.py

The infrastructure overlay is a local-only demonstration using fictional
data; Elasticsearch and Kafka are not secured for production traffic.
The images run the Java application as a non-root user and expose health
probes. OIDC and Eureka remain optional profiles for separate local tests.

    python3 scripts/compose-config-test.py
    docker compose -f compose.demo.yaml -f compose.demo-infra.yaml config --quiet
    docker compose -f compose.demo.yaml -f compose.demo-infra.yaml down

The Compose configuration has been validated with the Compose CLI. The first
manual run verified the base image build and Gateway HTTP flow (before OCR);
the corrected infrastructure overlay and full Chromium scenario still need
a passing run. The JVM services have separate real-process smoke tests.

## Kubernetes

See [the Kubernetes demo](k8s/README.md) for deployment manifests, native
Service discovery, health probes, local isolated databases and the future
AWS/EKS mapping. The manifests are schema-validated; live cluster rollout
and paid cloud provisioning are not verified or performed.

## Manual acceptance

The **Demo acceptance** GitHub Actions workflow runs only with an explicit
manual dispatch. It uses a standard Ubuntu runner, synthetic fixtures,
read-only repository permissions, no credentials or deployment, and cleans
only its disposable Compose project. It checks the base images, Gateway
HTTP flow, Chromium collection and checkout, then real Elasticsearch query
counts, Redis cache values/TTL and the matching Kafka consumer projection.
The respective scripts are also reusable with a local test stack.

The optional Kafka overlay uses the image-owned `/var/lib/kafka/data`
directory and a fresh `kafka-store` named volume. Earlier demo revisions
used a root-owned mount under `/tmp`; old volumes are not deleted or migrated
automatically. See the
[Apache Kafka 3.9.1 image definition](https://github.com/apache/kafka/blob/3.9.1/docker/jvm/Dockerfile).
The base image build and Gateway smoke passed in the first manual run.
The Kafka mount correction still needs an actual overlay run.

No workflow runs on push or pull request. A passing HTTP result alone does
not prove that Redis or Elasticsearch was used, because those integrations
can fall back to PostgreSQL.

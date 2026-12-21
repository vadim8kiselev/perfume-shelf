# Perfume Shelf

Browse a fictional fragrance catalog and filter by exact note. Matches retain
all of their notes, not just the note used to find them.

## Run locally

Requirements: Java 21, Maven, and Docker Compose.

    docker compose up -d --wait db
    mvn spring-boot:run

Open http://localhost:8080 and search for **bergamot**. You should see Citrus
Switch and Rain Garden; clear the filter to see all three fragrances.

    curl 'http://localhost:8080/api/perfumes?note=bergamot'
    mvn test

The database and its example password are for local use only. No external
catalog, customer data, prices, authentication, or live orders are included.

See [Architecture](docs/ARCHITECTURE.md) for the planned services and deployment.

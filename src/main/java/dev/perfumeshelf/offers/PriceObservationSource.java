package dev.perfumeshelf.offers;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;

interface PriceObservationSource {
    List<Observation> load() throws IOException;

    record Observation(String perfumeId, String seller, OffsetDateTime observedAt, int costCents, int marketCents) {}
}

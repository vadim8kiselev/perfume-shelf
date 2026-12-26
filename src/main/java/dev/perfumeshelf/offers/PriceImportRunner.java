package dev.perfumeshelf.offers;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("price-import")
class PriceImportRunner implements ApplicationRunner {
    private final ApplicationContext context;
    private final PriceImporter importer;
    private final ObjectMapper json;
    private final String file;

    PriceImportRunner(ApplicationContext context, PriceImporter importer, ObjectMapper json,
                      @Value("${shelf.price-import.file:}") String file) {
        this.context = context;
        this.importer = importer;
        this.json = json;
        this.file = file;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (context instanceof WebServerApplicationContext || file.isBlank())
            throw new IllegalArgumentException("Price import requires a local fixture file and non-web mode");
        var source = new FixturePriceSource(Path.of(file), json);
        var observations = source.load();
        int inserted = importer.ingest(observations);
        LoggerFactory.getLogger(getClass()).info("Processed {} synthetic observations; {} inserted", observations.size(), inserted);
    }
}

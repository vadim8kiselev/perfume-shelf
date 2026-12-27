package dev.perfumeshelf;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class PerfumeShelf {
    public static void main(String[] args) {
        var context = SpringApplication.run(PerfumeShelf.class, args);
        if (context.getEnvironment().matchesProfiles("price-import", "telegram-fixture")) context.close();
    }
}

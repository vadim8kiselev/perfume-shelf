package dev.perfumeshelf.discovery;

import dev.perfumeshelf.identity.DemoActor;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class RecommendationController {
    private final Recommendations recommendations;

    RecommendationController(Recommendations recommendations) {
        this.recommendations = recommendations;
    }

    @GetMapping("/api/recommendations")
    ResponseEntity<List<Recommendations.Match>> browse(HttpServletRequest request,
            @RequestParam(defaultValue="similar") String mode) {
        if (!mode.equals("similar") && !mode.equals("different"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown recommendation mode");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(recommendations.forOwner(DemoActor.existing(request), mode.equals("different")));
    }
}

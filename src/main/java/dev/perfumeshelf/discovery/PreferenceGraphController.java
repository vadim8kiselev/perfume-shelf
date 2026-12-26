package dev.perfumeshelf.discovery;

import dev.perfumeshelf.identity.DemoActor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PreferenceGraphController {
    private final PreferenceGraph graph;

    PreferenceGraphController(PreferenceGraph graph) { this.graph = graph; }

    @GetMapping("/api/preference-graph")
    ResponseEntity<PreferenceGraph.Graph> browse(HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(graph.forOwner(DemoActor.existing(request)));
    }
}

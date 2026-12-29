package dev.perfumeshelf.collection;

import jakarta.servlet.http.HttpServletRequest;
import dev.perfumeshelf.identity.DemoActor;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/collection")
class ShelfController {
    private final Shelf shelf;

    ShelfController(Shelf shelf) {
        this.shelf = shelf;
    }

    @GetMapping
    ResponseEntity<List<Shelf.Entry>> browse(HttpServletRequest request) {
        UUID owner = DemoActor.existing(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(owner == null ? List.of() : shelf.find(owner));
    }

    @GetMapping("/profile")
    ResponseEntity<ShelfProfile> profile(HttpServletRequest request) {
        UUID owner = DemoActor.existing(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(owner == null ? ShelfProfile.from(List.of()) : shelf.profile(owner));
    }

    @PutMapping("/{perfumeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void add(@PathVariable String perfumeId, HttpServletRequest request) {
        UUID owner = DemoActor.ensure(request);
        if (!shelf.add(owner, perfumeId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown fragrance");
        }
    }

    @DeleteMapping("/{perfumeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable String perfumeId, HttpServletRequest request) {
        UUID owner = DemoActor.existing(request);
        if (owner != null) {
            shelf.remove(owner, perfumeId);
        }
    }

}

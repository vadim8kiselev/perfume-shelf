package dev.perfumeshelf.identity;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
class SessionController {
    private final Environment environment;
    SessionController(Environment environment) { this.environment = environment; }

    @GetMapping("/api/session")
    ResponseEntity<Session> current(HttpServletRequest request) {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean oidc = environment.acceptsProfiles(Profiles.of("oidc"));
        boolean signedIn = auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof OidcUser;
        var csrf = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Session(oidc, signedIn,
            csrf == null ? null : csrf.getHeaderName(), csrf == null ? null : csrf.getParameterName(),
            csrf == null ? null : csrf.getToken()));
    }

    record Session(boolean loginRequired, boolean signedIn, String csrfHeader, String csrfParameter, String csrfToken) {}
}

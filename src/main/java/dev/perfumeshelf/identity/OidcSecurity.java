package dev.perfumeshelf.identity;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication(type = org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type.SERVLET)
@Profile("oidc")
class OidcSecurity {
    @Bean
    SecurityFilterChain signedInDemo(HttpSecurity http, Accounts accounts) throws Exception {
        return http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/index.html", "/catalog.js", "/error", "/api/perfumes", "/api/perfumes/barcode", "/api/perfumes/facets",
                    "/api/offers/**", "/api/session", "/oauth2/**", "/login/**",
                    "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(errors -> errors.defaultAuthenticationEntryPointFor(
                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED), new AntPathRequestMatcher("/api/**")))
            .oauth2Login(login -> login.defaultSuccessUrl("/", true))
            .logout(logout -> logout.logoutSuccessUrl("/"))
            .addFilterAfter(new AccountFilter(accounts), AuthorizationFilter.class)
            .build();
    }

    private static class AccountFilter extends OncePerRequestFilter {
        private final Accounts accounts;
        AccountFilter(Accounts accounts) { this.accounts = accounts; }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                        FilterChain chain) throws ServletException, IOException {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (request.getServletPath().startsWith("/api/") || request.getRequestURI().startsWith("/api/")) {
                if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof OidcUser user)
                    DemoActor.bindAccount(request, accounts.resolve(user.getIssuer().toString(), user.getSubject()));
                else if (auth != null && auth.isAuthenticated()
                    && !(auth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken)) {
                    response.sendError(HttpStatus.UNAUTHORIZED.value());
                    return;
                }
            }
            chain.doFilter(request, response);
        }
    }
}

package dev.perfumeshelf.identity;

import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "OIDC_CLIENT_ID=demo", "OIDC_CLIENT_SECRET=demo-only", "OIDC_ISSUER=https://issuer.invalid"
})
@AutoConfigureMockMvc
@ActiveProfiles("oidc")
@Import(OidcAccountIntegrationTest.Provider.class)
@EnabledIfEnvironmentVariable(named = "OUTBOX_TEST_DATABASE_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:.*")
class OidcAccountIntegrationTest {
    @Autowired Accounts accounts;
    @Autowired MockMvc mvc;

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", () -> System.getenv("OUTBOX_TEST_DATABASE_URL"));
        p.add("spring.datasource.username", () -> System.getenv().getOrDefault("DATABASE_USER", "perfume"));
        p.add("spring.datasource.password", () -> System.getenv().getOrDefault("DATABASE_PASSWORD", "local-demo-only"));
    }

    @Test void protectsPersonalApiAndIsolatesAccountsAcrossSessions() throws Exception {
        var alice = UUID.randomUUID().toString();
        var bob = UUID.randomUUID().toString();
        mvc.perform(get("/api/perfumes")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/api/collection")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/preference-graph")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/session")).andExpect(status().isOk())
            .andExpect(jsonPath("$.loginRequired").value(true)).andExpect(jsonPath("$.csrfToken").isString())
            .andExpect(jsonPath("$.csrfParameter").value("_csrf"));
        mvc.perform(put("/api/collection/citrus-switch").with(user(alice))).andExpect(status().isForbidden());
        mvc.perform(put("/api/collection/citrus-switch").with(user(alice)).with(csrf()))
            .andExpect(status().isNoContent());
        mvc.perform(get("/api/collection").with(user(alice))).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value("citrus-switch"));
        mvc.perform(get("/api/collection").with(user(bob))).andExpect(status().isOk())
            .andExpect(content().json("[]"));
        mvc.perform(get("/api/preference-graph").with(user(alice))).andExpect(status().isOk())
            .andExpect(jsonPath("$.nodes[0].id").value("citrus-switch"))
            .andExpect(jsonPath("$.nodes[0].owned").value(true));
        mvc.perform(get("/api/preference-graph").with(user(bob))).andExpect(status().isOk())
            .andExpect(jsonPath("$.nodes").isEmpty());
        mvc.perform(delete("/api/collection/citrus-switch").with(user(alice)).with(csrf()))
            .andExpect(status().isNoContent());
        mvc.perform(post("/logout").with(user(alice))).andExpect(status().isForbidden());
        mvc.perform(post("/logout").with(user(alice)).with(csrf())).andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/"));
    }

    @Test void resolvesConcurrentLoginAndSeparatesIssuers() throws Exception {
        var subject = UUID.randomUUID().toString();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> accounts.resolve("https://one.invalid", subject));
            var b = executor.submit(() -> accounts.resolve("https://one.invalid", subject));
            assertEquals(a.get(), b.get());
            assertNotEquals(a.get(), accounts.resolve("https://two.invalid", subject));
        }
    }

    private static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor user(String sub) {
        return oidcLogin().idToken(token -> token.subject(sub).claim("iss", "https://issuer.invalid"));
    }

    @TestConfiguration
    static class Provider {
        @Bean ClientRegistrationRepository clientRegistrationRepository() {
            var registration = ClientRegistration.withRegistrationId("shelf")
                .clientId("demo").clientSecret("demo-only").scope("openid")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("https://issuer.invalid/authorize").tokenUri("https://issuer.invalid/token")
                .jwkSetUri("https://issuer.invalid/jwks").issuerUri("https://issuer.invalid")
                .userNameAttributeName("sub").clientName("Demo").build();
            return new InMemoryClientRegistrationRepository(registration);
        }
    }
}

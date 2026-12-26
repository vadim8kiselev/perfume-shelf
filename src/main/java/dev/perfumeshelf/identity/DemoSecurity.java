package dev.perfumeshelf.identity;

import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication(type = org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type.SERVLET)
@Profile("!oidc")
public class DemoSecurity {
    @Bean
    SecurityFilterChain anonymousDemo(HttpSecurity http) throws Exception {
        // The offline demo uses only fictional anonymous session data.
        return http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
            .csrf(csrf -> csrf.disable()).build();
    }
}

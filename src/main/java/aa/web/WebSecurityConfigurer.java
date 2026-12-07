package aa.web;

import oidc.security.CustomOidcUserService;
import oidc.security.LocalDevelopmentAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.NoOpPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@EnableWebSecurity
public class WebSecurityConfigurer {

    // Kept below /aa/api, so the OIDC login endpoints are reachable through the same reverse proxy paths
    public static final String OAUTH2_AUTHORIZATION_BASE_URI = "/aa/api/oauth2/authorization";
    public static final String OAUTH2_REDIRECT_BASE_URI = "/aa/api/login/oauth2/code/*";

    @Value("${api.lifecycle.username}")
    private String lifeCycleUserName;

    @Value("${api.lifecycle.password}")
    private String lifeCyclePassword;

    @Value("${security.internal_user_name}")
    private String attributeAggregationUserName;

    @Value("${security.internal_password}")
    private String attributeAggregationPassword;

    @Bean
    @SuppressWarnings("deprecation")
    PasswordEncoder getPasswordEncoder() {
        return NoOpPasswordEncoder.getInstance();
    }

    @Bean
    public SecurityFilterChain orcidFilterChain(HttpSecurity http,
                                                Environment environment) throws Exception {
        http
            .securityMatcher("/aa/api/redirect", "/aa/api/client/**",
                OAUTH2_AUTHORIZATION_BASE_URI + "/**", OAUTH2_REDIRECT_BASE_URI)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
            .csrf(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                .anyRequest()
                .authenticated()
            )
            .oauth2Login(oauth2Login -> oauth2Login
                .authorizationEndpoint(authorization -> authorization
                    .baseUri(OAUTH2_AUTHORIZATION_BASE_URI))
                .redirectionEndpoint(redirection -> redirection.baseUri(OAUTH2_REDIRECT_BASE_URI))
                .userInfoEndpoint(userInfo -> userInfo
                    .oidcUserService(new CustomOidcUserService(oidcUser -> {
                        //No user provisioning needed, accounts are created when an ORCID is linked
                    })))
            );
        if (environment.acceptsProfiles(Profiles.of("test", "mock"))) {
            //Avoids an OIDC login for tests and local development
            http.addFilterBefore(new LocalDevelopmentAuthenticationFilter(), AnonymousAuthenticationFilter.class);
        }
        return http.build();
    }


    @Bean
    public SecurityFilterChain lifeCycleFilterChain(HttpSecurity http) throws Exception {
        return http
            .securityMatcher("/aa/api/deprovision/**")
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(AbstractHttpConfigurer::disable)
            .addFilterBefore(
                new BasicAuthenticationFilter(
                    new BasicAuthenticationManager(lifeCycleUserName, lifeCyclePassword)
                ), BasicAuthenticationFilter.class
            )
            .authorizeHttpRequests(auth -> auth
                .anyRequest()
                .authenticated()
            )
            .build();

    }

    @Bean
    public SecurityFilterChain attributeAggregationFilterChain(HttpSecurity http) throws Exception {
        return http
            .securityMatcher("/aa/api/internal/**")
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(AbstractHttpConfigurer::disable)
            .addFilterBefore(new BasicAuthenticationFilter(new BasicAuthenticationManager(attributeAggregationUserName, attributeAggregationPassword)),
                BasicAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/internal/health", "/internal/info")
                .permitAll()
                .anyRequest()
                .authenticated()
            )
            .build();
    }

    @Configuration
    public class MvcConfig implements WebMvcConfigurer {

        @Override
        public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
            configurer.favorParameter(false);
        }

    }


}

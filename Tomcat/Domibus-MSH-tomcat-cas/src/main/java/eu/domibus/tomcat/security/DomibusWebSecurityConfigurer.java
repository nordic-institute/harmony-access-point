package eu.domibus.tomcat.security;

import eu.domibus.core.security.configuration.AbstractWebSecurityConfigurerAdapter;
import eu.domibus.core.security.configuration.SecurityExternalAuthProviderCondition;
import eu.domibus.web.security.AuthenticationService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.cas.authentication.CasAuthenticationProvider;
import org.springframework.security.cas.web.CasAuthenticationEntryPoint;
import org.springframework.security.cas.web.CasAuthenticationFilter;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.builders.WebSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.access.ExceptionTranslationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.servlet.handler.HandlerMappingIntrospector;

import static eu.domibus.tomcat.security.DomibusCasConfigurer.*;
import static org.springframework.http.HttpMethod.GET;

@Conditional(SecurityExternalAuthProviderCondition.class)
@EnableWebSecurity
@EnableMethodSecurity
@Configuration
public class DomibusWebSecurityConfigurer extends AbstractWebSecurityConfigurerAdapter {

    private final DomibusCasUserService domibusCasUserService;

    private final AuthenticationManager authenticationManager;

    private final CasAuthenticationFilter casAuthenticationFilter;

    private final CasAuthenticationEntryPoint casAuthenticationEntryPoint;

    private final CasAuthenticationProvider casAuthenticationProvider;

    public DomibusWebSecurityConfigurer(DomibusCasUserService domibusCasUserService,
                                        @Qualifier(CAS_AUTHENTICATION_MANAGER) AuthenticationManager authenticationManager,
                                        @Qualifier(CAS_AUTHENTICATION_FILTER) CasAuthenticationFilter casAuthenticationFilter,
                                        @Qualifier(CAS_AUTHENTICATION_ENTRY_POINT) CasAuthenticationEntryPoint casAuthenticationEntryPoint,
                                        @Qualifier(CAS_AUTHENTICATION_PROVIDER) CasAuthenticationProvider casAuthenticationProvider) {
        this.domibusCasUserService = domibusCasUserService;
        this.authenticationManager = authenticationManager;
        this.casAuthenticationFilter = casAuthenticationFilter;
        this.casAuthenticationEntryPoint = casAuthenticationEntryPoint;
        this.casAuthenticationProvider = casAuthenticationProvider;
    }

    @Bean(name = "authenticationService")
    public AuthenticationService authenticationService() {
        return new DomibusCasAuthenticationServiceImpl();
    }

    @Bean(name = "mvcHandlerMappingIntrospector")
    public HandlerMappingIntrospector mvcHandlerMappingIntrospector() {
        return new HandlerMappingIntrospector();
    }

    @Override
    public void configureWebSecurity(WebSecurity web) {
        web.ignoring().requestMatchers("/logout/**");
    }

    @Override
    public void configureHttpSecurity(HttpSecurity http) throws Exception {
        PathPatternRequestMatcher.Builder matcherBuilder = PathPatternRequestMatcher.withDefaults();
        http.authorizeHttpRequests(authorizeHttpRequests ->
                        authorizeHttpRequests
                                .requestMatchers("/rest/internal/super/security/user/domain").authenticated()
                                .requestMatchers(CAS_ENDPOINT_PATH).authenticated())
                .sessionManagement(see -> see.sessionFixation().none())
//                .userDetailsService(domibusCasUserService)
                .authenticationProvider(casAuthenticationProvider)
                .authenticationManager(authenticationManager)
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .defaultAuthenticationEntryPointFor(casAuthenticationEntryPoint, matcherBuilder.matcher(GET, CAS_ENDPOINT_PATH)))
//                        .authenticationEntryPoint(casAuthenticationEntryPoint))
                .addFilterAfter(casAuthenticationFilter, ExceptionTranslationFilter.class);
    }


}


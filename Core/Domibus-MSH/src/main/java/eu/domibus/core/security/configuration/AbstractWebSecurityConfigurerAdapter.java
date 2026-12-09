package eu.domibus.core.security.configuration;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.web.filter.CookieFilter;
import eu.domibus.web.filter.SetDomainFilter;
import eu.domibus.web.header.ServerHeaderWriter;
import eu.domibus.web.matcher.URLCsrfMatcher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.builders.WebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.Http403ForbiddenEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_UI_SESSION_SECURE;
import static org.springframework.security.config.Customizer.withDefaults;


/**
 * Abstract class for Domibus security configuration
 * <p>
 * It declares abstract methods which need to be overridden by each implementation. Common code is exposed in non abstract methods.
 *
 * @author Catalin Enache
 * @since 4.1
 */
public abstract class AbstractWebSecurityConfigurerAdapter {

    public static final String DOMIBUS_EXTERNAL_API_PREFIX = "/ext";
    public static final String PLUGIN_API_PREFIX = "/api";

    @Autowired
    URLCsrfMatcher csrfURLMatcher;

    @Autowired
    SetDomainFilter setDomainFilter;

    @Autowired
    Http403ForbiddenEntryPoint http403ForbiddenEntryPoint;

    @Autowired
    CookieFilter cookieFilter;

    @Autowired
    ServerHeaderWriter serverHeaderWriter;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        configureHttpSecurity(http);
        configureHttpSecurityCommon(http);
        return http.build();
    }

    @Bean
    public WebSecurityCustomizer webSecurityCustomizer() {
        return web -> {
            configureWebSecurity(web);
            configureWebSecurityCommon(web);
        };
    }

    /**
     * configure {@link HttpSecurity} - to be implemented
     *
     * @param http
     * @throws Exception
     */
    protected abstract void configureHttpSecurity(HttpSecurity http) throws Exception;

    /**
     * configure {@link WebSecurity} - to be implemented
     *
     * @param web
     * @throws Exception
     */
    protected abstract void configureWebSecurity(WebSecurity web);

    /**
     * common web security common configuration
     *
     * @param web {@link WebSecurity} to configure
     */
    private void configureWebSecurityCommon(WebSecurity web) {
        web
                .ignoring().requestMatchers("/services/**")
                .and()
                .ignoring().requestMatchers(DOMIBUS_EXTERNAL_API_PREFIX + "/**")
                .and()
                .ignoring().requestMatchers(PLUGIN_API_PREFIX + "/**");
    }

    /**
     * common http security config
     *
     * @param httpSecurity
     */
    protected void configureHttpSecurityCommon(HttpSecurity httpSecurity) throws Exception {
        CookieCsrfTokenRepository tokenRepository = buildCsrfTokenRepository();
        XorCsrfTokenRequestAttributeHandler delegate = new XorCsrfTokenRequestAttributeHandler();
        delegate.setCsrfRequestAttributeName(null);
        CsrfTokenRequestHandler requestHandler = delegate::handle;

        httpSecurity
                .authorizeHttpRequests(authorizeHttpRequests -> authorizeHttpRequests
                        .requestMatchers("/").permitAll()
                        .requestMatchers("/index.html").permitAll() // required by the initial redirection from /domibus to /domibus/console
                        .requestMatchers("/console/**").permitAll()
                        .requestMatchers("/rest/public/**").permitAll()
                        .requestMatchers("/rest/internal/user/**").authenticated()
                        .requestMatchers("/rest/internal/admin/**").hasAnyAuthority(AuthRole.ROLE_ADMIN.name(), AuthRole.ROLE_AP_ADMIN.name())
                        .requestMatchers("/rest/internal/super/**").hasAnyAuthority(AuthRole.ROLE_AP_ADMIN.name())
                        .requestMatchers("/metrics/**").hasAnyAuthority(AuthRole.ROLE_ADMIN.name(), AuthRole.ROLE_AP_ADMIN.name())
                )
                .headers(headers -> headers
                        .addHeaderWriter(serverHeaderWriter)
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny)
                        .contentTypeOptions(withDefaults())
                        .xssProtection(withDefaults())
                        .contentSecurityPolicy(contentSecurityPolicy -> contentSecurityPolicy
                                .policyDirectives("default-src 'self'; " +
                                        // update the two hashes below whenever changing the corresponding inline scripts present in the main index.html
                                        "script-src 'self' 'sha256-7GstmVwvH5YO3L0gIYQ7n7fOjRchQ1GZEZBc9NOP+mA='; " +
                                        "child-src 'none'; " +
                                        "connect-src 'self'; " +
                                        "img-src * 'self' data: https:; " +
                                        "style-src 'self' 'unsafe-inline'; " +
                                        "frame-ancestors 'self'; " +
                                        "form-action 'self';")
                        )
                )
                .httpBasic(httpSecurityHttpBasic -> httpSecurityHttpBasic
                        .authenticationEntryPoint(http403ForbiddenEntryPoint)
                )
                .addFilterBefore(setDomainFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(cookieFilter, SetDomainFilter.class)
                .csrf(csrf -> csrf
                        .csrfTokenRepository(tokenRepository)
                        .csrfTokenRequestHandler(requestHandler)
                        .requireCsrfProtectionMatcher(csrfURLMatcher)
                )
                .securityContext(context -> context
                        .requireExplicitSave(false)
                );
    }

    private CookieCsrfTokenRepository buildCsrfTokenRepository() {
        final CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();

        // the XSRF-TOKEN cookie needs to be read by the Angular code in our domibus admin console, so we cannot mark it as 'httpOnly'
        Boolean secure = domibusPropertyProvider.getBooleanProperty(DOMIBUS_UI_SESSION_SECURE);
        repository.setCookieCustomizer(cookieCustomizer -> cookieCustomizer.secure(secure));
        return repository;
    }
}

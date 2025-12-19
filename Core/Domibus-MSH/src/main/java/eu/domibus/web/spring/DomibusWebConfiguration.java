package eu.domibus.web.spring;

import eu.domibus.web.converter.CustomMappingJackson2HttpMessageConverter;
import eu.domibus.web.rest.validators.RestQueryParamsValidationInterceptor;
import eu.domibus.web.security.AuthenticatedPrincipalInterceptor;
import eu.domibus.web.security.DefaultPasswordInterceptor;
import org.apache.http.HttpStatus;
import org.springframework.context.annotation.*;
import org.springframework.core.Ordered;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.validation.beanvalidation.MethodValidationPostProcessor;
import org.springframework.web.servlet.config.annotation.*;

import java.util.List;

/**
 * @author Cosmin Baciu, Ion Perpegel
 * @since 4.2
 * <p>
 * Java configuration (that replaces mvc-dispatcher-servlet) for configuring dispatcher servlet
 */
@EnableWebMvc
@Configuration("domibusWebConfiguration")
@Import(DomibusWebContextSelector.class)
@ComponentScan(basePackages = "eu.domibus.web")
@ImportResource("classpath*:config/*-domibusServlet.xml")
@EnableAspectJAutoProxy(proxyTargetClass = true)
public class DomibusWebConfiguration implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(defaultPasswordInterceptor())
                .addPathPatterns("/rest/**")
                .excludePathPatterns("/rest/public/**")
                .excludePathPatterns("/rest/internal/user/security/user/connected")
                .excludePathPatterns("/rest/internal/user/application/info")
                .excludePathPatterns("/rest/internal/user/application/multitenancy")
                .excludePathPatterns("/rest/internal/user/application/passwordPolicy")
                .excludePathPatterns("/rest/internal/user/security/user")
                .excludePathPatterns("/rest/internal/user/security/user/password")
        ;

        registry.addInterceptor(restQueryParamsValidationInterceptor())
                .addPathPatterns("/rest/**");

        registry.addInterceptor(authenticatedPrincipalInterceptor())
                .addPathPatterns("/rest/**");

    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        // server forwarding doesn't update the URL in the client so we use client redirection instead (i.e. HTTP 302 Found redirection response status code)
        registry.addRedirectViewController("/", "/console/index.html")
                .setKeepQueryParams(true)
                .setStatusCode(org.springframework.http.HttpStatus.FOUND);
        registry.addRedirectViewController("/console", "/console/index.html")
                .setKeepQueryParams(true)
                .setStatusCode(org.springframework.http.HttpStatus.FOUND);
    }

    @Override
    public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        converters.addFirst(customMappingJackson2HttpMessageConverter());
    }

    @Override
    public void addResourceHandlers(final ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/console/**").addResourceLocations("/");
    }

    @Bean
    DefaultPasswordInterceptor defaultPasswordInterceptor() {
        return new DefaultPasswordInterceptor();
    }

    @Bean
    RestQueryParamsValidationInterceptor restQueryParamsValidationInterceptor() {
        return new RestQueryParamsValidationInterceptor();
    }

    @Bean
    AuthenticatedPrincipalInterceptor authenticatedPrincipalInterceptor() {
        return new AuthenticatedPrincipalInterceptor();
    }

    @Bean
    CustomMappingJackson2HttpMessageConverter customMappingJackson2HttpMessageConverter() {
        CustomMappingJackson2HttpMessageConverter bean = new CustomMappingJackson2HttpMessageConverter();
        bean.setJsonPrefix(")]}',\n");
        return bean;
    }

    @Bean
    public javax.validation.Validator localValidatorFactoryBean() {
        return new LocalValidatorFactoryBean();
    }

    @Bean
    public MethodValidationPostProcessor methodValidationPostProcessor() {
        return new MethodValidationPostProcessor();
    }
}

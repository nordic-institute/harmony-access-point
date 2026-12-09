package eu.domibus.tomcat.property;

import static org.junit.jupiter.api.Assertions.assertTrue;

import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.core.property.CorePropertyMetadataManagerImpl;
import eu.domibus.tomcat.TomcatCommonPropertyMetadataManager;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class HarmonyPasswordDefaultHygieneTest {

    private static final List<String> CLASSPATH_DEFAULTS = Arrays.asList(
        "config/domibus-default.properties",
        "config/domibus.properties"
    );

    private static final String TOMCAT_SUBCONTEXT = "MSH";

    @Test
    void passwordDefaultsMustNotContainPlaceholders() throws IOException {
        Map<String, DomibusPropertyMetadata> known = collectKnownProperties();
        Set<String> passwordKeys = known.values().stream()
            .filter(md -> md.getTypeAsEnum() == DomibusPropertyMetadata.Type.PASSWORD)
            .map(DomibusPropertyMetadata::getName)
            .collect(Collectors.toSet());

        List<String> violations = new ArrayList<>();

        for (String location : CLASSPATH_DEFAULTS) {
            ClassPathResource resource = new ClassPathResource(location);
            if (!resource.exists()) {
                continue;
            }
            collectViolations(location, loadProperties(resource), passwordKeys, violations);
        }

        // Also scan any classpath plugin defaults that might ship under config/*-plugin-default.properties
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] pluginDefaults = resolver.getResources("classpath*:config/*-plugin-default.properties");
        for (Resource pluginResource : pluginDefaults) {
            collectViolations(pluginResource.getFilename(), loadProperties(pluginResource), passwordKeys, violations);
        }

        assertTrue(violations.isEmpty(),
            "Password defaults containing placeholder syntax:\n  " + String.join("\n  ", violations));
    }

    /** A password is read literally, so a shipped default that holds a reference ships the reference itself. */
    private void collectViolations(String location, Properties props, Set<String> passwordKeys, List<String> violations) {
        for (String passwordKey : passwordKeys) {
            String value = props.getProperty(passwordKey);
            if (value != null && value.contains("${")) {
                violations.add(location + ":" + passwordKey);
            }
        }
    }

    private Map<String, DomibusPropertyMetadata> collectKnownProperties() {
        Map<String, DomibusPropertyMetadata> all = new HashMap<>();
        DomibusPropertyMetadataManagerSPI core = new CorePropertyMetadataManagerImpl();
        DomibusPropertyMetadataManagerSPI tomcat = new TomcatCommonPropertyMetadataManager(TOMCAT_SUBCONTEXT);
        all.putAll(core.getKnownProperties());
        all.putAll(tomcat.getKnownProperties());
        return all;
    }

    private Properties loadProperties(Resource resource) throws IOException {
        Properties props = new Properties();
        try (InputStream in = resource.getInputStream()) {
            props.load(in);
        }
        return props;
    }
}

package eu.domibus.core.property.env;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.function.UnaryOperator;

import static eu.domibus.api.property.DomibusPropertyProvider.DOMIBUS_PROPERTY_FILE;

/**
 * The pre-context read discipline for values consumed before the Spring Environment ladder exists:
 * a {@code -D} system property wins, then the environment as the ladder serves it (the curated
 * feeds, a companion-delivered secret opened once among them, then the raw spellings, then the
 * published defaults), then a floor. The floor is a caller-supplied factory bag, or the
 * WAR-internal classpath defaults when the caller has no bag in hand. The environment read is the
 * provenance's own, over the very source instances the ladder registers, so the pre-context answer
 * equals the post-context one and a secret file is read once per boot. No store row feeds these
 * keys: they are registered read-only.
 */
public final class HarmonyBootstrapRead {

    public static final String DEFAULT_PROPERTIES_RESOURCE = "config/domibus-default.properties";
    public static final String SERVER_PROPERTIES_RESOURCE = "config/" + DOMIBUS_PROPERTY_FILE;

    private final HarmonyProvenance provenance;

    /**
     * @param provenance the boot snapshot whose environment views the reads go through
     */
    public HarmonyBootstrapRead(HarmonyProvenance provenance) {
        this.provenance = provenance;
    }

    /**
     * Reads one upstream key with the pre-context discipline: {@code -D} over the environment tiers
     * over the given factory bag.
     */
    public String value(PropertySource<?> factoryBag, String upstreamKey) {
        return value(name -> {
            Object value = factoryBag.getProperty(name);
            return value != null ? value.toString() : null;
        }, upstreamKey);
    }

    /**
     * Reads one upstream key with the pre-context discipline over the WAR-internal classpath floor
     * (the shipped defaults plus the server overlay). For bootstrap reads with no factory bag in hand.
     */
    public String value(String upstreamKey) {
        Properties floor = classpathFloor();
        return value(floor::getProperty, upstreamKey);
    }

    /**
     * A read-only view applying the pre-context discipline over the given factory bag per read, for
     * upstream constructors that read their configuration through a {@code PropertySource}.
     */
    public PropertySource<?> view(PropertySource<?> factoryBag) {
        return new PropertySource<Object>("harmonyBootstrapReads", factoryBag) {
            @Override
            public Object getProperty(String name) {
                return value(factoryBag, name);
            }
        };
    }

    private String value(UnaryOperator<String> floor, String upstreamKey) {
        String systemProperty = System.getProperty(upstreamKey);
        if (systemProperty != null) {
            return systemProperty;
        }
        return provenance.environmentValue(upstreamKey).orElseGet(() -> floor.apply(upstreamKey));
    }

    /** The WAR-internal classpath floor: the shipped defaults plus the server overlay. */
    private static Properties classpathFloor() {
        Properties floor = new Properties();
        loadClasspathResource(floor, new ClassPathResource(DEFAULT_PROPERTIES_RESOURCE));
        loadClasspathResource(floor, new ClassPathResource(SERVER_PROPERTIES_RESOURCE));
        return floor;
    }

    private static void loadClasspathResource(Properties target, ClassPathResource resource) {
        if (!resource.exists()) {
            return;
        }
        try (InputStream inputStream = resource.getInputStream()) {
            target.load(inputStream);
        } catch (IOException readFailure) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001,
                    "Could not read classpath floor resource [" + resource + "]", readFailure);
        }
    }

}

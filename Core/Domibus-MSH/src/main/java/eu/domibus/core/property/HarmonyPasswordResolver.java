package eu.domibus.core.property;

import eu.domibus.core.property.HarmonyResolvedValue.Tier;
import eu.domibus.core.property.env.HarmonyEnvironmentPropertySource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.stereotype.Service;

/**
 * The read of a {@code Type.PASSWORD} property value. {@link PropertyRetrieveManager} delegates
 * every password read here. A password is literal text from every source: the first source in the
 * ladder's precedence that holds the key answers, byte for byte, and nothing inside the value is
 * expanded, which is why the environment's placeholder-resolving accessor is never called.
 */
@Service
public class HarmonyPasswordResolver {

    private final ConfigurableEnvironment environment;

    public HarmonyPasswordResolver(ConfigurableEnvironment environment) {
        this.environment = environment;
    }

    /** The effective value of a password property and its tier, or null when no source holds it. */
    public HarmonyResolvedValue resolve(String propertyName) {
        for (PropertySource<?> source : environment.getPropertySources()) {
            Object value = source.getProperty(propertyName);
            if (value != null) {
                return new HarmonyResolvedValue(value.toString(), tierOf(source));
            }
        }
        return null;
    }

    /**
     * A value is curated when the curated environment source served it, the one holding the feeds
     * the bootstrap settled: the same key answered by a stored row, by the raw source or by a
     * published default is not.
     */
    private static Tier tierOf(PropertySource<?> source) {
        return source instanceof HarmonyEnvironmentPropertySource.Curated ? Tier.CURATED : Tier.OTHER;
    }
}

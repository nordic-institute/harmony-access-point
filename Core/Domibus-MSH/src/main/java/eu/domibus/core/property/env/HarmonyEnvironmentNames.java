package eu.domibus.core.property.env;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The two naming contracts between a property key and the process environment. The published
 * name is the carrier the bootstrap publishes a key's value under: the key with its dots and
 * dashes folded to underscores, upper cased. The candidates are the spellings the environment may
 * feed a key under, in the one order every stage reads them. Neither contract is reversible: the
 * catalog carries the exact key, and the JVM never derives a key from a carrier. Both copies must
 * stay identical.
 */
public final class HarmonyEnvironmentNames {

    private HarmonyEnvironmentNames() {
    }

    /**
     * The carrier the bootstrap publishes the key's value under.
     *
     * @param key the dotted property key
     * @return the upper underscore form of the key
     */
    public static String publishedName(String key) {
        return key.replace('.', '_').replace('-', '_').toUpperCase(Locale.ROOT);
    }

    /**
     * The spellings that feed a key, highest precedence first: the dotted key, its underscore
     * form with the key's own case, and its upper underscore form. One list, so a lock names the
     * spelling that won at every stage.
     *
     * @param key the dotted property key
     * @return the spellings in precedence order, without repetition
     */
    public static List<String> candidates(String key) {
        Set<String> forms = new LinkedHashSet<>();
        forms.add(key);
        forms.add(key.replace('.', '_').replace('-', '_'));
        forms.add(publishedName(key));
        return List.copyOf(forms);
    }
}

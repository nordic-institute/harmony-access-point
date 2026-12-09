package eu.domibus.core.property.tools;

import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.property.CorePropertyMetadataManagerImpl;
import eu.domibus.core.property.DomibusPropertyConfiguration;
import eu.domibus.core.property.env.HarmonyBootstrapRead;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Verification tooling over a built WAR: checks that every property key the component catalog
 * declares is one this build knows, and that no key is claimed by two rows. The bootstrap applies
 * the translate rows at runtime, so this is the one place the JVM reads the catalog, and it runs
 * only in the artifact suites.
 *
 * <p>A key is known by exact equality: a reflected constant of the upstream key holders (the SPI
 * and the ws-plugin manager when on the classpath, {@code activeMQ.*} casing included), a key of
 * the runtime bag shipped in this WAR, or a child of a composable property the core registers,
 * which is how the security-profile and mail transport children are declared. Nothing is folded
 * and nothing is reversed: the catalog carries the key as the application registers it.
 */
public final class HarmonyPublishedCatalogCheck {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyPublishedCatalogCheck.class);

    static final List<String> BAG_PATTERNS = List.of(
            HarmonyBootstrapRead.DEFAULT_PROPERTIES_RESOURCE, HarmonyBootstrapRead.SERVER_PROPERTIES_RESOURCE,
            "classpath*:config/*-plugin-default.properties", "classpath*:config/*-extension-default.properties",
            "classpath*:config/tomcat/*-plugin.properties");

    // Holders of the upstream key constants. The one guaranteed on the classpath is a class
    // literal, so a rename moves it with the compiler instead of silently dropping its keys. The
    // ws-plugin manager is absent until its jar is on the classpath, so it can only be named by
    // string and loaded reflectively.
    private static final List<Class<?>> KEY_CONSTANT_HOLDERS = List.of(DomibusPropertyMetadataManagerSPI.class);

    private static final String WS_PLUGIN_HOLDER = "eu.domibus.plugin.ws.property.WSPluginPropertyManager";

    private static final Set<String> CONSTANT_KEYS = Collections.unmodifiableSet(reflectConstantKeys());

    private HarmonyPublishedCatalogCheck() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, HarmonyTranslateRow> rows = new HarmonyTranslateReader(Path.of(args[0])).read();
        var factory = new DomibusPropertyConfiguration().domibusProperties(
                DomibusConfigurationManagerSpiProvider.getConfigurationProvider(), false);
        factory.setSingleton(false);
        var bag = factory.getObject();
        Set<String> composableParents = composableParents(new CorePropertyMetadataManagerImpl().getKnownProperties());
        int declared = 0;
        int known = 0;
        boolean findings = false;
        for (var claim : claimsByKey(rows).entrySet()) {
            String key = claim.getKey();
            List<String> claimants = claim.getValue();
            declared += claimants.size();
            if (!isKnown(key, bag, composableParents)) {
                for (String row : claimants) {
                    System.out.println(row + " -> " + key + ": unknown key");
                }
                findings = true;
                continue;
            }
            known += claimants.size();
            if (claimants.size() > 1) {
                System.out.println(key + " <- " + String.join(", ", claimants) + ": claimed twice");
                findings = true;
            }
        }
        if (findings) {
            System.exit(1);
        }
        System.out.println("translate keys: " + declared + " declared, " + known + " known, bag: "
                + String.join(", ", BAG_PATTERNS)
                + ", external plugin and extension files excluded, WS plugin holder: "
                + (wsPluginHolderPresent() ? "present" : "absent"));
    }

    /**
     * The rows that declare each key, every occurrence kept: a row that names one key twice
     * claims it twice, which a set of row names would hide.
     */
    static Map<String, List<String>> claimsByKey(Map<String, HarmonyTranslateRow> rows) {
        Map<String, List<String>> claims = new LinkedHashMap<>();
        for (var row : rows.entrySet()) {
            for (String key : row.getValue().propertyKeys(row.getKey())) {
                claims.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row.getKey());
            }
        }
        return claims;
    }

    /**
     * Whether this build knows the key: a reflected constant, a key of the given bag, or a child
     * of one of the given composable parents, which is the parent, the separator and a nonempty
     * suffix.
     */
    static boolean isKnown(String key, Map<?, ?> bagKeys, Set<String> composableParents) {
        if (CONSTANT_KEYS.contains(key) || bagKeys.containsKey(key)) {
            return true;
        }
        for (String parent : composableParents) {
            String prefix = parent + DomibusPropertyMetadata.NAME_SEPARATOR;
            if (key.startsWith(prefix) && key.length() > prefix.length()) {
                return true;
            }
        }
        return false;
    }

    /** The names of the composable registrations among the given metadata. */
    static Set<String> composableParents(Map<String, DomibusPropertyMetadata> registrations) {
        Set<String> parents = new LinkedHashSet<>();
        for (DomibusPropertyMetadata metadata : registrations.values()) {
            if (metadata.isComposable()) {
                parents.add(metadata.getName());
            }
        }
        return parents;
    }

    private static Set<String> reflectConstantKeys() {
        Set<String> keys = new LinkedHashSet<>();
        for (Class<?> holder : KEY_CONSTANT_HOLDERS) {
            collectConstants(holder, holder.getName(), keys);
        }
        Class<?> wsPluginHolder = loadOptional(WS_PLUGIN_HOLDER);
        if (wsPluginHolder != null) {
            collectConstants(wsPluginHolder, WS_PLUGIN_HOLDER, keys);
        }
        return keys;
    }

    private static void collectConstants(Class<?> holder, String className, Set<String> keys) {
        for (Field field : holder.getFields()) {
            if (isStringConstant(field)) {
                recordConstant(field, className, keys);
            }
        }
    }

    private static boolean isStringConstant(Field field) {
        int modifiers = field.getModifiers();
        return Modifier.isStatic(modifiers) && Modifier.isFinal(modifiers)
            && field.getType() == String.class;
    }

    private static void recordConstant(Field field, String className, Set<String> keys) {
        try {
            String key = (String) field.get(null);
            if (key != null) {
                keys.add(key);
            }
        } catch (IllegalAccessException e) {
            LOG.warn("Published catalog check: cannot read constant [{}.{}]", className, field.getName());
        }
    }

    private static Class<?> loadOptional(String className) {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        ClassLoader[] loaders = {contextLoader, HarmonyPublishedCatalogCheck.class.getClassLoader()};
        for (ClassLoader loader : loaders) {
            if (loader == null) {
                continue;
            }

            try {
                return Class.forName(className, true, loader);
            } catch (ClassNotFoundException e) {
                // ws-plugin constants are absent until the plugin jar is on the classpath
            }
        }
        return null;
    }

    static boolean wsPluginHolderPresent() {
        return loadOptional(WS_PLUGIN_HOLDER) != null;
    }
}

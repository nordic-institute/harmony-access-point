package eu.domibus.core.property.env;

import eu.domibus.core.property.env.HarmonyProvenance.Channel;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;

import java.util.Map;

import static eu.domibus.core.property.env.HarmonyProvenance.NATIVE_INDEX;
import static eu.domibus.core.property.env.HarmonyProvenance.RESOLVE_SENTINEL;
import static eu.domibus.core.property.HarmonyPropertyScope.GLOBAL_SENTINEL;

public final class HarmonyProvenanceBootProbe {

    private HarmonyProvenanceBootProbe() {
    }

    public static void main(String[] arguments) {
        for (int i = 1; i < arguments.length; i++) {
            String[] property = arguments[i].split("=", 2);
            require(property[1].equals(System.getProperty(property[0])), "Missing adversarial JVM property " + property[0]);
        }
        String scenario = arguments[0];
        switch (scenario) {
            case "missing-sentinel" -> requireBootRefusal(RESOLVE_SENTINEL);
            case "duplicate-native" -> requireBootRefusal(NATIVE_INDEX + " domibus.pool.max");
            case "empty-indexes" -> {
                HarmonyProvenance provenance = HarmonyProvenance.fromBootIndexes();
                require(provenance.operatorVariables().isEmpty(), "A JVM index entered the census");
                require(provenance.classificationOf("HARMONY_DB_URL") == null, "A JVM index classified a variable");
                require(provenance.governingFeed(GLOBAL_SENTINEL, "domibus.datasource.url").isEmpty(), "Unexpected feed");
            }
            case "resolved" -> {
                HarmonyProvenance provenance = HarmonyProvenance.fromBootIndexes();
                require(provenance.classificationOf("HARMONY_DB_URL") == Channel.OPERATOR, "Operator index");
                require(provenance.classificationOf("HARMONY_NODE_ID") == Channel.DERIVED, "Derived index");
                require(provenance.classificationOf("HARMONY_TLS_ENABLED") == Channel.LEGACY, "Legacy index");
                require(provenance.classificationOf("HARMONY_POOL_MAX") == Channel.DEFAULT, "Default index");
                requireFeed(provenance, "domibus.datasource.url", Channel.OPERATOR, "HARMONY_DB_URL", true);
                requireFeed(provenance, "domibus.node.id", Channel.DERIVED, "HARMONY_NODE_ID", true);
                requireFeed(provenance, "domibus.tls.enabled", Channel.LEGACY, "SSL_ENABLED", true);
                requireFeed(provenance, "domibus.pool.max", Channel.DEFAULT, "HARMONY_POOL_MAX", false);
                requireFeed(provenance, "domibus.only.raw", Channel.RAW, "DOMIBUS_ONLY_RAW", true);
                require(Map.of("HARMONY_DB_URL", "jdbc:op", "HARMONY_TLS_ENABLED", "true")
                        .equals(provenance.operatorVariables()), "Census differs from the resolved environment");
            }
            case "native-property" -> requireFeed(HarmonyProvenance.fromBootIndexes(), "domibus.pool.max",
                    Channel.RAW, "domibus.pool.max", true);
            default -> throw new AssertionError("Unknown probe scenario " + scenario);
        }
        System.out.println("PROVENANCE_OK:" + scenario);
    }

    private static void requireBootRefusal(String fragment) {
        try {
            HarmonyProvenance.fromBootIndexes();
        } catch (IllegalStateException refusal) {
            require(refusal.getMessage().contains(fragment), "Unexpected boot refusal: " + refusal.getMessage());
            return;
        }
        throw new AssertionError("Boot accepted an environment that should refuse: " + fragment);
    }

    private static void requireFeed(HarmonyProvenance provenance, String key, Channel channel, String variable, boolean locked) {
        Feed feed = provenance.governingFeed(GLOBAL_SENTINEL, key).orElseThrow();
        require(feed.channel() == channel && feed.variableName().equals(variable) && feed.aboveStore() == locked,
                "Unexpected feed for " + key);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

package eu.domibus.jms.activemq;

import java.util.Arrays;
import java.util.stream.Collectors;

/** The catalog folds and validates curated words, so exact matching here serves the raw channel. */
enum HarmonyBrokerTlsMode {
    DISABLED("disabled"), VERIFY_CA("verify-ca"), VERIFY_FULL("verify-full");

    private final String word;

    HarmonyBrokerTlsMode(String word) {
        this.word = word;
    }

    static HarmonyBrokerTlsMode of(String property) {
        if (property == null || property.isBlank()) {
            return DISABLED;
        }
        for (HarmonyBrokerTlsMode mode : values()) {
            if (mode.word.equals(property)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("The message broker TLS mode '" + property
                + "' is not one of " + Arrays.stream(values()).map(HarmonyBrokerTlsMode::word).collect(Collectors.joining(", ")));
    }

    boolean verifies() {
        return this != DISABLED;
    }

    String word() {
        return word;
    }

    String hostNameWord() {
        return verifies() ? Boolean.toString(this == VERIFY_FULL) : null;
    }
}

package eu.domibus.core.property.store;

import eu.domibus.core.property.HarmonyPropertyScope;

import eu.domibus.core.property.store.HarmonyStoredPropertySource.Snapshot;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.StoredRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyStoredPropertySourceTest {

    private static final String LOCATION = "domibus.security.tls.generic.truststore.location";

    private static final String GLOBAL_ROW = LOCATION;

    private static final String BLUE_ROW = "blue." + LOCATION;

    private final HarmonyStoredPropertySource source = new HarmonyStoredPropertySource();

    @BeforeEach
    void installTwoRows() {
        source.install(new Snapshot(
                Map.of(GLOBAL_ROW, "/data/global.p12", BLUE_ROW, "/data/blue.p12"),
                Map.of(GLOBAL_ROW, new StoredRow(HarmonyPropertyScope.GLOBAL_SENTINEL, LOCATION, "/data/global.p12"),
                        BLUE_ROW, new StoredRow("blue", LOCATION, "/data/blue.p12"))));
    }

    @Test
    void theMaskedRowAnswersAsAbsentWhileEveryOtherRowKeepsServing() {
        String[] seen = new String[3];

        source.withRowMasked(BLUE_ROW, () -> {
            seen[0] = (String) source.getProperty(BLUE_ROW);
            seen[1] = (String) source.getProperty(GLOBAL_ROW);
            seen[2] = String.valueOf(source.containsProperty(BLUE_ROW));
            return null;
        });

        assertNull(seen[0]);
        assertEquals("/data/global.p12", seen[1]);
        assertEquals("false", seen[2]);
        assertTrue(source.snapshot().storedRows().containsKey(BLUE_ROW), "the mask hides the row from reads, the inventory keeps it");
    }

    @Test
    void theMaskEndsWithTheReadAndRestoresAnOuterMask() {
        String insideOuterAfterInner = source.withRowMasked(GLOBAL_ROW, () -> {
            source.withRowMasked(BLUE_ROW, () -> source.getProperty(BLUE_ROW));
            return (String) source.getProperty(GLOBAL_ROW);
        });

        assertNull(insideOuterAfterInner, "the outer mask is back once the inner read ends");
        assertEquals("/data/global.p12", source.getProperty(GLOBAL_ROW));
        assertEquals("/data/blue.p12", source.getProperty(BLUE_ROW));
        assertTrue(source.containsProperty(GLOBAL_ROW));
    }

    @Test
    void theMaskIsTheCallingThreadsOnly() throws Exception {
        Object[] otherThreadSaw = new Object[1];

        source.withRowMasked(GLOBAL_ROW, () -> {
            Thread other = new Thread(() -> otherThreadSaw[0] = source.getProperty(GLOBAL_ROW));
            other.start();
            try {
                other.join();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            return null;
        });

        assertEquals("/data/global.p12", otherThreadSaw[0]);
        assertFalse(source.withRowMasked(GLOBAL_ROW, () -> source.containsProperty(GLOBAL_ROW)));
    }
}

package eu.domibus.core.property.tools;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HarmonyTranslateRowTest {

    @Test
    void propertyKeysExtractsTheTargetKeysPerKind() {
        assertEquals(List.of("some.key"), propertyKeys("Direct some.key"));
        assertEquals(List.of("some.key"), propertyKeys("Inverted some.key"));
        assertEquals(List.of("some.key"), propertyKeys("Prefixed file:// some.key"));
        assertEquals(List.of("some.key"), propertyKeys("Duration some.key"));
        assertEquals(List.of("some.key"), propertyKeys("MappedValue a:1 b:2 some.key"));
        assertEquals(List.of("some.key"), propertyKeys("Reencode some.key"));
        assertEquals(List.of("key.a", "key.b"), propertyKeys("MultiTarget key.a key.b"));
    }

    @Test
    void aRowShorterThanAKindAndAKeyIsMalformed() {
        assertEquals("HARMONY_X: malformed translate row 'Direct'",
                assertThrows(IllegalArgumentException.class, () -> propertyKeys("Direct")).getMessage());
        assertThrows(IllegalArgumentException.class, () -> propertyKeys("  "));
    }

    private static List<String> propertyKeys(String translate) {
        return new HarmonyTranslateRow(translate).propertyKeys("HARMONY_X");
    }
}

package eu.domibus.core.property.tools;

import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.core.property.CorePropertyMetadataManagerImpl;
import eu.domibus.core.property.DomibusPropertyConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class HarmonyPublishedCatalogCheckTest {

    @Test
    void theCheckNamesExactlyTheFiveClasspathPatternsOfTheRuntimeBag() throws Exception {
        var provider = mock(DomibusConfigurationManagerSpi.class);
        var factory = new DomibusPropertyConfiguration().domibusProperties(provider, false);
        var resources = new ArrayList<Resource>();
        var resolver = new PathMatchingResourcePatternResolver();
        for (String pattern : HarmonyPublishedCatalogCheck.BAG_PATTERNS) {
            if (pattern.startsWith("classpath*:")) {
                resources.addAll(Arrays.asList(resolver.getResources(pattern)));
            } else {
                resources.add(new ClassPathResource(pattern));
            }
        }
        assertArrayEquals(resources.toArray(Resource[]::new),
                (Resource[]) ReflectionTestUtils.getField(factory, "locations"));
        assertEquals(5, HarmonyPublishedCatalogCheck.BAG_PATTERNS.size());
    }

    @Test
    void aKeyIsAdmittedByTheReflectedConstants() {
        // the key as the application registers it, camel case and the upstream "concurency" typo
        // included: a folded spelling is no key
        assertTrue(HarmonyPublishedCatalogCheck.isKnown(DomibusPropertyMetadataManagerSPI.DOMIBUS_DATASOURCE_URL, Map.of(), Set.of()));
        assertTrue(HarmonyPublishedCatalogCheck.isKnown(DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_BROKER_NAME, Map.of(), Set.of()));
        assertTrue(HarmonyPublishedCatalogCheck.isKnown(DomibusPropertyMetadataManagerSPI.DOMIBUS_DISPATCHER_CONCURENCY, Map.of(), Set.of()));
        assertFalse(HarmonyPublishedCatalogCheck.isKnown("activemq.brokername", Map.of(), Set.of()));
        assertFalse(HarmonyPublishedCatalogCheck.isKnown("DOMIBUS_DATASOURCE_URL", Map.of(), Set.of()));
    }

    @Test
    void aBagKeyAndAComposableChildAreAdmittedAndAnUnknownKeyIsNot() {
        // activeMQ.jmx.active exists only in the upstream templates, never as a constant, and the
        // mail transport children are declared through the composable registration the core makes
        Map<String, String> bag = Map.of("activeMQ.jmx.active", "false");
        Set<String> composableParents = HarmonyPublishedCatalogCheck.composableParents(
                new CorePropertyMetadataManagerImpl().getKnownProperties());

        assertTrue(composableParents.contains(DomibusPropertyMetadataManagerSPI.DOMIBUS_ALERT_MAIL));
        assertTrue(HarmonyPublishedCatalogCheck.isKnown("activeMQ.jmx.active", bag, composableParents));
        assertTrue(HarmonyPublishedCatalogCheck.isKnown("domibus.alert.mail.smtp.timeout", bag, composableParents));
        assertFalse(HarmonyPublishedCatalogCheck.isKnown("no.such.key", bag, composableParents));
        assertFalse(HarmonyPublishedCatalogCheck.isKnown(DomibusPropertyMetadataManagerSPI.DOMIBUS_ALERT_MAIL + "smtp.timeout",
                bag, composableParents));
        // a child is the parent, the separator and a nonempty suffix: the parent with a trailing
        // separator names no property
        assertFalse(HarmonyPublishedCatalogCheck.isKnown(DomibusPropertyMetadataManagerSPI.DOMIBUS_ALERT_MAIL + ".",
                bag, composableParents));
    }

    /**
     * A row that names one key twice claims it twice: the claims keep every occurrence, so the
     * repeat inside one row is found like a repeat across two rows.
     */
    @Test
    void aKeyARowNamesTwiceIsClaimedTwice() {
        Map<String, List<String>> claims = HarmonyPublishedCatalogCheck.claimsByKey(Map.of(
                "HARMONY_X", new HarmonyTranslateRow("MultiTarget key.a key.a"),
                "HARMONY_Y", new HarmonyTranslateRow("Direct key.b")));

        assertEquals(List.of("HARMONY_X", "HARMONY_X"), claims.get("key.a"));
        assertEquals(List.of("HARMONY_Y"), claims.get("key.b"));
    }
}

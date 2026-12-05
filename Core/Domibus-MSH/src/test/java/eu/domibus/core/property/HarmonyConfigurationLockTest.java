package eu.domibus.core.property;

import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.property.HarmonyPropertyLockedException.Reason;
import eu.domibus.core.property.env.HarmonyProvenance.Channel;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one decision the write funnel, the console presentation and the store coordinate writers
 * share: locked or not, the strongest reason, the real feed kept beside the permanent restriction,
 * the platform's resource named by its variable.
 */
class HarmonyConfigurationLockTest {

    private static final String PROPERTY = "domibus.cache.location";

    private static final Optional<String> NO_RESOURCE = Optional.empty();

    private static final Optional<String> CONNECTOR_KEYSTORE = Optional.of("HARMONY_TLS_KEYSTORE_PATH");

    @Test
    void nothingAboveTheStoreNoOwnershipAndNoResourceIsNoLock() {
        assertTrue(HarmonyConfigurationLock.resolve(Optional.empty(), false, NO_RESOURCE).isEmpty());
        assertTrue(HarmonyConfigurationLock.resolve(
                Optional.of(new Feed(Channel.DEFAULT, "HARMONY_POOL_MAX")), false, NO_RESOURCE).isEmpty());
    }

    @Test
    void aDeclarationAboveTheStoreLocksAndNamesItsVariable() {
        HarmonyConfigurationLock lock = HarmonyConfigurationLock.resolve(
                Optional.of(new Feed(Channel.OPERATOR, "HARMONY_UI_TITLE")), false, NO_RESOURCE).orElseThrow();

        assertEquals(Reason.DECLARED, lock.reason());
        assertEquals("OPERATOR", lock.lockedByChannel());
        assertEquals("HARMONY_UI_TITLE", lock.lockedByVariable());
        assertNull(lock.editRefusedReason());
    }

    @Test
    void aDeploymentOwnedPropertyLocksWithoutAnyFeedAndCarriesThePermanentRestriction() {
        HarmonyConfigurationLock lock = HarmonyConfigurationLock.resolve(Optional.empty(), true, NO_RESOURCE).orElseThrow();

        assertEquals(Reason.DEPLOYMENT_ONLY, lock.reason());
        assertNull(lock.lockedByChannel());
        assertNull(lock.lockedByVariable());
        assertEquals("DEPLOYMENT_ONLY", lock.editRefusedReason());
    }

    @Test
    void aDeploymentOwnedPropertyKeepsTheRealFeedBesideItsRestriction() {
        HarmonyConfigurationLock lock = HarmonyConfigurationLock.resolve(
                Optional.of(new Feed(Channel.OPERATOR, "HARMONY_CACHE_DIR")), true, NO_RESOURCE).orElseThrow();

        assertEquals(Reason.DEPLOYMENT_ONLY, lock.reason());
        assertEquals("OPERATOR", lock.lockedByChannel());
        assertEquals("HARMONY_CACHE_DIR", lock.lockedByVariable());
        assertEquals("DEPLOYMENT_ONLY", lock.editRefusedReason());
    }

    @Test
    void thePlatformsResourceLocksWithoutAnyFeedNamingThePathVariable() {
        HarmonyConfigurationLock lock = HarmonyConfigurationLock.resolve(Optional.empty(), false, CONNECTOR_KEYSTORE).orElseThrow();

        assertEquals(Reason.PLATFORM_RESOURCE, lock.reason());
        assertEquals("PLATFORM", lock.lockedByChannel());
        assertEquals("HARMONY_TLS_KEYSTORE_PATH", lock.lockedByVariable());
        assertNull(lock.editRefusedReason());
    }

    @Test
    void thePlatformsResourceOutranksAnOrdinaryDeclarationAndYieldsToTheStrongerReasons() {
        HarmonyConfigurationLock overDeclaration = HarmonyConfigurationLock.resolve(
                Optional.of(new Feed(Channel.RAW, "domibus_security_tls_private_password")), false, CONNECTOR_KEYSTORE).orElseThrow();
        assertEquals(Reason.PLATFORM_RESOURCE, overDeclaration.reason());
        assertEquals("PLATFORM", overDeclaration.lockedByChannel());
        assertEquals("HARMONY_TLS_KEYSTORE_PATH", overDeclaration.lockedByVariable());

        HarmonyConfigurationLock underOwnership = HarmonyConfigurationLock.resolve(
                Optional.empty(), true, CONNECTOR_KEYSTORE).orElseThrow();
        assertEquals(Reason.DEPLOYMENT_ONLY, underOwnership.reason());
    }

    @Test
    void theRefusalCarriesEveryFieldOfTheLock() {
        HarmonyConfigurationLock lock = HarmonyConfigurationLock.resolve(
                Optional.of(new Feed(Channel.RAW, "domibus.cache.location")), true, NO_RESOURCE).orElseThrow();

        HarmonyPropertyLockedException refusal = lock.refusal(PROPERTY);

        assertEquals(PROPERTY, refusal.getPropertyName());
        assertEquals(Reason.DEPLOYMENT_ONLY, refusal.getReason());
        assertEquals("RAW", refusal.getLockedByChannel());
        assertEquals("domibus.cache.location", refusal.getLockedByVariable());
        assertEquals("DEPLOYMENT_ONLY", refusal.getEditRefusedReason());
    }

    @Test
    void thePlatformsRefusalNamesTheResourceInItsMessage() {
        HarmonyPropertyLockedException refusal = HarmonyConfigurationLock.resolve(Optional.empty(), false, CONNECTOR_KEYSTORE)
                .orElseThrow().refusal("domibus.security.tls.private.password");

        assertEquals(Reason.PLATFORM_RESOURCE, refusal.getReason());
        assertTrue(refusal.getMessage().contains("is governed by the platform through the connector store at [HARMONY_TLS_KEYSTORE_PATH]"));
    }
}

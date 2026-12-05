package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.property.HarmonyPropertyLockedException.Reason;
import eu.domibus.core.certificate.HarmonyTlsResourceAuthority;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyProvenance.Channel;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CACHE_LOCATION;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HarmonyConfigurationLockResolverTest {

    private static final String PROPERTY = "domibus.property.name";
    private static final String SCOPE = "blue";
    private final Domain domain = new Domain(SCOPE, "Blue");

    @Mock
    HarmonyPropertyScope harmonyPropertyScope;
    @Mock
    HarmonyProvenance harmonyProvenance;
    @Mock
    HarmonyTlsResourceAuthority harmonyTlsResourceAuthority;
    @InjectMocks
    HarmonyConfigurationLockResolver resolver;

    @BeforeEach
    void scopeOfTheOperation() {
        when(harmonyPropertyScope.effectiveScope(eq(domain), anyString())).thenReturn(SCOPE);
    }

    @Test
    void theOperationDomainDeterminesTheScopeOfEveryInput() {
        resolver.resolve(domain, PROPERTY);

        InOrder inputs = inOrder(harmonyPropertyScope, harmonyProvenance, harmonyTlsResourceAuthority);
        inputs.verify(harmonyPropertyScope).effectiveScope(domain, PROPERTY);
        inputs.verify(harmonyProvenance).governingFeed(SCOPE, PROPERTY);
        inputs.verify(harmonyTlsResourceAuthority).platformResourceOf(SCOPE, PROPERTY);
    }

    @Test
    void aGoverningFeedRefusesWithItsPropertyChannelAndVariable() {
        for (Feed feed : new Feed[]{new Feed(Channel.OPERATOR, "HARMONY_PROPERTY_NAME"),
                new Feed(Channel.RAW, "DOMIBUS_PROPERTY_NAME")}) {
            when(harmonyProvenance.governingFeed(SCOPE, PROPERTY)).thenReturn(Optional.of(feed));

            HarmonyPropertyLockedException refusal = assertThrows(HarmonyPropertyLockedException.class,
                    () -> resolver.refuseWhenLocked(domain, PROPERTY));

            assertEquals(PROPERTY, refusal.getPropertyName());
            assertEquals(feed.channel().name(), refusal.getLockedByChannel());
            assertEquals(feed.variableName(), refusal.getLockedByVariable());
        }
    }

    @Test
    void aDeploymentOwnedPropertyRefusesWithoutAFeed() {
        HarmonyPropertyLockedException refusal = assertThrows(HarmonyPropertyLockedException.class,
                () -> resolver.refuseWhenLocked(domain, DOMIBUS_CACHE_LOCATION));

        assertEquals(Reason.DEPLOYMENT_ONLY, refusal.getReason());
        assertEquals("DEPLOYMENT_ONLY", refusal.getEditRefusedReason());
        assertNull(refusal.getLockedByChannel());
        assertNull(refusal.getLockedByVariable());
    }

    @Test
    void aDefaultFeedDoesNotLockTheProperty() {
        when(harmonyProvenance.governingFeed(SCOPE, PROPERTY)).thenReturn(
                Optional.of(new Feed(Channel.DEFAULT, "HARMONY_MESSAGE_ID_PATTERN")));

        assertDoesNotThrow(() -> resolver.refuseWhenLocked(domain, PROPERTY));
    }
}

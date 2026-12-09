package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.core.certificate.HarmonyTlsResourceAuthority;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.store.HarmonyStoreExclusions;
import org.springframework.stereotype.Service;

import java.util.Optional;

/** Assembles the configuration lock in the domain of the operation or presentation. */
@Service
public final class HarmonyConfigurationLockResolver {

    private final HarmonyPropertyScope harmonyPropertyScope;
    private final HarmonyProvenance harmonyProvenance;
    private final HarmonyTlsResourceAuthority harmonyTlsResourceAuthority;

    public HarmonyConfigurationLockResolver(HarmonyPropertyScope harmonyPropertyScope,
                                            HarmonyProvenance harmonyProvenance,
                                            HarmonyTlsResourceAuthority harmonyTlsResourceAuthority) {
        this.harmonyPropertyScope = harmonyPropertyScope;
        this.harmonyProvenance = harmonyProvenance;
        this.harmonyTlsResourceAuthority = harmonyTlsResourceAuthority;
    }

    public Optional<HarmonyConfigurationLock> resolve(Domain operationDomain, String propertyName) {
        String scope = harmonyPropertyScope.effectiveScope(operationDomain, propertyName);
        return HarmonyConfigurationLock.resolve(harmonyProvenance.governingFeed(scope, propertyName),
                HarmonyStoreExclusions.excludes(propertyName),
                harmonyTlsResourceAuthority.platformResourceOf(scope, propertyName));
    }

    /** Refuses before the caller changes any state when the resolved configuration is locked. */
    public void refuseWhenLocked(Domain operationDomain, String propertyName) {
        resolve(operationDomain, propertyName).ifPresent(lock -> {
            throw lock.refusal(propertyName);
        });
    }
}

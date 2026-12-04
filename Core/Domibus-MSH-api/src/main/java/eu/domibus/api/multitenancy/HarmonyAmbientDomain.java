package eu.domibus.api.multitenancy;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;

import java.util.function.Supplier;

/** Restores the raw ambient domain, since the safe provider getter can fabricate a default. */
public final class HarmonyAmbientDomain {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyAmbientDomain.class);

    private HarmonyAmbientDomain() {
    }

    public static <T> T call(DomainContextProvider domainContextProvider, Supplier<T> operation) {
        String ambientDomainCode = LOG.getMDC(DomibusLogger.MDC_DOMAIN);
        try {
            return operation.get();
        } finally {
            if (StringUtils.isBlank(ambientDomainCode)) {
                domainContextProvider.clearCurrentDomain();
            } else {
                domainContextProvider.setCurrentDomain(ambientDomainCode);
            }
        }
    }
}

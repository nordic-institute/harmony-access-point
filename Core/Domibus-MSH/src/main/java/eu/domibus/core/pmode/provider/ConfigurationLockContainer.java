package eu.domibus.core.pmode.provider;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * @author Gabriel Maier
 * @since 5.1
 */
public class ConfigurationLockContainer {
    private static DomibusLogger LOG = DomibusLoggerFactory.getLogger(ConfigurationLockContainer.class);
    private static final ConcurrentMap<String, Object> domainSpecificConfigurationLock = new ConcurrentHashMap<>();

    //Don't access directly, use getter instead
    private volatile Configuration configuration;

    protected Domain domain;

    private final Object configurationLock;

    private CachingPModeProvider cachingPModeProvider;
    private ConfigurationLockContainer(Domain domain, CachingPModeProvider cachingPModeProvider) {
        this.domain = domain;
        this.configurationLock = getForDomain(domain);
        this.cachingPModeProvider = cachingPModeProvider;
    }

    public static Object getForDomain(Domain domain) {
        String key;
        if (domain == null || StringUtils.isBlank(domain.getCode())) {
            key = "default";
        } else {
            key = domain.getCode();
        }
        if (!domainSpecificConfigurationLock.containsKey(key)) {
            domainSpecificConfigurationLock.putIfAbsent(key, new Object());
        }
        Object lock = domainSpecificConfigurationLock.get(key);
        LOG.debug("Lock for domain [{}] is [{}]", key, lock);
        return lock;
    }

    @Transactional
    public Configuration getConfiguration() {
        if (this.configuration == null) {
            synchronized (configurationLock) {
                if (this.configuration == null) {
                    cachingPModeProvider.init();
                }
            }
        }
        return this.configuration;
    }
}

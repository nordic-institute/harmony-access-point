package eu.domibus.core.multitenancy.dao;


import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpiException;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.property.DomibusConfigurationServiceUtil;
import eu.domibus.core.property.PropertyProviderHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMAIN_TITLE;
import static eu.domibus.core.property.DomibusPropertyProviderImpl.DOMAIN_TITLE_MAX_LENGTH;


/**
 * @author Cosmin Baciu
 * @since 4.0
 */
@Component
public class DomainDaoImpl implements DomainDao {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomainDaoImpl.class);

    protected static final String DOMAIN_NAME_REGEX = "^[a-z0-9_]*$";

    protected final PropertyProviderHelper propertyProviderHelper;
    protected ConfigurableEnvironment configurableEnvironment;

    public DomainDaoImpl(PropertyProviderHelper propertyProviderHelper, ConfigurableEnvironment configurableEnvironment) {
        this.propertyProviderHelper = propertyProviderHelper;
        this.configurableEnvironment = configurableEnvironment;
    }

    @Override
    public List<Domain> findAll() {
        LOG.trace("Finding all domains");

        List<Domain> result = new ArrayList<>();
        if (!propertyProviderHelper.isMultiTenantAware()) {
            LOG.trace("Domibus is running in non multitenant mode, adding only the default domain");
            result.add(DomainService.DEFAULT_DOMAIN);
            return result;
        }

        List<String> domainCodes = findAllDomainCodes();
        if (domainCodes == null) {
            return result;
        }

        List<Domain> domains = new ArrayList<>();
        for (String domainCode : domainCodes) {
            checkValidDomain(domains, domainCode);

            Domain domain = new Domain();
            domain.setCode(domainCode.toLowerCase());
            domain.setName(getDomainTitle(domain));
            domains.add(domain);

            LOG.trace("Domain name is valid. Added domain [{}]", domain);
        }
        if (domains.stream().noneMatch(domain -> DomainService.DEFAULT_DOMAIN.equals(domain))) {
            LOG.warn("Default domain is normally present in the configuration.");
        }

        domains.sort(Comparator.comparing(Domain::getName, String.CASE_INSENSITIVE_ORDER));
        result.addAll(domains);

        LOG.trace("Found the following domains [{}]", result);

        return result;
    }

    @Override
    public void refreshDomain(Domain domain) {
        domain.setName(getDomainTitle(domain));
    }

    protected String getDomainTitle(Domain domain) {
        String propertyKey = DOMAIN_TITLE;
        if (propertyProviderHelper.isMultiTenantAware()) {
            propertyKey = propertyProviderHelper.getPropertyKeyForDomain(domain, DOMAIN_TITLE);
        }

        LOG.debug("Getting the domain title for domain [{}] using property key [{}]", domain.getCode(), propertyKey);
        String domainTitle = configurableEnvironment.getProperty(propertyKey);
        if (StringUtils.isEmpty(domainTitle)) {
            domainTitle = domain.getCode();
        }
        if ((StringUtils.length(domainTitle) > DOMAIN_TITLE_MAX_LENGTH)) {
            LOG.warn("Cannot change domain title to [{}] because it is greater than the maximum allowed length [{}].", domainTitle, DOMAIN_TITLE_MAX_LENGTH);
            return StringUtils.left(domainTitle, 50);
        }
        return domainTitle;
    }

    protected List<String> findAllDomainCodes() {
        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();
        return domibusConfigurationProvider.getDomains();
    }

    protected void checkValidDomain(List<Domain> domains, String domainCode) {
        if (Character.isDigit(domainCode.charAt(0))) {
            LOG.error("Domain name [{}] should not start with a number. It should start with a letter and contain only lower case letters, numbers and underscore.", domainCode);
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Domain name should not start with a number. Invalid domain name:" + domainCode);
        }

        if (domains.stream().anyMatch(d -> d.getCode().equals(domainCode))) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Found duplicate domain name :" + domainCode);
        }

        if (!domainCode.matches(DOMAIN_NAME_REGEX)) {
            LOG.error("Domain name [{}] is not valid. It should start with a letter and contain only lower case letters, numbers and underscore.", domainCode);
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Forbidden characters like capital letters or special characters, except underscore found in domain name. Invalid domain name:" + domainCode);
        }

        checkConfigFile(domainCode);
    }

    protected void checkConfigFile(String domainCode) {
        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();

        Domain domain = new Domain(domainCode, domainCode);
        final boolean isSingleTenantAware = !propertyProviderHelper.isMultiTenantAware();
        final String domainConfigurationFileName = DomibusConfigurationServiceUtil.getConfigurationFileName(domain, isSingleTenantAware);

        try {
            //this method will throw an exception in case the domain configuration file does not exists
            LOG.warn("LEAK fixed");
            DomibusResource resource = domibusConfigurationProvider.getResource(domainConfigurationFileName, domainConfigurationFileName);
            resource.close();
        } catch (DomibusConfigurationManagerSpiException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, String.format("The domain [%s] does not have a properties file defined.", domainCode), e);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, String.format("Could not close input stream for Domibus resource [%s].", domainConfigurationFileName), e);
        }
    }
}


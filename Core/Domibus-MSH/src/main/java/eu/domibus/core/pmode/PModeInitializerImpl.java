package eu.domibus.core.pmode;

import eu.domibus.api.pmode.PModeInitializer;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.IOUtils;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
@Service
public class PModeInitializerImpl implements PModeInitializer {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(PModeInitializerImpl.class);

    private final PModeProvider pModeProvider;
    private DomibusConfigurationService domibusConfigurationService;
    private AuthUtils authUtils;

    public PModeInitializerImpl(PModeProvider pModeProvider,
                                DomibusConfigurationService domibusConfigurationService,
                                AuthUtils authUtils) {
        this.pModeProvider = pModeProvider;
        this.domibusConfigurationService = domibusConfigurationService;
        this.authUtils = authUtils;
    }

    @Override
    public void initializePModeIfNotPresent() {
        if (domibusConfigurationService.isMultiTenantAware()) {
            LOG.debug("Skipping default PMode upload in multi-tenancy mode: only single tenancy mode is supported");
            return;
        }

        if (pModeProvider.isConfigurationLoaded()) {
            LOG.info("No need to upload default PMode: PMode is already uploaded");
            return;
        }

        try (InputStream defaultPmodeStream = getClass().getClassLoader().getResourceAsStream("pmode/default/domibus-default-pmode-blue.xml")) {
            if (defaultPmodeStream == null) {
                LOG.error("Could not load default PMode blue.xml");
                return;
            }
            final byte[] pmodeByteArray = IOUtils.toByteArray(defaultPmodeStream);

            LOG.info("Uploading default PMode");
            authUtils.runWithDomibusSecurityContext(() -> pModeProvider.updatePModes(pmodeByteArray, "default Pmode"), AuthRole.ROLE_AP_ADMIN, true);
        } catch (IOException e) {
            LOG.error("Could not load default PMode blue.xml", e);
        }
    }
}

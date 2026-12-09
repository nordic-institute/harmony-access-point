package eu.domibus.core.pmode;

import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.pmode.PModeInitializer;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.api.server.ServerInfoService;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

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
    protected ServerInfoService serverInfoService;

    public PModeInitializerImpl(PModeProvider pModeProvider,
                                DomibusConfigurationService domibusConfigurationService,
                                AuthUtils authUtils,
                                ServerInfoService serverInfoService) {
        this.pModeProvider = pModeProvider;
        this.domibusConfigurationService = domibusConfigurationService;
        this.authUtils = authUtils;
        this.serverInfoService = serverInfoService;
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

        int serverPort;
        try {
            serverPort = serverInfoService.getServerPort();
        } catch (DomibusCoreException e) {
            LOG.error("Could not get server port, default PMode will not be initialized", e);
            return;
        }

        try (InputStream defaultPmodeStream = getClass().getClassLoader().getResourceAsStream("pmode/default/domibus-default-pmode-blue.xml")) {
            if (defaultPmodeStream == null) {
                LOG.error("Could not load default PMode blue.xml");
                return;
            }

            String pmodeContent = IOUtils.toString(defaultPmodeStream, StandardCharsets.UTF_8);
            LOG.debug("Replacing server port with: [{}]", serverPort);
            pmodeContent = Strings.CS.replace(pmodeContent, "_serverPort_", serverPort + "");

            final byte[] pmodeByteArray = pmodeContent.getBytes(StandardCharsets.UTF_8);

            LOG.info("Uploading default PMode");
            authUtils.runWithDomibusSecurityContext(() -> pModeProvider.updatePModes(pmodeByteArray, "default Pmode"), AuthRole.ROLE_AP_ADMIN, true);
        } catch (IOException e) {
            LOG.error("Could not load default PMode blue.xml", e);
        }
    }
}

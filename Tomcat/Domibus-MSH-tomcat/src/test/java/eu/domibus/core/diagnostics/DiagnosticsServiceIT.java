package eu.domibus.core.diagnostics;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.diagnostics.AlertsCounts;
import eu.domibus.api.diagnostics.DiagnosticsService;
import eu.domibus.api.diagnostics.MessagesByStatusCounts;
import eu.domibus.api.diagnostics.VersionInfo;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * @author Breaz Ionut
 * @since 5.1.9
 */
public class DiagnosticsServiceIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DiagnosticsServiceIT.class);

    @Autowired
    private DiagnosticsService diagnosticsService;

    @Test
    public void testGetVersionInfo() {
        // Get version information
        VersionInfo versionInfo = diagnosticsService.getVersionInfo();

        // Verify the result is not null and contains expected data
        Assertions.assertNotNull(versionInfo, "Version info should not be null");
        Assertions.assertNotNull(versionInfo.getArtifactName(), "Artifact name should not be null");
        Assertions.assertNotNull(versionInfo.getArtifactVersion(), "Artifact version should not be null");

        LOG.info("Version info: {}", versionInfo);
    }

    @Test
    public void testGetAlertsCounts() {
        // Get alerts counts
        AlertsCounts alertsCounts = diagnosticsService.getAlertsCounts();

        // Verify the result is not null
        Assertions.assertNotNull(alertsCounts, "Alerts counts should not be null");

        LOG.info("Alerts counts: {}", alertsCounts);
    }

    @Test
    public void testGetMessagesByStatusCounts() {
        // Get messages by status counts
        MessagesByStatusCounts messagesByStatusCounts = diagnosticsService.getMessagesByStatusCounts();

        // Verify the result is not null
        Assertions.assertNotNull(messagesByStatusCounts, "Messages by status counts should not be null");

        LOG.info("Messages by status counts: {}", messagesByStatusCounts);
    }
}

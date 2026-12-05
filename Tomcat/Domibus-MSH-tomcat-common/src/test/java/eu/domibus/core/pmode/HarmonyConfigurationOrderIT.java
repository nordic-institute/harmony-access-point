package eu.domibus.core.pmode;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.pmode.PModeArchiveInfo;
import eu.domibus.common.model.configuration.ConfigurationRaw;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Transactional
public class HarmonyConfigurationOrderIT extends AbstractTomcatTestIT {

    private static final String SHARED_TIMESTAMP_LAST = "Shared timestamp, saved last";
    private static final String SHARED_DATE_LAST = "Shared date, saved last";

    @Autowired
    private ConfigurationRawDAO configurationRawDAO;

    @Autowired
    private ConfigurationRawTestService configurationRawTestService;

    @Test
    public void theLastSavedWinsWhenTwoConfigurationsShareOneTimestamp() {
        Date sharedMoment = new Date();
        configurationRawDAO.update(unsavedConfiguration("Shared timestamp, saved first", sharedMoment));
        configurationRawDAO.update(unsavedConfiguration(SHARED_TIMESTAMP_LAST, sharedMoment));

        ConfigurationRaw currentRawConfiguration = configurationRawDAO.getCurrentRawConfiguration();

        assertEquals(SHARED_TIMESTAMP_LAST, currentRawConfiguration.getDescription());
    }

    @Test
    public void theArchiveOpensOnTheConfigurationTheBackendCallsCurrent() {
        Date sharedDate = new Date();
        configurationRawTestService.createConfigurationRawAudited(unsavedConfiguration("Shared date, saved first", sharedDate));
        configurationRawTestService.createConfigurationRawAudited(unsavedConfiguration(SHARED_DATE_LAST, sharedDate));

        List<PModeArchiveInfo> archive = configurationRawDAO.getDetailedConfigurationRaw();
        ConfigurationRaw current = configurationRawDAO.getCurrentRawConfiguration();

        assertEquals(SHARED_DATE_LAST, archive.get(0).getDescription());
        assertEquals(current.getEntityId(), archive.get(0).getId());
    }

    private ConfigurationRaw unsavedConfiguration(String description, Date configurationDate) {
        ConfigurationRaw configuration = new ConfigurationRaw();
        configuration.setDescription(description);
        configuration.setConfigurationDate(configurationDate);
        return configuration;
    }
}

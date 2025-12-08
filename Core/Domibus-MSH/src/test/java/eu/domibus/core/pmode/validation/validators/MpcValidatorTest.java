package eu.domibus.core.pmode.validation.validators;

import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.model.configuration.Configuration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author François GAUTIER
 * @since 5.2
 */
public class MpcValidatorTest extends AbstractValidatorTest {

    private final MpcValidator validator = new MpcValidator();

    @Test
    public void validate() throws Exception {
        Configuration configuration = newConfiguration("TestConfiguration.json");
        final List<ValidationIssue> results = validator.validate(configuration);
        assertEquals(1, results.size());
        assertEquals("MPC [mpcPushStandard] Deprecated Pmode configuration: 'retention_sent' is used for both success and failure cases. Replaced by the use of 'retention_sent_success' and 'retention_sent_failure'.", results.get(0).getMessage());
    }
}

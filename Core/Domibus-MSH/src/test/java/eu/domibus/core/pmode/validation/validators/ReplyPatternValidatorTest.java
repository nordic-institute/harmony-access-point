package eu.domibus.core.pmode.validation.validators;

import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.ReplyPattern;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Arun
 * @since 5.2
 */
class ReplyPatternValidatorTest  extends AbstractValidatorTest  {

    private ReplyPatternValidator validator = new ReplyPatternValidator();

    @Test
    void validate() throws IOException {
        Configuration configuration = newConfiguration("TestConfiguration.json");
        final List<ValidationIssue> results = validator.validate(configuration);
        assertEquals(0, results.size());
    }

    @Test
    void validateIncorrectReplyPattern() throws IOException {
        Configuration configuration = newConfiguration("TestConfiguration.json");
        configuration.getBusinessProcesses().getAs4Reliability().forEach(reliability -> reliability.setReplyPattern(ReplyPattern.CALLBACK));
        final List<ValidationIssue> results = validator.validate(configuration);
        assertEquals(1, results.size());
        assertEquals(
                "Reply pattern [CALLBACK] is not supported. Only replypattern=response is supported.",
                results.get(0).getMessage());
    }

}
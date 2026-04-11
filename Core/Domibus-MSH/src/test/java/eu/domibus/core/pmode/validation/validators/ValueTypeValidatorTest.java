package eu.domibus.core.pmode.validation.validators;

import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.Service;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.core.IsNot.not;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author idragusa
 * @since 3.3
 */
public class ValueTypeValidatorTest extends AbstractValidatorTest {

    private ValueTypeValidator validator = new ValueTypeValidator();

    @Test
    public void validate() throws Exception {
        Configuration configuration = newConfiguration("ValueTypeConfiguration.json");
        final List<ValidationIssue> results = validator.validate(configuration);
        assertTrue(results.size() == 4);
        assertTrue(results.stream().anyMatch(el -> el.getMessage().equals("PartyIdType is empty and the partyId is not an URI for red_gw")));
        assertTrue(results.stream().anyMatch(el -> el.getMessage().equals("Service type is empty and the service value is not an URI for testService1")));
        assertTrue(results.stream().anyMatch(el -> el.getMessage().equals("Agreement type is empty and the agreement value is not an URI for agreement2")));
        assertTrue(results.stream().anyMatch(el -> el.getMessage().equals("Agreement type is empty and the agreement value is not an URI for agreement1")));
    }

    @Test
    public void testValidateServiceWithValidValue() {
        Service service = new Service();
        service.setValue("bdx:noprocess*");
        List<ValidationIssue> issues = validator.validateService(service, Set.of(service));
        assertThat(issues, empty());
    }

    @Test
    public void testValidateServiceWithInvalidValue() {
        Service service = new Service();
        service.setValue("bdx:nopro*cess");
        List<ValidationIssue> issues = validator.validateService(service, Set.of(service));
        assertThat(issues, not(empty()));
    }

}

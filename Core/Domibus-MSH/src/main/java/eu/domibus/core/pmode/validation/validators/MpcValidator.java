package eu.domibus.core.pmode.validation.validators;

import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.core.pmode.provider.RetentionPModeHelper;
import eu.domibus.core.pmode.validation.PModeValidator;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author François Gautier
 * @since 5.2
 */
@Component
@Order(14)
public class MpcValidator implements PModeValidator {

    @Override
    public List<ValidationIssue> validate(Configuration configuration) {
        List<String> mpcDeprecated = new ArrayList<>();
        configuration.getMpcs().forEach(mpc -> {
            if (RetentionPModeHelper.isDeprecatedConfigEnabled(mpc.getRetentionSentFailure(), mpc.getRetentionSentSuccess())) {
                mpcDeprecated.add(mpc.getName());
            }
        });

        if(mpcDeprecated.isEmpty()) {
            return Collections.emptyList();
        }
        return List.of(getValidationIssue(mpcDeprecated));
    }

    private static ValidationIssue getValidationIssue(List<String> mpcNames) {
        return new ValidationIssue("MPC " + mpcNames + " Deprecated Pmode configuration: 'retention_sent' is used for both success and failure cases. Replaced by the use of 'retention_sent_success' and 'retention_sent_failure'.", ValidationIssue.Level.WARNING);
    }
}

package eu.domibus.core.pmode.validation.validators;

import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.pmode.validation.PModeValidationHelper;
import eu.domibus.core.pmode.validation.PModeValidator;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_SIGNATURE_ENABLED;

/**
 * @author Ion Perpegel
 * @since 5.2
 * <p>
 * Non repudiation only works if signatures are enabled.
 * <p>
 * A warning is created in case the non repudiation flag is set to true while signatures are disabled.
 * <p>
 */
@Component
@Order(12)
public class NonRepudiationValidator implements PModeValidator {


    private final PModeValidationHelper pModeValidationHelper;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    public NonRepudiationValidator(PModeValidationHelper pModeValidationHelper, DomibusPropertyProvider domibusPropertyProvider) {
        this.pModeValidationHelper = pModeValidationHelper;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @Override
    public List<ValidationIssue> validate(Configuration configuration) {
        List<ValidationIssue> issues = new ArrayList<>();
        boolean signaturesEnabled = BooleanUtils.isNotFalse(domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_SIGNATURE_ENABLED));
        if (signaturesEnabled) {
            return issues;
        }
        final Set<LegConfiguration> nonRepudiationLegs = new HashSet<>();
        configuration.getBusinessProcesses().getProcesses().forEach(process -> {
            nonRepudiationLegs.addAll(process.getLegs().stream()
                    .filter(leg -> leg.getReliability() != null && leg.getReliability().isNonRepudiation())
                    .collect(Collectors.toSet()));
        });
        if (!nonRepudiationLegs.isEmpty()) {
            issues.add(createWarning(nonRepudiationLegs));
        }

        return Collections.unmodifiableList(issues);
    }

    protected ValidationIssue createWarning(Collection<LegConfiguration> legs) {
        String legNames = legs.stream()
                .map(LegConfiguration::getName)
                .collect(Collectors.joining(", "));

        String message = String.format("Non Repudiation is enabled for legs [%s] but signatures are disabled", legNames);
        return new ValidationIssue(message, ValidationIssue.Level.WARNING);
    }
}

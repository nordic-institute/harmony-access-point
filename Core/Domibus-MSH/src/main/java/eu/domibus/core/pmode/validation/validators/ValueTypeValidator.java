package eu.domibus.core.pmode.validation.validators;

import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.model.configuration.*;
import eu.domibus.core.pmode.LongestMatchWithWildcard;
import eu.domibus.core.pmode.validation.PModeValidator;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static eu.domibus.core.pmode.LongestMatchWithWildcard.WILDCARD_CHAR;
import static eu.domibus.core.pmode.LongestMatchWithWildcard.matchesPrefixIgnoreCase;

/**
 * @author idragusa
 * @since 3.3
 *
 * The ebMS3 standard specifies that if @type is missing the value must be an URI.
 * This involves the elements PartyId, Service and AgreementRef.
 * After consultations between eSens and the vendors the decision is to accept
 * the type anyURI (and not require an absolute URI which is too restrictive)
 */
@Component
@Order(7)
public class ValueTypeValidator  implements PModeValidator {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ValueTypeValidator.class);

    @Override
    public List<ValidationIssue> validate(Configuration configuration) {

        List<ValidationIssue> issues = new ArrayList<>();

        final BusinessProcesses businessProcesses = configuration.getBusinessProcesses();

        for (Party party : businessProcesses.getParties()) {
            issues.addAll(validateIdentifiers(party));
        }

        Set<Service> allServices = Collections.unmodifiableSet(businessProcesses.getServices());
        for (Service service : businessProcesses.getServices()) {
            issues.addAll(validateService(service, allServices));
        }

        for (Agreement agreement : businessProcesses.getAgreements()) {
            issues.addAll(validateAgreement(agreement));
        }

        if (businessProcesses.getActions() != null) {
            Set<Action> allActions = Collections.unmodifiableSet(businessProcesses.getActions());
            for (Action action : businessProcesses.getActions()) {
                issues.addAll(validateAction(action, allActions));
            }
        }

        return Collections.unmodifiableList(issues);
    }

    protected List<ValidationIssue> validateIdentifiers(Party party) {
        List<ValidationIssue> issues = new ArrayList<>();
        if(party == null){
            return issues;
        }

        for (Identifier identifier : party.getIdentifiers()) {
            if (identifier.getPartyIdType() == null ||
                    (identifier.getPartyIdType() != null && StringUtils.isEmpty(identifier.getPartyIdType().getValue()))) {
                try {
                    URI.create(identifier.getPartyId());
                } catch (IllegalArgumentException exc) {
                    String msg = "PartyIdType is empty and the partyId is not an URI for " + party.getName();
                    issues.add(new ValidationIssue(msg, ValidationIssue.Level.WARNING));
                    LOG.debug(msg);
                }
            }
        }
        return Collections.unmodifiableList(issues);
    }

    protected List<ValidationIssue> validateService(Service service, Set<Service> allServices) {
        List<ValidationIssue> issues = new ArrayList<>();
        String value = service.getValue();
        if (!StringUtils.hasLength(service.getServiceType())) {
            try {
                URI.create(value);
            } catch (IllegalArgumentException exc) {
                String msg = "Service type is empty and the service value is not an URI for " + service.getName();
                issues.add(new ValidationIssue(msg, ValidationIssue.Level.WARNING));
                LOG.debug(msg);
            }
        }

        Set<String> otherServiceValues = allServices.stream()
                .filter(otherService -> !otherService.equals(service))
                .map(Service::getValue)
                .collect(Collectors.toSet());
        validateWildcardValue(value, issues, "service", "value", service.getName(), otherServiceValues);
        return Collections.unmodifiableList(issues);
    }

    /**
     * @param value not-null string that might contain a wildcard
     * @param issues list of issues found
     * @param xmlElementName the name of the xml element being validated to be used in the error messages
     * @param xmlAttributeName the name of the xml attribute being validated to be used in the error messages
     * @param xmlElementIdentifier the value that identifies the xml element being validated to be used in the error messages
     * @param otherValues the values of xml attribute of the other sibling xml elements
     */
    private static void validateWildcardValue(String value, List<ValidationIssue> issues, String xmlElementName, String xmlAttributeName, String xmlElementIdentifier, Set<String> otherValues) {
        int wildcardPosition = value.indexOf(WILDCARD_CHAR);
        boolean hasWildcard = wildcardPosition > -1;
        if (hasWildcard) {
            if (wildcardPosition < (value.length() - 1)) {
                String msg = String.format("%s %s contains a wildcard that is not last character for %s",
                        StringUtils.capitalize(xmlElementName), xmlAttributeName.toLowerCase(), xmlElementIdentifier);
                issues.add(new ValidationIssue(msg, ValidationIssue.Level.ERROR));
                LOG.debug(msg);
            }
            Optional<String> otherValueThatCanMatchTheSameString = otherValues.stream()
                    .filter(otherValue -> matchesPrefixIgnoreCase(otherValue, value))
                    .findFirst();
            if (otherValueThatCanMatchTheSameString.isPresent()) {
                String msg = String.format("For %s the %s %s is a substring of another %s %s so they both can match an incoming user message. " +
                                "Please check in the documentation the PMode section for details about this behavior",
                        xmlElementIdentifier, xmlElementName, xmlAttributeName.toLowerCase(), xmlElementName, xmlAttributeName.toLowerCase());
                issues.add(new ValidationIssue(msg, ValidationIssue.Level.WARNING));
                LOG.debug(msg);
            }
        }
    }

    private Collection<ValidationIssue> validateAction(Action action, Set<Action> allActions) {
        List<ValidationIssue> issues = new ArrayList<>();
        Set<String> otherActionValues = allActions.stream()
                .filter(otherAction -> !otherAction.equals(action))
                .map(Action::getValue)
                .collect(Collectors.toSet());
        validateWildcardValue(action.getValue(), issues, "action", "value", action.getName(), otherActionValues);
        return issues;
    }

    protected List<ValidationIssue> validateAgreement(Agreement agreement) {
        List<ValidationIssue> issues = new ArrayList<>();
        if (StringUtils.isEmpty(agreement.getType())) {
            try {
                URI.create(agreement.getValue());
            } catch (IllegalArgumentException exc) {
                String msg = "Agreement type is empty and the agreement value is not an URI for " + agreement.getName();
                issues.add(new ValidationIssue(msg, ValidationIssue.Level.WARNING));
                LOG.debug(msg);
            }
        }
        return Collections.unmodifiableList(issues);
    }
}

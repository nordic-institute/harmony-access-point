package eu.domibus.core.pmode.validation.validators;

import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.model.configuration.Attachment;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.Payload;
import eu.domibus.common.model.configuration.PayloadProfile;
import eu.domibus.core.pmode.validation.PModeValidationHelper;
import eu.domibus.core.pmode.validation.PModeValidator;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static eu.domibus.common.model.configuration.Payload.REGEX_MARKER;
import static org.apache.commons.lang3.StringUtils.equalsIgnoreCase;

/**
 * Validator for Payload Profiles section of PMode
 *
 * @author Catalin Enache
 * @since 4.2
 */
@Component
@Order(8)
public class PayloadProfilesValidator implements PModeValidator {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PayloadProfilesValidator.class);

    final PModeValidationHelper pModeValidationHelper;

    public PayloadProfilesValidator(PModeValidationHelper pModeValidationHelper) {
        this.pModeValidationHelper = pModeValidationHelper;
    }

    @Override
    public List<ValidationIssue> validate(Configuration pMode) {
        List<ValidationIssue> issues = new ArrayList<>();

        Set<PayloadProfile> payloadProfiles = pMode.getBusinessProcesses().getPayloadProfiles();
        Set<Payload> validPayloads = pMode.getBusinessProcesses().getPayloads();
        if (payloadProfiles != null) {
            payloadProfiles.forEach(
                    payloadProfile -> issues.addAll(validatePayloadProfile(payloadProfile, validPayloads)));
        }
        return issues;
    }

    protected List<ValidationIssue> validatePayloadProfile(PayloadProfile payloadProfile, Set<Payload> validPayloads) {
        List<ValidationIssue> issues = new ArrayList<>();
        List<Attachment> attachmentList = pModeValidationHelper.getAttributeValue(payloadProfile, "attachment", List.class);

        List<Payload> selectedPayload = new ArrayList<>();
        // attachments should correspond to existing payloads
        if (!CollectionUtils.isEmpty(attachmentList)) {
            attachmentList
                    .forEach(attachment -> validPayloads
                            .stream()
                            .filter(payload -> equalsIgnoreCase(payload.getName(), attachment.getName()))
                            .findAny()
                            .ifPresentOrElse(
                                    selectedPayload::add,
                                    () -> issues.add(pModeValidationHelper.createValidationIssue("Attachment [%s] of payload profile [%s] not found among the defined payloads [%s]", attachment.getName(), payloadProfile.getName(), "" + validPayloads))));
            issues.addAll(validateSelectedPayload(payloadProfile, selectedPayload));
        }

        Long maxSize = payloadProfile.getMaxSize();
        if (maxSize == null || maxSize < 0) {
            LOG.debug("No validation will be made for payloadProfile [{}] as maxSize has the value [{}]", payloadProfile.getName(), maxSize);
        }

        return issues;
    }

    private List<ValidationIssue> validateSelectedPayload(PayloadProfile payloadProfile, List<Payload> selectedPayload) {
        List<ValidationIssue> issues = new ArrayList<>();
        LOG.debug("Validate Unique regex payload in payload profile [{}] in list [{}] ", payloadProfile.getName(), selectedPayload);
        List<Payload> collect = selectedPayload
                .stream()
                .filter(payload -> StringUtils.containsIgnoreCase(payload.getCid(), REGEX_MARKER) || StringUtils.containsIgnoreCase(payload.getMimeType(), REGEX_MARKER))
                .collect(Collectors.toList());

        if (collect.size() > 1) {
            issues.addAll(
                    collect
                            .stream()
                            .map(payload -> createIssue(payloadProfile, payload.getName(),
                                    "Only one payload is allowed with regex value in the cid AND/OR mimeType. See [%s]"))
                            .collect(Collectors.toList()));
        }
        return issues;
    }

    protected ValidationIssue createIssue(PayloadProfile payloadProfile, String name, String message) {
        return pModeValidationHelper.createValidationIssue(message, name, payloadProfile.getName());
    }
}

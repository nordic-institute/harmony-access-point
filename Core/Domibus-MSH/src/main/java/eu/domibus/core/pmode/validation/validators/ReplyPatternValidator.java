package eu.domibus.core.pmode.validation.validators;

import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.Reliability;
import eu.domibus.common.model.configuration.ReplyPattern;
import eu.domibus.core.pmode.validation.PModeValidator;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Validate the ReplyPattern in Reliability as per the
 * <a href="https://ec.europa.eu/digital-building-blocks/sites/display/DIGITAL/eDelivery+AS4+-+2.0#eDeliveryAS42.0-ReliableMessagingandNon-RepudiationofReceipt">eDelivery AS4 profile</a>
 *
 * @author Arun
 * @since 5.2
 */
@Component
@Order(13)
public class ReplyPatternValidator implements PModeValidator {


    /**
     * Validates pMode Configuration object for valid ReplyPattern.
     *
     * @param pMode@returns {list|PModeIssue} - the list of issues found( errors or warnings, if any)
     */
    @Override
    public List<ValidationIssue> validate(Configuration pMode) {
        List<ValidationIssue> issues = new ArrayList<>();

        for (Reliability reliability : pMode.getBusinessProcesses().getAs4Reliability()) {
            if (reliability == null || reliability.getReplyPattern() == null || StringUtils.isBlank(reliability.getReplyPattern().toString())) {
                String msg = "Reply pattern cannot be empty, 'response' should be specified.";
                issues.add(new ValidationIssue(msg, ValidationIssue.Level.ERROR));
            }
            assert reliability != null;
            if (ReplyPattern.RESPONSE != reliability.getReplyPattern()) {
                String msg = String.format("Reply pattern [%s] is not supported. Only replypattern=response is supported.", reliability.getReplyPattern());
                issues.add(new ValidationIssue(msg, ValidationIssue.Level.ERROR));
            }
        }
        return issues;
    }
}

package eu.domibus.core.pmode.validation;

import eu.domibus.api.pmode.PModeValidationException;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.model.configuration.Process;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.web.rest.ro.ValidationResponseRO;

import java.util.List;

/**
 * @author Ion Perpegel
 * @since 4.2
 * <p>
 * Interface with some helper methods for pMode validation
 */
public interface PModeValidationHelper {

    <T> T getAttributeValue(Object object, String attribute, Class<T> type);

    ValidationIssue createValidationIssue(String message, String name);

    ValidationIssue createValidationIssue(String message, String... args);

    ValidationIssue createValidationIssue(String message, String name, String name2);

    PModeValidationException getPModeValidationException(XmlProcessingException e, String message);

    ValidationResponseRO getValidationResponse(List<ValidationIssue> pmodeUpdateIssues, String message);

    boolean isPullProcess(Process process);
}

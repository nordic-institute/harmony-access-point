package eu.domibus.core.pmode.validation;

import eu.domibus.api.pmode.PModeValidationException;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Ion Perpegel
 * @since 4.2
 * <p>
 * Implementation class for pMode validation: Calls all pmode validators and aggregates the results
 */
@Service
public class PModeValidationServiceImpl implements PModeValidationService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PModeValidationServiceImpl.class);

    @Autowired(required = false)
    protected List<PModeValidator> pModeValidatorList;

    @Override
    public List<ValidationIssue> validate(Configuration configuration) throws PModeValidationException {
        List<ValidationIssue> allIssues = new ArrayList<>();

        if(configuration == null) {
            LOG.debug("No configuration found, skipping validation");
            return allIssues;
        }

        configuration.preparePersist();
        for (PModeValidator validator : pModeValidatorList) {
            List<ValidationIssue> issues = validator.validate(configuration);
            allIssues.addAll(issues);
        }

        if (alLeastOneError(allIssues)) {
            throw new PModeValidationException(allIssues);
        }

        return allIssues;
    }

    private static boolean alLeastOneError(List<ValidationIssue> allIssues) {
        return !allIssues.isEmpty() && allIssues.stream().anyMatch(x -> x.getLevel() == ValidationIssue.Level.ERROR);
    }
}
package eu.domibus.core.message;

import eu.domibus.api.model.MSHRole;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.cxf.interceptor.Fault;
import org.springframework.stereotype.Service;
import org.w3c.dom.Element;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
@Service
public class SoapEnvelopeValidator {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SoapEnvelopeValidator.class);

    protected final DomibusPropertyProvider domibusPropertyProvider;
    protected final SoapService soapService;

    public SoapEnvelopeValidator(DomibusPropertyProvider domibusPropertyProvider, SoapService soapService) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.soapService = soapService;
    }

    public void validateIfSoapBodyIsEmpty(Element soapEnvelopeElement, String messageId) throws EbMS3Exception {
        final Boolean isSoapBodyCheckEnabled = domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED);
        if (BooleanUtils.isFalse(isSoapBodyCheckEnabled)) {
            LOG.debug("SOAP Body validation is disabled, skipping the check");
            return;
        }

        LOG.debug("Validating if SOAP Body is empty for message [{}]", messageId);
        final boolean soapBodyEmpty = soapService.isSoapBodyEmptyOrNull(soapEnvelopeElement);
        if (!soapBodyEmpty) {
            LOG.error("Validation failed: SOAP Body should be empty");
           throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("SOAP Body must be empty according to the AS4 profile; payloads must be carried as separate MIME parts.")
                    .refToMessageId(messageId)
                    .mshRole(MSHRole.RECEIVING)
                    .build();
        }

    }
}

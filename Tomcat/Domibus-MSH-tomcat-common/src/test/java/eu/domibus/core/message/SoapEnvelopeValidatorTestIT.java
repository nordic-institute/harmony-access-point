package eu.domibus.core.message;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.test.common.SoapSampleUtil;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.interceptor.Fault;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.w3c.dom.Element;

import java.io.IOException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.fail;


/**
 * @author Cosmin Baciu
 * @since 5.2
 */
public class SoapEnvelopeValidatorTestIT extends AbstractTomcatTestIT {

    @Autowired
    SoapSampleUtil soapSampleUtil;

    @Autowired
    protected SoapService soapService;


    @Autowired
    SoapEnvelopeValidator soapEnvelopeValidator;

    @Test
    public void validateEmptySoapBody() throws IOException, EbMS3Exception {
        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        final String soapBodyInitialValue = domibusPropertyProvider.getProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED);
        try {
            domibusPropertyProvider.setProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED, "true");
            String filename = "SOAPMessage.xml";
            SoapMessage sm = soapSampleUtil.createSoapMessage(filename, UUID.randomUUID() + "@domibus.eu");
            final Element soapEnvelopeElement = soapService.getSoapEnvelope(sm);

            // handle message without adding any content
            soapEnvelopeValidator.validateIfSoapBodyIsEmpty(soapEnvelopeElement, "123");
        } finally {
            domibusPropertyProvider.setProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED, soapBodyInitialValue);
        }
    }

    @Test
    public void validateSoapBodyWithContent() throws IOException, EbMS3Exception {
        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        final String soapBodyInitialValue = domibusPropertyProvider.getProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED);
        try {
            domibusPropertyProvider.setProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED, "true");
            String filename = "SOAPMessageWithBodyContent.xml";
            SoapMessage sm = soapSampleUtil.createSoapMessage(filename, UUID.randomUUID() + "@domibus.eu");
            final Element soapEnvelopeElement = soapService.getSoapEnvelope(sm);

            // handle message without adding any content
            try {
                soapEnvelopeValidator.validateIfSoapBodyIsEmpty(soapEnvelopeElement, "123");
                fail("Exception expected when validating a SOAP body with content");
            } catch (Exception e) {
                assertInstanceOf(Fault.class, e);
                final Throwable cause = e.getCause();
                assertInstanceOf(EbMS3Exception.class, cause);
                EbMS3Exception ebMS3Exception = (EbMS3Exception) cause;
                Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0010, ebMS3Exception.getEbMS3ErrorCode());
                Assertions.assertTrue(ebMS3Exception.getMessage().contains("SOAP Body must be empty according"));
            }
        } finally {
            domibusPropertyProvider.setProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED, soapBodyInitialValue);
        }
    }
}

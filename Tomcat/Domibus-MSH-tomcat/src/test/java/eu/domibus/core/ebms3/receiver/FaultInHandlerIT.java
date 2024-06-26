package eu.domibus.core.ebms3.receiver;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.common.Ebms3ErrorExt;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.ext.exceptions.DomibusErrorCode;
import eu.domibus.ext.exceptions.UserMessageExceptionTypeEnum;
import eu.domibus.ext.exceptions.UserMessageExtException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.MissingResourceException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;


public class FaultInHandlerIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(FaultInHandlerIT.class);

    public static final String MESSAGE_ID = "123";

    @Autowired
    private FaultInHandler faultInHandler;

    @Test
    void testHandleFaultNullContext() {
        Assertions.assertThrows(MissingResourceException.class, () -> faultInHandler.handleFault(null));
    }

    @Test
    public void getEBMS3ExceptionWithUserMessageExtException() {
        UserMessageExtException userMessageExtException = new UserMessageExtException(DomibusErrorCode.DOM_001, "my UserMessageExtException detail");

        Ebms3ErrorExt ebms3Error = new Ebms3ErrorExt();
        final String errorCode = "COS-1";
        final String errorDetail = "COS-1 detail";
        final String myCategory = "myCategory";
        final String mySeverity = "mySeverity";
        final String myOrigin = "myOrigin";
        final String myShortDescription = "myShortDescription";

        ebms3Error.setErrorCode(errorCode);
        ebms3Error.setErrorDetail(errorDetail);
        ebms3Error.setCategory(myCategory);
        ebms3Error.setSeverity(mySeverity);
        ebms3Error.setOrigin(myOrigin);
        ebms3Error.setShortDescription(myShortDescription);

        userMessageExtException.setEbmsError(ebms3Error);
        Exception myException = new Exception(userMessageExtException);
        String messageId = null;
        final EbMS3Exception ebms3Exception = faultInHandler.getEBMS3Exception(myException, messageId);
        assertEquals(errorCode, ebms3Exception.getErrorCode());
        assertEquals(errorDetail, ebms3Exception.getErrorDetail());
        assertEquals(myCategory, ebms3Exception.getCategory());
        assertEquals(mySeverity, ebms3Exception.getSeverity());
        assertEquals(myOrigin, ebms3Exception.getOrigin());
        assertEquals(myShortDescription, ebms3Exception.getShortDescription());
    }

    @Test
    public void getEBMS3ExceptionWithUserMessageExtExceptionThrowingSoapFaultException() {
        UserMessageExtException userMessageExtException = new UserMessageExtException(DomibusErrorCode.DOM_001, "my UserMessageExtException detail");
        userMessageExtException.setExceptionTypeEnum(UserMessageExceptionTypeEnum.SOAP_FAULT);
        Exception myException = new Exception(userMessageExtException);
        String messageId = null;

        try {
            Assertions.assertThrows(UserMessageExtException.class, () -> faultInHandler.getEBMS3Exception(myException, messageId));
            fail("Should have thrown UserMessageExtException");
        } catch (UserMessageExtException e) {
            LOG.debug("Expected UserMessageExtException", e);
        }
    }

}

package eu.domibus.core.message;


import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.test.common.SoapSampleUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.xml.sax.SAXException;

import javax.xml.parsers.ParserConfigurationException;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * @author idragusa
 * @since 5.0
 */
public abstract class DeleteMessageAbstractIT extends AbstractTomcatTestIT {

    @Autowired
    protected SoapSampleUtil soapSampleUtil;

    protected String receiveMessageToDelete(String messageId) throws Exception {
        String filename = "SOAPMessage4.xml";

        itTestsService.receiveMessage(filename, messageId);
        return messageId;
    }

}

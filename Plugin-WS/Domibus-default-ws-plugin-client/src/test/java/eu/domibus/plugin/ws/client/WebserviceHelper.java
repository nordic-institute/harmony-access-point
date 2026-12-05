package eu.domibus.plugin.ws.client;

import eu.domibus.plugin.ws.generated.body.ErrorResultImpl;
import eu.domibus.plugin.ws.generated.body.ErrorResultImplArray;
import eu.domibus.plugin.ws.generated.header.common.model.org.oasis_open.docs.ebxml_msg.ebms.v3_0.ns.core._200704.Messaging;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;

import java.io.InputStream;

/**
 * @author François Gautier
 * @since 5.0
 */
class WebserviceHelper {
    private static final JAXBContext jaxbMessagingContext;
    private static final JAXBContext jaxbWebserviceContext;
    private static final String LINE_SEPARATOR = System.lineSeparator();

    static {
        try {
            jaxbMessagingContext = JAXBContext.newInstance("eu.domibus.plugin.ws.generated.header.common.model.org.oasis_open.docs.ebxml_msg.ebms.v3_0.ns.core._200704");
            jaxbWebserviceContext = JAXBContext.newInstance("eu.domibus.plugin.ws.generated.body");
        } catch (JAXBException e) {
            throw new RuntimeException("Initialization of Helper class failed.", e);
        }

    }

    public static <E> E parseSendRequestXML(final InputStream uriSendRequestXML) throws Exception {
        return (E) jaxbWebserviceContext.createUnmarshaller().unmarshal(uriSendRequestXML);
    }

    public static Messaging parseMessagingXML(InputStream uriMessagingXML) throws Exception {
        return ((JAXBElement<Messaging>) jaxbMessagingContext.createUnmarshaller().unmarshal(uriMessagingXML)).getValue();
    }

    public static String errorResultAsFormattedString(ErrorResultImplArray errorResultArray) {
        StringBuilder formattedOutput = new StringBuilder();

        for (ErrorResultImpl errorResult : errorResultArray.getItem()) {
            formattedOutput.append(LINE_SEPARATOR);
            formattedOutput.append("==========================================================");
            formattedOutput.append(LINE_SEPARATOR);
            formattedOutput.append("EBMS3 error code: ").append(errorResult.getDomibusErrorCode());
            formattedOutput.append(LINE_SEPARATOR);
            formattedOutput.append("Error details: ").append(errorResult.getErrorDetail());
            formattedOutput.append(LINE_SEPARATOR);
            formattedOutput.append("Error is related to message with messageId: ").append(errorResult.getMessageInErrorId());
            formattedOutput.append(LINE_SEPARATOR);
            formattedOutput.append("Role of MSH in context of this message transmission: ").append(errorResult.getMshRole());
            formattedOutput.append(LINE_SEPARATOR);
            formattedOutput.append("Time of notification: ").append(errorResult.getNotified());
            formattedOutput.append(LINE_SEPARATOR);
            formattedOutput.append("Message was sent/received: ").append(errorResult.getTimestamp());
            formattedOutput.append(LINE_SEPARATOR);
            formattedOutput.append("==========================================================");
            formattedOutput.append(LINE_SEPARATOR);
        }

        return formattedOutput.toString();
    }
}

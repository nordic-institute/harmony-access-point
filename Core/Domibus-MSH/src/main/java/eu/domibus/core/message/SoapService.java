package eu.domibus.core.message;

import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.core.ebms3.EbMS3Exception;
import org.apache.cxf.binding.soap.SoapMessage;

import jakarta.xml.bind.JAXBException;
import javax.xml.transform.TransformerException;
import java.io.IOException;

/**
 * @author Thomas Dussart
 * @since 3.3
 */

public interface SoapService {

    Ebms3MessagingWithSecurityProfileMetadata getMessageWithSecurityProfileMetadata(final SoapMessage message) throws IOException, JAXBException, EbMS3Exception;

    String getMessagingAsRAWXml(final SoapMessage message) throws IOException, EbMS3Exception, TransformerException;
}

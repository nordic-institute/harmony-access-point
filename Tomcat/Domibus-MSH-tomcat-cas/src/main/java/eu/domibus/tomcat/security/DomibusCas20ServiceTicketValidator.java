package eu.domibus.tomcat.security;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.apereo.cas.client.validation.Assertion;
import org.apereo.cas.client.validation.Cas20ServiceTicketValidator;
import org.apereo.cas.client.validation.TicketValidationException;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.StringReader;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * EU-Login (ECAS) service is based on the Central Authentication Service (CAS) version 2 developed at Yale University.
 * This class is an extension of the Cas 2.0 ticket validator. The DomibusCas20ServiceTicketValidator enables to set ticket
 * validation endpoints "urlSuffix" according to ECAS security policy. For options of the URL, ECAS suffix see the
 * ECAS Client Installation and Configuration Guide - Basic. If the URL suffix is not given, the default value is used: "serviceValidate".
 *
 * @author Sebastian-Ion TINCU
 * @since 5.2
 */
public class DomibusCas20ServiceTicketValidator extends Cas20ServiceTicketValidator {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusCas20ServiceTicketValidator.class);

    private final String urlSuffix;

    public DomibusCas20ServiceTicketValidator(String casServerUrl, String urlSuffix) {
        super(casServerUrl);
        this.urlSuffix = urlSuffix;
    }

    @Override
    protected String getUrlSuffix() {
        if (StringUtils.isBlank(urlSuffix)){
            LOG.warn("Cas20 ServiceTicketValidator url suffix is not configured. Use default value: [{}]", super.getUrlSuffix());
            return super.getUrlSuffix();
        }
        return urlSuffix;
    }

    @Override
    protected Assertion parseResponseFromServer(String response) throws TicketValidationException {
        return super.parseResponseFromServer(response);
    }

    /**
     * Default attribute parsing of attributes that look like the following from the xml attribute containers such as
     * cas:authenticationSuccess and cas:attributes.  if the attributes are nested in a different sub-container, then
     * the sub-container name is ignored and the attributes are parsed as if they were in the root container.
     *
     * @param xml the XML to parse.
     * @return the map of attributes.
     */
    @Override
    protected Map<String, Object> extractCustomAttributes(final String xml) {
        SAXParserFactory spf = SAXParserFactory.newInstance();
        spf.setNamespaceAware(true);
        spf.setValidating(false);
        List<String> attributeContainerNames = List.of("authenticationSuccess");

        try {
            SAXParser saxParser = spf.newSAXParser();
            XMLReader xmlReader = saxParser.getXMLReader();
            CasContainerAttributeHandler handler = new CasContainerAttributeHandler(attributeContainerNames);
            xmlReader.setContentHandler(handler);
            xmlReader.parse(new InputSource(new StringReader(xml)));
            return handler.getAttributes();
        } catch (Exception e) {
            LOG.error("An error occurred while trying to parse the CAS attributes!", e);
            return Collections.emptyMap();
        }
    }
}

package eu.domibus.core.message;

import eu.domibus.api.util.xml.XMLUtil;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.util.xml.XMLUtilImpl;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@RunWith(MockitoJUnitRunner.class)
public class MessageHeaderServiceImplTest {
    private static final String TEST_ATTR1_NAME = "attr1";
    private static final String TEST_NS_URI2 = "http://www.w3.org/test";
    private static final String TEST_QUALIFIED_NAME2 = "test:attr2";
    private static final String TEST_LOCAL_NAME2 = "attr2";
    private static final String XMLNS_NS_URI = "http://www.w3.org/2000/xmlns/";
    private static final String KEEP_NS_PREFIX = "keep";
    private static final String KEEP_NS_URI = "urn:keep";

    @Mock
    private DomibusPropertyProvider domibusPropertyProvider;

    @Test
    public void removeInheritedHeaderAttributes_shouldRemoveAddedAttributes() throws Exception {
        // Given
        String rawXml = readResource("/eu/domibus/wss4j/common/crypto/receiptWithHeaderAttribute.xml");
        XMLUtil realXmlUtil = new XMLUtilImpl(domibusPropertyProvider);
        MessageHeaderServiceImpl messageHeaderServiceImpl = new MessageHeaderServiceImpl(realXmlUtil);

        Element pretendCxfHeader = messageHeaderServiceImpl.getHeaderElement(rawXml);
        Assert.assertNotNull("Header element should be found", pretendCxfHeader);

        // add new attributes in the children of the Header to test the cleaning
        List<Element> cxfHeaderElements = new ArrayList<>();
        for (int i = 0; i < pretendCxfHeader.getChildNodes().getLength(); i++) {
            Node child = pretendCxfHeader.getChildNodes().item(i);
            if (child instanceof Element) {
                Element childElement = (Element) child;
                // Simulate CXF inherited attributes
                // - add a namespace declaration attribute that should NOT be removed
                childElement.setAttributeNS(XMLNS_NS_URI, "xmlns:" + KEEP_NS_PREFIX, KEEP_NS_URI);
                childElement.setAttribute(TEST_ATTR1_NAME, "dummy1");
                childElement.setAttributeNS(TEST_NS_URI2, TEST_QUALIFIED_NAME2, "dummy2");
                cxfHeaderElements.add(childElement);
            }
        }

        Assert.assertFalse("Expected at least one child element under SOAP Header", cxfHeaderElements.isEmpty());

        // When: remove attributes not present in the RAW_MESSAGE_XML's matching header elements
        messageHeaderServiceImpl.removeInheritedHeaderAttributes(cxfHeaderElements, rawXml);

        // Then: the artificially added attributes should be removed
        for (Element el : cxfHeaderElements) {
            Assert.assertFalse("attr1 should have been removed", el.hasAttribute(TEST_ATTR1_NAME));
            // DOM hasAttributeNS expects the local name, not the qualified name
            Assert.assertFalse("namespaced attr2 should have been removed", el.hasAttributeNS(TEST_NS_URI2, TEST_LOCAL_NAME2));
            // and the namespace declaration should still be present
            Assert.assertTrue("namespace declaration should NOT be removed", el.hasAttributeNS(XMLNS_NS_URI, KEEP_NS_PREFIX));
            Assert.assertEquals("namespace declaration value should be preserved", KEEP_NS_URI, el.getAttributeNS(XMLNS_NS_URI, KEEP_NS_PREFIX));
        }
    }

    private static String readResource(String path) throws IOException {
        try (InputStream is = MessageHeaderServiceImplTest.class.getResourceAsStream(path)) {
            Assert.assertNotNull("Test resource not found: " + path, is);
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append('\n');
                }
                return sb.toString();
            }
        }
    }
}

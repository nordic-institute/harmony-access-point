package eu.domibus.core.util;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.apache.wss4j.dom.WSConstants;
import org.springframework.stereotype.Service;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
@Service
public class SoapSecurityUtil {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SoapSecurityUtil.class);

    public Element findElementByQName(Element root, String namespace, String localName) {
        if (root == null || StringUtils.isBlank(localName)) {
            LOG.debug("Cannot find element: root or localName is missing");
            return null;
        }
        NodeList nodeList;
        if (StringUtils.isBlank(namespace)) {
            nodeList = root.getElementsByTagName(localName);
        } else {
            nodeList = root.getElementsByTagNameNS(namespace, localName);
        }
        if (nodeList == null || nodeList.getLength() == 0) {
            LOG.debug("Element not found for namespace [{}] and local name [{}]", namespace, localName);
            return null;
        }
        Node node = nodeList.item(0);
        if (!(node instanceof Element)) {
            LOG.debug("Element found is not an Element node");
            return null;
        }
        return (Element) node;
    }

    public String getElementId(Element element) {
        if (element == null) {
            LOG.debug("Cannot extract Id from null element");
            return null;
        }
        String id = element.getAttributeNS(WSConstants.WSU_NS, "Id");
        if (StringUtils.isNotBlank(id)) {
            return id;
        }
        id = element.getAttribute("Id");
        return StringUtils.trimToNull(id);
    }

    public String normalizeContentId(String contentId) {
        if (StringUtils.isBlank(contentId)) {
            LOG.debug("Content-ID is blank; cannot normalize");
            return null;
        }
        String normalized = StringUtils.trim(contentId);
        if (StringUtils.startsWithIgnoreCase(normalized, "cid:")) {
            normalized = normalized.substring(4);
        }
        if (StringUtils.startsWith(normalized, "<") && StringUtils.endsWith(normalized, ">")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        return normalized;
    }

    public boolean compareReferenceIgnoreHashtag(String referenceUri, String idValue) {
        if (StringUtils.isBlank(referenceUri) || StringUtils.isBlank(idValue)) {
            LOG.debug("Cannot compare reference to id: referenceUri=[{}], idValue=[{}]", referenceUri, idValue);
            return false;
        }
        String reference = referenceUri;
        if (reference.startsWith("#")) {
            reference = reference.substring(1);
        }
        return idValue.equals(reference);
    }
}

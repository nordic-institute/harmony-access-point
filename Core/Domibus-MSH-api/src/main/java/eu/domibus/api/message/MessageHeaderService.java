package eu.domibus.api.message;

import org.w3c.dom.Element;

import java.util.List;

/**
 * @author Breaz Ionut
 * @since 5.1.10
 */
public interface MessageHeaderService {
    void removeInheritedHeaderAttributes(List<Element> cxfHeaderElements, String rawXMLMessage);
}

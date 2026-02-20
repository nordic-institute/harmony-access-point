package eu.domibus.api.security;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
public class ElementPart {
    private final String namespace;
    private final String localName;

    public ElementPart(String namespace, String localName) {
        this.namespace = namespace;
        this.localName = localName;
    }

    public String getNamespace() {
        return namespace;
    }

    public String getLocalName() {
        return localName;
    }
}

package eu.domibus.api.security;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
public class ElementPart {
    private final String namespace;
    private final String localName;
    private final String prefix; // either "Element" or "Content"

    public ElementPart(String namespace, String localName, String prefix) {
        this.namespace = namespace;
        this.localName = localName;
        this.prefix = prefix;
    }

    public String getNamespace() {
        return namespace;
    }

    public String getLocalName() {
        return localName;
    }

    public String getPrefix() {
        return prefix;
    }

    public String getFormatted() {
        return String.format("{%s}{%s}%s", prefix, namespace, localName);
    }
}

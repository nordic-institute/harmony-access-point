package eu.domibus.api.ebms3.model.mf;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlEnumValue;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Auto-generated JAXB class based on the SplitAndJoin XSD
 *
 * <p>Java class for HTTPCompressionAlgorithmType.
 *
 * <p>The following schema fragment specifies the expected content contained within this class.
 * <p>
 * <pre>
 * &lt;simpleType name="HTTPCompressionAlgorithmType"&gt;
 *   &lt;restriction base="{http://www.w3.org/2001/XMLSchema}string"&gt;
 *     &lt;enumeration value="gzip"/&gt;
 *     &lt;enumeration value="compress"/&gt;
 *     &lt;enumeration value="deflate"/&gt;
 *     &lt;enumeration value="identity"/&gt;
 *   &lt;/restriction&gt;
 * &lt;/simpleType&gt;
 * </pre>
 */

/**
 * @author Cosmin Baciu
 * @since 4.1
 */
@XmlType(name = "HTTPCompressionAlgorithmType", namespace = "http://docs.oasis-open.org/ebxml-msg/ns/v3.0/mf/2010/04/")
@XmlEnum
public enum Ebms3HTTPCompressionAlgorithmType {

    @XmlEnumValue("gzip")
    GZIP("gzip"),
    @XmlEnumValue("compress")
    COMPRESS("compress"),
    @XmlEnumValue("deflate")
    DEFLATE("deflate"),
    @XmlEnumValue("identity")
    IDENTITY("identity");
    private final String value;

    Ebms3HTTPCompressionAlgorithmType(String v) {
        value = v;
    }

    public String value() {
        return value;
    }

    public static Ebms3HTTPCompressionAlgorithmType fromValue(String v) {
        for (Ebms3HTTPCompressionAlgorithmType c : Ebms3HTTPCompressionAlgorithmType.values()) {
            if (c.value.equals(v)) {
                return c;
            }
        }
        throw new IllegalArgumentException(v);
    }

}

package eu.domibus.api.property;

public class DomibusGeneralConstants {
    public static final int DOMIBUS_MAX_ATTACHMENT_COUNT = 28;
    public static final int DEFAULT_MAX_STRING_LENGTH = 255;

    public static final String PLUGIN_USERNAME_PATTERN = "^[a-zA-Z0-9\\.@_-]*$";
    public static final int PLUGIN_USERNAME_MIN_LENGTH = 4;
    public static final int PLUGIN_USERNAME_MAX_LENGTH = 255;
    public static final String JSON_MAPPER_BEAN = "domibusJsonMapper";
    public static final char JPA_ESCAPE_CHAR = '\\';
}

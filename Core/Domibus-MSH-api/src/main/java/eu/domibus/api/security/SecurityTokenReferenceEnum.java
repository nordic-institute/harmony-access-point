package eu.domibus.api.security;

public enum SecurityTokenReferenceEnum {

    ISSUER_SERIAL("IssuerSerial", false),
    BINARY_SECURITY_TOKEN("DirectReference", false),
    PKI_PATH("DirectReference", true),
    SUBJECT_KEY_IDENTIFIER("SKIKeyIdentifier", false);

    String identifierType;
    boolean isPkiPath;

    SecurityTokenReferenceEnum(String identifierType, boolean isPkiPath) {
        this.identifierType = identifierType;
        this.isPkiPath = isPkiPath;
    }

    public String getIdentifierType() {
        return identifierType;
    }
}

package eu.domibus.core.certificate;

import eu.domibus.api.pki.KeystorePersistenceInfo;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import org.springframework.stereotype.Service;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

@Service
public class TLSGenericTrustStorePersistenceInfoImpl implements KeystorePersistenceInfo {

    public static final String DOMIBUS_TLS_GENERIC_TRUSTSTORE_NAME = "domibus.tls.generic.truststore";

    protected final DomibusPropertyProvider domibusPropertyProvider;
    protected final DomibusRawPropertyProvider domibusRawPropertyProvider;

    public TLSGenericTrustStorePersistenceInfoImpl(DomibusPropertyProvider domibusPropertyProvider, DomibusRawPropertyProvider domibusRawPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domibusRawPropertyProvider = domibusRawPropertyProvider;
    }

    @Override
    public String getName() {
        return DOMIBUS_TLS_GENERIC_TRUSTSTORE_NAME;
    }

    @Override
    public boolean isOptional() {
        return true;
    }

    @Override
    public String getFileLocation() {
        return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION);
    }

    @Override
    public String getType() {
        return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE);
    }

    @Override
    public String getPassword() {
        return domibusRawPropertyProvider.getRawPropertyValue(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD);
    }

    @Override
    public String toString() {
        return getName() + ":" + getFileLocation() + ":" + getType() + ":" + getPassword();
    }

    @Override
    public void updatePassword(String password) {
        domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD, password);
    }

    @Override
    public void updateType(String type) {
        domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE, type);
    }

    @Override
    public void updateFileLocation(String fileLocation) {
        domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, fileLocation);
    }

    @Override
    public boolean isDownloadable() {
        return true;
    }

    @Override
    public boolean isReadOnly() {
        return false;
    }
}

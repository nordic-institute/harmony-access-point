package eu.domibus.api.pki;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.KeyStoreException;

public class KeyStoreContentInfo {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(KeyStoreContentInfo.class);
    private final CertificateHelper certificateHelper;
    private String name;

    private String type;

    private String password;

    protected byte[] content;

    private String fileName;

    private boolean allowChangingDiskStoreProps;

    public KeyStoreContentInfo() {
        certificateHelper = new CertificateHelper();
    }

    public KeyStoreContentInfo(CertificateHelper certificateHelper) {
        this.certificateHelper = certificateHelper;
    }

    public String getName() {
        return name;
    }

    public void setName(String type) {
        this.name = type;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public byte[] getContent() {
        return content;
    }

    public void setContent(byte[] content) {
        this.content = content;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public boolean isAllowChangingDiskStoreProps() {
        return allowChangingDiskStoreProps;
    }

    public void setAllowChangingDiskStoreProps(boolean allowChangingDiskStoreProps) {
        this.allowChangingDiskStoreProps = allowChangingDiskStoreProps;
    }

    /**
     * @see KeystorePersistenceInfo#isReadOnly()
     * @return true if KeyStore is readonly
     */
    public boolean isReadOnly(){
        return false;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;

        if (o == null || getClass() != o.getClass()) return false;

        KeyStoreContentInfo store = (KeyStoreContentInfo) o;

        return new EqualsBuilder()
                .appendSuper(super.equals(o))
                .append(name, store.name)
                .append(type, store.type)
                .append(password, store.password)
                .append(content, store.content)
                .append(fileName, store.fileName)
                .isEquals();
    }

    @Override
    public int hashCode() {
        return new HashCodeBuilder(17, 37)
                .appendSuper(super.hashCode())
                .append(name)
                .append(type)
                .append(password)
                .append(content)
                .append(fileName)
                .toHashCode();
    }

    public KeyStore loadKeyStore() {
        try (InputStream contentStream = new ByteArrayInputStream(getContent())) {
            // Prefer BouncyCastle provider for loading the keystore just in this method
            KeyStore keystore = getBouncyCastleKeystore();
            keystore.load(contentStream, getPassword().toCharArray());
            return keystore;
        } catch (Exception ex) {
            throw new CryptoException("Could not load store named " + getName(), ex);
        }
    }

    private KeyStore getBouncyCastleKeystore() throws KeyStoreException {
        KeyStore keystore;
        try {
            keystore = KeyStore.getInstance(getType(), "BC");
        } catch (Exception ex) {
            LOG.warn("BouncyCastle provider not available for keystore type '{}', falling back to default provider", getType(), ex);
            keystore = KeyStore.getInstance(getType());
        }
        return keystore;
    }
}
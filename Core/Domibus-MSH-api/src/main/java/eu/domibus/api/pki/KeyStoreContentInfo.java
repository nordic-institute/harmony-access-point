package eu.domibus.api.pki;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.core.certificate.CertificateHelper;
import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.KeyStore;

public class KeyStoreContentInfo {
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
     * KeyStoreContentInfo can be associated to a truststore or to a keystore.
     * While truststores would normally support all access operations, keystores can have limited support (e.g. HSM keystores)
     * This flag indicates the keystore doesn't support write operations.
     * @return true if the keystore is read only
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
            KeyStore keystore = certificateHelper.getNewKeystore(getType());
            keystore.load(contentStream, getPassword().toCharArray());
            return keystore;
        } catch (Exception ex) {
            throw new CryptoException("Could not load store named " + getName(), ex);
        }
    }
}
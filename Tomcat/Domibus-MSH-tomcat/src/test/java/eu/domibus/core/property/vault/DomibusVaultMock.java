package eu.domibus.core.property.vault;

import eu.europa.ec.edelivery.vault.api.VaultApi;
import eu.europa.ec.edelivery.vault.api.VaultProperty;
import org.junit.platform.commons.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;


public class DomibusVaultMock implements VaultApi {

    protected Properties properties;
    protected Map<String, String> secrets = new HashMap<>();

    @Override
    public void setCredentials(Map<String, Object> credentials) {

    }

    @Override
    public void initVault(Properties properties) {
        this.properties = properties;
    }

    @Override
    public void storeSecret(VaultProperty vaultProperty) {
        secrets.put(vaultProperty.getKey(), vaultProperty.getValueAsString());
    }

    @Override
    public VaultProperty getSecret(String key) {
        final String value = secrets.get(key);
        return new VaultProperty(key, value, null);
    }

    @Override
    public String vaultIdentifier() {
        return "MyVaultMock";
    }

    @Override
    public boolean isInitialized() {
        return false;
    }

    @Override
    public void destroy() {

    }

    public Properties getProperties() {
        return properties;
    }

    public Map<String, String> getSecrets() {
        return secrets;
    }
}

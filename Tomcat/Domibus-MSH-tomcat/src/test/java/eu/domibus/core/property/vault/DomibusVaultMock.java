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
    public void initVault(Properties properties) {
        this.properties = properties;
    }

    @Override
    public void storeSecret(String key, byte[] value, String description) {
        secrets.put(key, new String(value, StandardCharsets.UTF_8));
    }

    @Override
    public VaultProperty getSecret(String key) {
        final String value = secrets.get(key);
        byte[] valueBytes = null;
        if (StringUtils.isNotBlank(value)) {
            valueBytes = value.getBytes(StandardCharsets.UTF_8);
        }
        return new VaultProperty(key, valueBytes, null);
    }

    @Override
    public String vaultIdentifier() {
        return "MyVaultMock";
    }

    public Properties getProperties() {
        return properties;
    }

    public Map<String, String> getSecrets() {
        return secrets;
    }
}

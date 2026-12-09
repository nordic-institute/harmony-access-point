package org.niis.harmony.tomcat;

import org.apache.catalina.Lifecycle;
import org.apache.catalina.LifecycleEvent;
import org.apache.catalina.LifecycleListener;
import org.apache.catalina.Server;
import org.apache.catalina.Service;
import org.apache.catalina.connector.Connector;
import org.apache.tomcat.util.net.SSLHostConfig;
import org.apache.tomcat.util.net.SSLHostConfigCertificate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Feeds the TLS store and key passwords to the connectors straight from the process environment
 * instead of through XML attributes. Attribute values pass through the configuration parser's
 * property substitution, which re-scans substituted text, so a password fed as an attribute cannot
 * contain a resolvable ${...} sequence: a password read here can, and reaches the connector byte
 * for byte.
 *
 * <p>Declared on the Server element with the environment variable names as attributes: the jar
 * knows Tomcat, the XML knows the deployment's names. Each store password is read through three
 * rungs: the variable's value, else the file its {@code _FILE} companion names, else the password
 * file the platform keeps beside the store the parsed configuration names, {@code <store>.password}.
 * The private key's password is read through the first two rungs only, since the platform keeps no
 * file for it, and when neither is set the connector opens the key with the keystore password.
 * The file forms are opened here, so the connector reads what only a file can carry without the
 * bytes ever standing in the environment. A password set through no rung leaves the parsed
 * configuration untouched.
 *
 * <p>A file is read as UTF-8 with every trailing line terminator stripped and interior ones kept.
 * A companion's file of terminators alone reads as the empty password, while a file beside the
 * store that is blank after that holds no password at all, as the platform never writes one.
 * A file that cannot be read refuses loudly naming the path. Loaded by Tomcat's common class
 * loader, this code cannot depend on classes packaged only in the web application.
 */
public final class HarmonyTlsPasswordsListener implements LifecycleListener {

    private static final String FILE_POINTER_SUFFIX = "_FILE";

    private static final String STORE_PASSWORD_SUFFIX = ".password";

    private final Map<String, String> environment;

    private String keystorePasswordVariable;

    private String truststorePasswordVariable;

    private String keyPasswordVariable;

    public HarmonyTlsPasswordsListener() {
        this(System.getenv());
    }

    HarmonyTlsPasswordsListener(Map<String, String> environment) {
        this.environment = environment;
    }

    public void setKeystorePasswordVariable(String variableName) {
        this.keystorePasswordVariable = variableName;
    }

    public void setTruststorePasswordVariable(String variableName) {
        this.truststorePasswordVariable = variableName;
    }

    public void setKeyPasswordVariable(String variableName) {
        this.keyPasswordVariable = variableName;
    }

    @Override
    public void lifecycleEvent(LifecycleEvent event) {
        if (!Lifecycle.BEFORE_INIT_EVENT.equals(event.getType())
                || !(event.getLifecycle() instanceof Server server)) {
            return;
        }
        for (Service service : server.findServices()) {
            for (Connector connector : service.findConnectors()) {
                for (SSLHostConfig sslHostConfig : connector.findSslHostConfigs()) {
                    apply(sslHostConfig);
                }
            }
        }
    }

    private void apply(SSLHostConfig sslHostConfig) {
        String truststorePassword = storePassword(truststorePasswordVariable, sslHostConfig.getTruststoreFile());
        if (truststorePassword != null) {
            sslHostConfig.setTruststorePassword(truststorePassword);
        }
        for (SSLHostConfigCertificate certificate : sslHostConfig.getCertificates()) {
            String keystorePassword = storePassword(keystorePasswordVariable, certificate.getCertificateKeystoreFile());
            if (keystorePassword != null) {
                certificate.setCertificateKeystorePassword(keystorePassword);
            }
            String keyPassword = declaredPassword(keyPasswordVariable);
            if (keyPassword != null) {
                certificate.setCertificateKeyPassword(keyPassword);
            }
        }
    }

    private String storePassword(String variableName, String storeFile) {
        String declared = declaredPassword(variableName);
        if (declared != null || variableName == null || storeFile == null) {
            return declared;
        }
        Path besideStore = Path.of(storeFile + STORE_PASSWORD_SUFFIX);
        if (!Files.isRegularFile(besideStore)) {
            return null;
        }
        String password = readFile(besideStore, "beside the store");
        return password.isEmpty() ? null : password;
    }

    private String declaredPassword(String variableName) {
        if (variableName == null) {
            return null;
        }
        String value = environment.get(variableName);
        if (value != null) {
            return value;
        }
        String pointer = environment.get(variableName + FILE_POINTER_SUFFIX);
        return pointer == null ? null : readFile(Path.of(pointer), "declared by " + variableName + FILE_POINTER_SUFFIX);
    }

    private static String readFile(Path file, String role) {
        try {
            return stripTrailingLineTerminators(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException readFailure) {
            throw new IllegalStateException("The password file [" + file + "] " + role
                    + " cannot be read. A password file that exists must be readable", readFailure);
        }
    }

    private static String stripTrailingLineTerminators(String content) {
        int end = content.length();
        while (end > 0 && (content.charAt(end - 1) == '\n' || content.charAt(end - 1) == '\r')) {
            end--;
        }
        return content.substring(0, end);
    }
}

package eu.domibus.core.certificate.provision;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

final class HarmonySecurityDirectory {

    private HarmonySecurityDirectory() {
    }

    static Map<String, String> snapshot(Path directory) throws IOException {
        Map<String, String> snapshot = new TreeMap<>();
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                snapshot.put(directory.relativize(file).toString(), Integer.toHexString(Arrays.hashCode(Files.readAllBytes(file))));
            }
        }
        return snapshot;
    }

    static KeyStore openStore(Path store, String password) throws Exception {
        try (var content = Files.newInputStream(store)) {
            KeyStore keyStore = KeyStore.getInstance("pkcs12");
            keyStore.load(content, password.toCharArray());
            return keyStore;
        }
    }

    static void seedEmptyStore(Path store, String password) throws Exception {
        Files.createDirectories(store.getParent());
        KeyStore keyStore = KeyStore.getInstance("pkcs12");
        keyStore.load(null, null);
        try (var content = Files.newOutputStream(store)) {
            keyStore.store(content, password.toCharArray());
        }
    }
}

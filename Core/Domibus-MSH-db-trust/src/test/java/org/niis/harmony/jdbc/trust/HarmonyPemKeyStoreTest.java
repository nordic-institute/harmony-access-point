package org.niis.harmony.jdbc.trust;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyPemKeyStoreTest {

    private static final String PRIVATE_KEY_BLOCK =
            "-----BEGIN PRIVATE KEY-----\nQUJDREVGR0hJSktMTU5PUFFSU1Q=\n-----END PRIVATE KEY-----\n";

    private String caOne;
    private String caTwo;

    @BeforeEach
    void readFixtures() throws IOException {
        caOne = fixture("ca-one.pem");
        caTwo = fixture("ca-two.pem");
    }

    @Test
    void loadsOneCertificateUnderTheHexDigestOfItsEncoding() throws Exception {
        KeyStore store = loadedWith(caOne, null);

        assertEquals(1, store.size());
        List<String> aliases = Collections.list(store.aliases());
        assertEquals(1, aliases.size());
        String alias = aliases.get(0);
        assertEquals(digestAlias(caOne), alias);
        assertTrue(store.isCertificateEntry(alias));
        assertFalse(store.isKeyEntry(alias));
        assertEquals(parse(caOne), store.getCertificate(alias));
        assertEquals(alias, store.getCertificateAlias(parse(caOne)));
        assertNotNull(store.getCreationDate(alias));
    }

    @Test
    void acceptsAnEmptyPassword() throws Exception {
        KeyStore store = loadedWith(caOne, new char[0]);

        assertEquals(1, store.size());
    }

    @Test
    void loadsEveryCertificateOfABundle() throws Exception {
        KeyStore store = loadedWith(caOne + caTwo, null);

        assertEquals(2, store.size());
        assertTrue(store.containsAlias(digestAlias(caOne)));
        assertTrue(store.containsAlias(digestAlias(caTwo)));
        assertNotEquals(digestAlias(caOne), digestAlias(caTwo));
    }

    @Test
    void refusesAPassword() {
        IOException refusal = assertThrows(IOException.class,
                () -> loadedWith(caOne, "secret".toCharArray()));

        assertEquals("HARMONY_PEM does not accept a password", refusal.getMessage());
    }

    @Test
    void refusesAnEmptyInput() {
        IOException refusal = assertThrows(IOException.class, () -> loadedWith("", null));

        assertEquals("HARMONY_PEM input is empty", refusal.getMessage());
    }

    @Test
    void refusesABlockThatIsNotACertificate() {
        IOException refusal = assertThrows(IOException.class, () -> loadedWith(PRIVATE_KEY_BLOCK, null));

        assertTrue(refusal.getMessage().contains("accepts certificate blocks only, found BEGIN PRIVATE KEY"),
                refusal.getMessage());
    }

    @Test
    void refusesTheWholeInputWhenAForeignBlockFollowsACertificate() {
        IOException refusal = assertThrows(IOException.class,
                () -> loadedWith(caOne + PRIVATE_KEY_BLOCK, null));

        assertTrue(refusal.getMessage().contains("accepts certificate blocks only, found BEGIN PRIVATE KEY"),
                refusal.getMessage());
    }

    @Test
    void refusesAnInputWithoutACertificateBlock() {
        IOException refusal = assertThrows(IOException.class,
                () -> loadedWith("this file holds no certificate at all\n", null));

        assertTrue(refusal.getMessage().contains("input contains no certificate block"), refusal.getMessage());
    }

    @Test
    void letsTheCertificateFactoryRefuseAMalformedBody() {
        CertificateException refusal = assertThrows(CertificateException.class,
                () -> loadedWith(withCorruptedBody(caOne), null));

        assertTrue(refusal.getMessage().contains("Could not parse certificate"), refusal.getMessage());
    }

    @Test
    void refusesACertificateBlockWithoutItsEndLine() {
        IOException refusal = assertThrows(IOException.class,
                () -> loadedWith(caOne + withoutEndLine(caTwo), null));

        assertTrue(refusal.getMessage().contains("certificate block without its END line"), refusal.getMessage());
    }

    @Test
    void refusesEveryMutation() throws Exception {
        KeyStore store = loadedWith(caOne, null);
        Certificate certificate = parse(caOne);

        assertEquals("HARMONY_PEM is read-only", assertThrows(KeyStoreException.class,
                () -> store.setCertificateEntry("added", certificate)).getMessage());
        assertEquals("HARMONY_PEM is read-only", assertThrows(KeyStoreException.class,
                () -> store.setKeyEntry("added", new SecretKeySpec(new byte[16], "AES"), null,
                        new Certificate[]{certificate})).getMessage());
        assertEquals("HARMONY_PEM is read-only", assertThrows(KeyStoreException.class,
                () -> store.setKeyEntry("added", new byte[16], new Certificate[]{certificate})).getMessage());
        assertEquals("HARMONY_PEM is read-only", assertThrows(KeyStoreException.class,
                () -> store.deleteEntry(digestAlias(caOne))).getMessage());
        assertEquals("HARMONY_PEM is read-only", assertThrows(IOException.class,
                () -> store.store(new ByteArrayOutputStream(), null)).getMessage());
    }

    @Test
    void keepsNoStateFromAnEarlierLoad() throws Exception {
        KeyStore reloaded = loadedWith(caOne, null);
        reloaded.load(stream(caTwo), null);

        assertEquals(1, reloaded.size());
        assertTrue(reloaded.containsAlias(digestAlias(caTwo)));
        assertFalse(reloaded.containsAlias(digestAlias(caOne)));

        KeyStore other = loadedWith(caOne, null);
        assertTrue(other.containsAlias(digestAlias(caOne)));
    }

    private KeyStore loadedWith(String material, char[] password) throws Exception {
        KeyStore store = KeyStore.getInstance(HarmonyPemProvider.TYPE, new HarmonyPemProvider());
        store.load(stream(material), password);
        return store;
    }

    private static InputStream stream(String material) {
        return new ByteArrayInputStream(material.getBytes(StandardCharsets.ISO_8859_1));
    }

    private static Certificate parse(String material) throws CertificateException {
        return CertificateFactory.getInstance("X.509").generateCertificate(stream(material));
    }

    private static String digestAlias(String material) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(parse(material).getEncoded()));
    }

    private static String withCorruptedBody(String material) {
        int bodyStart = material.indexOf('\n') + 1;
        return material.substring(0, bodyStart + 10) + "!" + material.substring(bodyStart + 10);
    }

    private static String withoutEndLine(String material) {
        return material.substring(0, material.indexOf("-----END "));
    }

    private static String fixture(String name) throws IOException {
        try (InputStream resource = HarmonyPemKeyStoreTest.class.getResourceAsStream(name)) {
            assertNotNull(resource, "the fixture " + name + " must be on the test classpath");
            return new String(resource.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }
}

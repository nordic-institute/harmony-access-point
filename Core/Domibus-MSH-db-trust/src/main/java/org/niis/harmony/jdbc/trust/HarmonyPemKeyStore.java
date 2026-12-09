package org.niis.harmony.jdbc.trust;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStoreException;
import java.security.KeyStoreSpi;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Read-only key store over a PEM file of X.509 certificates. The file is the
 * operator's own CA material, named on the JDBC URL and opened by the driver,
 * which reads it again for every new connection. The store accepts certificate
 * blocks and nothing else, refuses the whole input when it meets any other
 * block, and names the fault in the message so an operator reads what is wrong
 * with the file rather than a decoding failure from inside the handshake. Each
 * certificate is filed under the lower-case hexadecimal SHA-256 of its encoded
 * form, which makes the alias a property of the material and never of the order
 * it was written in. Every mutation is refused.
 */
public final class HarmonyPemKeyStore extends KeyStoreSpi {

    private static final String BEGIN_PREFIX = "-----BEGIN ";
    private static final String DASHES = "-----";

    private Map<String, X509Certificate> entries = Map.of();
    private Instant loadedAt;

    @Override
    public void engineLoad(InputStream stream, char[] password)
            throws IOException, NoSuchAlgorithmException, CertificateException {
        if (password != null && password.length > 0) {
            throw new IOException("HARMONY_PEM does not accept a password");
        }
        if (stream == null) {
            throw new IOException("HARMONY_PEM needs an input stream");
        }
        byte[] material = stream.readAllBytes();
        if (material.length == 0) {
            throw new IOException("HARMONY_PEM input is empty");
        }
        entries = Collections.unmodifiableMap(readCertificates(new String(material, StandardCharsets.ISO_8859_1)));
        loadedAt = Instant.now();
    }

    private Map<String, X509Certificate> readCertificates(String text)
            throws IOException, NoSuchAlgorithmException, CertificateException {
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        Map<String, X509Certificate> found = new LinkedHashMap<>();
        int cursor = 0;
        for (int begin = text.indexOf(BEGIN_PREFIX, cursor); begin >= 0; begin = text.indexOf(BEGIN_PREFIX, cursor)) {
            int labelStart = begin + BEGIN_PREFIX.length();
            int labelEnd = text.indexOf(DASHES, labelStart);
            if (labelEnd < 0) {
                throw new IOException("HARMONY_PEM input has a malformed BEGIN line");
            }
            String label = text.substring(labelStart, labelEnd);
            if (!"CERTIFICATE".equals(label)) {
                throw new IOException("HARMONY_PEM accepts certificate blocks only, found BEGIN " + label);
            }
            String endMarker = DASHES + "END " + label + DASHES;
            int endStart = text.indexOf(endMarker, labelEnd + DASHES.length());
            if (endStart < 0) {
                throw new IOException("HARMONY_PEM input has a certificate block without its END line");
            }
            cursor = endStart + endMarker.length();
            byte[] block = text.substring(begin, cursor).getBytes(StandardCharsets.ISO_8859_1);
            Certificate parsed = factory.generateCertificate(new ByteArrayInputStream(block));
            if (!(parsed instanceof X509Certificate certificate)) {
                throw new CertificateException("HARMONY_PEM parsed a certificate that is not X.509");
            }
            found.putIfAbsent(HexFormat.of().formatHex(digest.digest(certificate.getEncoded())), certificate);
        }
        if (found.isEmpty()) {
            throw new IOException("HARMONY_PEM input contains no certificate block");
        }
        return found;
    }

    @Override
    public Certificate engineGetCertificate(String alias) {
        return entries.get(alias);
    }

    @Override
    public String engineGetCertificateAlias(Certificate certificate) {
        for (Map.Entry<String, X509Certificate> entry : entries.entrySet()) {
            if (entry.getValue().equals(certificate)) {
                return entry.getKey();
            }
        }
        return null;
    }

    @Override
    public Enumeration<String> engineAliases() {
        return Collections.enumeration(entries.keySet());
    }

    @Override
    public boolean engineContainsAlias(String alias) {
        return entries.containsKey(alias);
    }

    @Override
    public int engineSize() {
        return entries.size();
    }

    @Override
    public boolean engineIsCertificateEntry(String alias) {
        return entries.containsKey(alias);
    }

    @Override
    public boolean engineIsKeyEntry(String alias) {
        return false;
    }

    @Override
    public Key engineGetKey(String alias, char[] password) throws NoSuchAlgorithmException, UnrecoverableKeyException {
        return null;
    }

    @Override
    public Certificate[] engineGetCertificateChain(String alias) {
        return null;
    }

    @Override
    public Date engineGetCreationDate(String alias) {
        if (loadedAt == null || !entries.containsKey(alias)) {
            return null;
        }
        return Date.from(loadedAt);
    }

    @Override
    public void engineSetKeyEntry(String alias, Key key, char[] password, Certificate[] chain) throws KeyStoreException {
        throw new KeyStoreException("HARMONY_PEM is read-only");
    }

    @Override
    public void engineSetKeyEntry(String alias, byte[] key, Certificate[] chain) throws KeyStoreException {
        throw new KeyStoreException("HARMONY_PEM is read-only");
    }

    @Override
    public void engineSetCertificateEntry(String alias, Certificate certificate) throws KeyStoreException {
        throw new KeyStoreException("HARMONY_PEM is read-only");
    }

    @Override
    public void engineDeleteEntry(String alias) throws KeyStoreException {
        throw new KeyStoreException("HARMONY_PEM is read-only");
    }

    @Override
    public void engineStore(OutputStream stream, char[] password) throws IOException {
        throw new IOException("HARMONY_PEM is read-only");
    }
}

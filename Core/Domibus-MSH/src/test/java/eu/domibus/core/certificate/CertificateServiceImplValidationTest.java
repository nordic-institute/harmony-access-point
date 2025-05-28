package eu.domibus.core.certificate;

import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Created by Ionut Breaz on 23-May-2025.
 */
public class CertificateServiceImplValidationTest {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CertificateServiceImplValidationTest.class);

    @Test
    public void testCheckDuplicateSubjectKeyIdentifiers() {
        // Prepare test data

        // Create entries with same SKI
        TrustStoreEntry entry0 = new TrustStoreEntry();
        entry0.setName("cert0");
        entry0.setSubjectKeyIdentifier("SKI123");

        TrustStoreEntry entry1 = new TrustStoreEntry();
        entry1.setName("cert1");
        entry1.setSubjectKeyIdentifier("SKI123");

        TrustStoreEntry entry2 = new TrustStoreEntry();
        entry2.setName("cert2");
        entry2.setSubjectKeyIdentifier("SKI123");

        // Create entry with different SKI
        TrustStoreEntry entry3 = new TrustStoreEntry();
        entry3.setName("cert3");
        entry3.setSubjectKeyIdentifier("SKI456");

        // Create entry with null SKI
        TrustStoreEntry entry4 = new TrustStoreEntry();
        entry4.setName("cert4");
        entry4.setSubjectKeyIdentifier(null);

        List<TrustStoreEntry> storeEntries = new ArrayList<>(Arrays.asList(entry0, entry1, entry2, entry3, entry4));

        // Execute method
        CertificateServiceImpl.checkDuplicateSubjectKeyIdentifiers(storeEntries);

        // Verify results
        assertEquals(1, entry0.getErrors().size());
        assertEquals("Duplicate Subject Key Identifier found in certificate(s): cert1, cert2", entry0.getErrors().get(0));

        assertEquals(1, entry1.getErrors().size());
        assertEquals("Duplicate Subject Key Identifier found in certificate(s): cert0, cert2", entry1.getErrors().get(0));

        assertEquals(1, entry2.getErrors().size());
        assertEquals("Duplicate Subject Key Identifier found in certificate(s): cert0, cert1", entry2.getErrors().get(0));

        assertTrue(entry3.getErrors() == null || entry3.getErrors().isEmpty());
        assertTrue(entry4.getErrors() == null || entry4.getErrors().isEmpty());
    }

    @Test
    public void testCheckDuplicateIssuerAndSerial() {
        // Prepare test data

        // Create entries with the same issuer and serial
        TrustStoreEntry entry0 = createTrustStoreEntry("cert0", "CN=Issuer1", "1234");
        TrustStoreEntry entry1 = createTrustStoreEntry("cert1", "CN=Issuer1", "1234");
        TrustStoreEntry entry2 = createTrustStoreEntry("cert2", "CN=Issuer1", "1234");

        // Create entry with no duplication issuer and serial
        TrustStoreEntry entry3 = createTrustStoreEntry("cert3", "CN=Issuer1", "6789");
        TrustStoreEntry entry4 = createTrustStoreEntry("cert4", "CN=Issuer4", "1234");


        List<TrustStoreEntry> storeEntries = new ArrayList<>(Arrays.asList(entry0, entry1, entry2, entry3, entry4));

        // Execute method
        CertificateServiceImpl.checkDuplicateIssuerAndSerial(storeEntries);

        assertEquals(1, entry0.getErrors().size());
        assertEquals("Duplicate Issuer and Serial Number found in certificate(s): cert1, cert2", entry0.getErrors().get(0));

        assertEquals(1, entry1.getErrors().size());
        assertEquals("Duplicate Issuer and Serial Number found in certificate(s): cert0, cert2", entry1.getErrors().get(0));

        assertEquals(1, entry2.getErrors().size());
        assertEquals("Duplicate Issuer and Serial Number found in certificate(s): cert0, cert1", entry2.getErrors().get(0));

        assertTrue(entry3.getErrors() == null || entry3.getErrors().isEmpty());
        assertTrue(entry4.getErrors() == null || entry4.getErrors().isEmpty());
    }

    private TrustStoreEntry createTrustStoreEntry(String name, String issuer, String serialNumber) {
        TrustStoreEntry entry = new TrustStoreEntry();
        entry.setName(name);
        entry.setIssuer(issuer);
        entry.setSerialNumber(serialNumber);
        return entry;
    }

}

package eu.domibus.core.certificate;

import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Created by Ionut Breaz on 23-May-2025.
 */
public class CertificateServiceImplValidationTest {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CertificateServiceImplValidationTest.class);

    @Test
    void checkCertificateExpiration_WithNullEntry_ShouldReturnWithoutError() {
        // Act
        CertificateServiceImpl.checkCertificateExpiration(null);
        // No assertion needed - we're just verifying it doesn't throw an exception
    }

    @Test
    void checkCertificateExpiration_WithNullValidUntil_ShouldReturnWithoutError() {
        // Arrange
        TrustStoreEntry entry = new TrustStoreEntry();
        entry.setValidUntil(null);

        // Act
        CertificateServiceImpl.checkCertificateExpiration(entry);

        // Assert
        Assertions.assertNull(entry.getErrors());
    }

    @Test
    void checkCertificateExpiration_WithExpiredCertificate_ShouldAddExpiredError() {
        // Arrange
        TrustStoreEntry entry = new TrustStoreEntry();
        Date pastDate = Date.from(Instant.now().minus(1, ChronoUnit.DAYS));
        entry.setValidUntil(pastDate);

        // Act
        CertificateServiceImpl.checkCertificateExpiration(entry);

        // Assert
        Assertions.assertNotNull(entry.getErrors());
        assertEquals(1, entry.getErrors().size());
        assertTrue(entry.getErrors().get(0).contains("Certificate expired on"));
    }

    @Test
    void checkCertificateExpiration_WithSoonToExpireCertificate_ShouldAddWarning() {
        // Arrange
        TrustStoreEntry entry = new TrustStoreEntry();
        entry.setCertificateExpiryAlertDays(30);
        Date futureDate = Date.from(Instant.now().plus(2, ChronoUnit.DAYS));
        entry.setValidUntil(futureDate);

        // Act
        CertificateServiceImpl.checkCertificateExpiration(entry);

        // Assert
        Assertions.assertNotNull(entry.getErrors());
        assertEquals(1, entry.getErrors().size());
        assertTrue(entry.getErrors().get(0).contains("Certificate will expire on"));
    }

    @Test
    void checkCertificateExpiration_WithValidCertificate_ShouldNotAddErrors() {
        // Arrange
        TrustStoreEntry entry = new TrustStoreEntry();
        entry.setCertificateExpiryAlertDays(30);
        Date farFutureDate = Date.from(Instant.now().plus(60, ChronoUnit.DAYS));
        entry.setValidUntil(farFutureDate);

        // Act
        CertificateServiceImpl.checkCertificateExpiration(entry);

        // Assert
        assertTrue(entry.getErrors() == null || entry.getErrors().isEmpty());
    }

    @Test
    void checkCertificateExpiration_WithExistingErrors_ShouldAppendNewError() {
        // Arrange
        TrustStoreEntry entry = new TrustStoreEntry();
        List<String> existingErrors = new ArrayList<>();
        existingErrors.add("Existing error");
        entry.setErrors(existingErrors);
        Date pastDate = Date.from(Instant.now().minus(1, ChronoUnit.DAYS));
        entry.setValidUntil(pastDate);

        // Act
        CertificateServiceImpl.checkCertificateExpiration(entry);

        // Assert
        Assertions.assertNotNull(entry.getErrors());
        assertEquals(2, entry.getErrors().size());
        assertEquals("Existing error", entry.getErrors().get(0));
        assertTrue(entry.getErrors().get(1).contains("Certificate expired on"));
    }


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
        TrustStoreEntry entry0 = createTrustStoreEntry("cert0","CN=Issuer1", "1234");
        TrustStoreEntry entry1 = createTrustStoreEntry("cert1","CN=Issuer1", "1234");
        TrustStoreEntry entry2 = createTrustStoreEntry("cert2","CN=Issuer1", "1234");

        // Create entry with no duplication issuer and serial
        TrustStoreEntry entry3 = createTrustStoreEntry("cert3","CN=Issuer1", "6789");
        TrustStoreEntry entry4 = createTrustStoreEntry("cert4","CN=Issuer4", "1234");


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

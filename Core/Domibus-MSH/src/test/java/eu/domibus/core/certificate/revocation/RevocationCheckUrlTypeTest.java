package eu.domibus.core.certificate.revocation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author G. Maier
 * @since 5.2
 */
public class RevocationCheckUrlTypeTest {

    @Test
    void testCanHandleURL() {
        assertTrue(RevocationCheckUrlType.FILE.canHandleURL("file:///path/to/file"));
        assertTrue(RevocationCheckUrlType.FILE.canHandleURL("file:/path/to/file"));
        assertTrue(RevocationCheckUrlType.FILE.canHandleURL("file://path/to/file"));
        assertFalse(RevocationCheckUrlType.FILE.canHandleURL("ftp://path/to/file"));
        assertFalse(RevocationCheckUrlType.FILE.canHandleURL("file:\\path/to/file"));
    }
}
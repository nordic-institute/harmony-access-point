package eu.domibus.core.certificate.revocation;

import junit.framework.TestCase;
import org.junit.Test;

/**
 * @author G. Maier
 * @since 5.2
 */
public class RevocationCheckUrlTypeTest extends TestCase {

    @Test
    public void testCanHandleURL() {
        assertTrue(RevocationCheckUrlType.FILE.canHandleURL("file:///path/to/file"));
        assertTrue(RevocationCheckUrlType.FILE.canHandleURL("file:/path/to/file"));
        assertTrue(RevocationCheckUrlType.FILE.canHandleURL("file://path/to/file"));
        assertFalse(RevocationCheckUrlType.FILE.canHandleURL("ftp://path/to/file"));
        assertFalse(RevocationCheckUrlType.FILE.canHandleURL("file:\\path/to/file"));
    }
}
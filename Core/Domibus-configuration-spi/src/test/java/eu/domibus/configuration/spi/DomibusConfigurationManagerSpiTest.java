package eu.domibus.configuration.spi;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomibusConfigurationManagerSpiTest {

    private final ProviderWithoutCreation providerWithoutCreation = new ProviderWithoutCreation();

    @Test
    void theDefaultCreationRefusesTheCapabilityAndStillClosesWhatItWasHanded() {
        ClosingRecorder closingCleanly = new ClosingRecorder(null);
        IOException closeFailure = new IOException("the stream would not close");
        ClosingRecorder failingToClose = new ClosingRecorder(closeFailure);

        DomibusConfigurationManagerSpiException refusal = assertThrows(
                DomibusConfigurationManagerSpiException.class,
                () -> providerWithoutCreation.createResource(resource(closingCleanly)));
        DomibusConfigurationManagerSpiException refusalOverAFailingClose = assertThrows(
                DomibusConfigurationManagerSpiException.class,
                () -> providerWithoutCreation.createResource(resource(failingToClose)));

        assertTrue(closingCleanly.closed);
        assertTrue(failingToClose.closed);
        assertEquals(0, refusal.getSuppressed().length);
        assertEquals(1, refusalOverAFailingClose.getSuppressed().length);
        assertSame(closeFailure, refusalOverAFailingClose.getSuppressed()[0]);

        // the refusal is the whole answer: a capability the provider does not have is never
        // quietly served by replacing instead, which is the difference between creating and
        // overwriting and the reason this default refuses rather than delegating
        assertEquals(0, providerWithoutCreation.replacementsAttempted,
                "the default creation must not fall back to storeResource");
    }

    private static DomibusResource resource(InputStream content) {
        return new DomibusResource("encrypted.key", "encryptedKey", "/security/encrypted.key",
                "/security", content, Instant.EPOCH);
    }

    /** An input stream that records its close and can fail it. */
    private static final class ClosingRecorder extends ByteArrayInputStream {

        private final IOException closeFailure;

        private boolean closed;

        private ClosingRecorder(IOException closeFailure) {
            super(new byte[0]);
            this.closeFailure = closeFailure;
        }

        @Override
        public void close() throws IOException {
            closed = true;
            if (closeFailure != null) {
                throw closeFailure;
            }
        }
    }

    /**
     * A provider from before the creation capability existed. Every other operation is out of this
     * case's scope and says so rather than pretending to work.
     */
    private static final class ProviderWithoutCreation implements DomibusConfigurationManagerSpi {

        @Override
        public String getName() {
            return "WithoutCreation";
        }

        @Override
        public void initialize() {
            throw new UnsupportedOperationException();
        }

        @Override
        public DomibusResource getResource(String location, String description) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean exists(String location) {
            throw new UnsupportedOperationException();
        }

        private int replacementsAttempted;

        @Override
        public void storeResource(DomibusResource domibusResource) {
            replacementsAttempted++;
        }

        @Override
        public void deleteResource(DomibusResource domibusResource) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void backupResource(DomibusResource domibusResource, String location) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<String> getDomains() {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<DomibusResource> findFiles(String parent,
                                               String pattern,
                                               SearchStrategy searchStrategy,
                                               List<String> excludeIfContaining,
                                               String description) {
            throw new UnsupportedOperationException();
        }
    }
}

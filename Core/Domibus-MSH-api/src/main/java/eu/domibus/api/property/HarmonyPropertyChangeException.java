package eu.domibus.api.property;

import org.apache.commons.lang3.exception.ExceptionUtils;

/**
 * A property change that a change listener rejected, reported with what became of the stored row.
 *
 * <p>It replaces the rejection the listeners raised instead of wrapping it, so a caller that reads
 * the immediate cause finds what it would find without the compensation: the failure the listener
 * threw, or the rejection itself when it carries no cause. A rejection that is replaced stays
 * attached as suppressed, with its own message, stack and suppressed failures. Its message is the
 * deepest reason followed by the outcome, so a handler that reports the reason alone still reads it.
 *
 * <p>The outcome is about the stored row only. Listeners that already applied the value, caches,
 * a secret the Vault holds and the other nodes are outside it.
 */
public class HarmonyPropertyChangeException extends DomibusPropertyException {

    /** What the compensation did to the stored row the rejected change left. */
    public enum Outcome {
        /** The row holds again what it held before the change. */
        RESTORED(" (previous value restored)"),
        /** A later change moved the row, so the compensation left it alone. */
        SKIPPED(" (a later change was found, nothing restored)"),
        /** The restoration failed, or the value lives where the compensation does not reach. */
        UNCONFIRMED(" (restoration failed or unconfirmed, inspect the stored value)");

        private final String messageSuffix;

        Outcome(String messageSuffix) {
            this.messageSuffix = messageSuffix;
        }
    }

    private final String propertyName;
    private final String domainCode;
    private final Outcome outcome;

    /**
     * @param domainCode the domain the change ran on, null for a global or super property
     * @param rejection  the rejection the change listeners raised
     */
    public HarmonyPropertyChangeException(String propertyName, String domainCode, Outcome outcome,
                                          DomibusPropertyException rejection) {
        super(reason(rejection) + outcome.messageSuffix, rejection.getCause() == null ? rejection : rejection.getCause());
        this.propertyName = propertyName;
        this.domainCode = domainCode;
        this.outcome = outcome;
        if (rejection.getCause() != null) {
            addSuppressed(rejection);
        }
    }

    private static String reason(DomibusPropertyException rejection) {
        Throwable rootCause = ExceptionUtils.getRootCause(rejection);
        return rootCause == null || rootCause.getMessage() == null ? rejection.getMessage() : rootCause.getMessage();
    }

    public String getPropertyName() {
        return propertyName;
    }

    /** The domain the change ran on, null for a global or super property. */
    public String getDomainCode() {
        return domainCode;
    }

    public Outcome getOutcome() {
        return outcome;
    }
}

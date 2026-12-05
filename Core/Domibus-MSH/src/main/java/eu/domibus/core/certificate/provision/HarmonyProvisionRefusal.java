package eu.domibus.core.certificate.provision;

/**
 * A refusal of the TLS provisioning run or of the identity admission. The node does not start: the
 * remediation is an operator decision and guessing one would either destroy material or serve a
 * broken identity.
 */
public class HarmonyProvisionRefusal extends RuntimeException {

    /** The material condition that prevents the provisioning run from continuing. */
    public enum Reason {
        /**
         * The database records a completed identity establishment whose material is no longer
         * there.
         */
        IDENTITY_MATERIAL_LOST,
        /** The selected password does not open a store that exists, or is empty for one about to be created. */
        STORE_PASSWORD_REJECTED,
        /**
         * The password of a store about to be created carries characters outside printable ASCII,
         * refused whatever the store format.
         */
        STORE_PASSWORD_NOT_ASCII,
        /**
         * A store file, its location or the password file beside it exists but cannot be read, parsed
         * or used as a store: a file fault, not a password fault.
         */
        STORE_UNREADABLE,
        /** The private key of the identity keystore does not open under the settled key password. */
        KEY_ENTRY_PASSWORD_REJECTED,
        /** A keystore is about to be generated and no certificate subject was passed for it. */
        CERTIFICATE_SUBJECT_MISSING
    }

    private final Reason reason;

    public HarmonyProvisionRefusal(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}

package eu.domibus.api.property;

/**
 * Refusal of a write or reset against a property the console may not change: a feed in the
 * deployment environment outranks the store, so the edit could never take effect, or the
 * deployment owns the setting outright. It is rejected loudly instead of silently ignored.
 * Crosses layers as its parent does (the admin REST maps it to 409, the plugin-facing property
 * service propagates it), carrying the structured lock fields.
 *
 * <p>Two carriers, two audiences, and the split is deliberate. The message is the diagnostic: it
 * states the fact and nothing else, and it serves the logs and the clients that have no renderer,
 * such as the plugin-facing API. The structured fields are the source for clients that do have
 * one, and those are the only place where the wording an operator reads is composed, because the
 * right sentence depends on the screen the operator is on and on choices only the client knows.
 * No remediation belongs in the message: the same lock is remedied differently depending on what
 * it governs.
 *
 * <p>Two facts travel separately. The reason says why this request is refused, the strongest
 * first: a deployment-owned setting is never editable here, and otherwise a declaration governs
 * the value. The edit-refused reason names the permanent restriction, if any, independently of
 * the declaration that may also be present: it survives the removal of a governing variable.
 */
public class HarmonyPropertyLockedException extends DomibusPropertyException {

    /**
     * Why the console may not change the property. When several apply, the strongest is reported.
     */
    public enum Reason {
        /** A feed in the deployment environment governs the value. */
        DECLARED,
        /** The deployment owns the setting: never editable here, whatever the environment says. */
        DEPLOYMENT_ONLY,
        /**
         * The platform governs the value through the resource it belongs to: the store the
         * connector opens, whose credential the platform serves to every consumer of it.
         */
        PLATFORM_RESOURCE
    }

    private final String propertyName;
    private final String lockedByChannel;
    private final String lockedByVariable;
    private final Reason reason;
    private final String editRefusedReason;

    public HarmonyPropertyLockedException(String propertyName, String lockedByChannel, String lockedByVariable,
                                          Reason reason, String editRefusedReason) {
        super(message(propertyName, lockedByChannel, lockedByVariable, reason));
        this.propertyName = propertyName;
        this.lockedByChannel = lockedByChannel;
        this.lockedByVariable = lockedByVariable;
        this.reason = reason;
        this.editRefusedReason = editRefusedReason;
    }

    /**
     * The same refusal for a subject that is not a property, under the stated reason: a store
     * write the platform's resource refuses, or a property change that would contradict that
     * resource. The caller states the fact in its own words, because the sentence the property
     * constructors compose is about a property and would misname this subject.
     */
    public HarmonyPropertyLockedException(Reason reason, String subjectName, String lockedByChannel,
                                          String lockedByVariable, String message) {
        super(message);
        this.propertyName = subjectName;
        this.lockedByChannel = lockedByChannel;
        this.lockedByVariable = lockedByVariable;
        this.reason = reason;
        this.editRefusedReason = null;
    }

    private static String message(String propertyName, String lockedByChannel, String lockedByVariable, Reason reason) {
        String feed = lockedByChannel == null ? ""
                : " (channel [" + lockedByChannel + "], variable [" + lockedByVariable + "])";
        return switch (reason) {
            case DEPLOYMENT_ONLY -> "Property [" + propertyName + "] is managed in the deployment configuration" + feed + ".";
            case PLATFORM_RESOURCE -> "Property [" + propertyName
                    + "] is governed by the platform through the connector store at [" + lockedByVariable + "].";
            case DECLARED -> "Property [" + propertyName + "] is managed by the deployment environment" + feed + ".";
        };
    }

    public String getPropertyName() {
        return propertyName;
    }

    public String getLockedByChannel() {
        return lockedByChannel;
    }

    public String getLockedByVariable() {
        return lockedByVariable;
    }

    public Reason getReason() {
        return reason;
    }

    /** The common diagnostic tail, after the refusing route names its operation. */
    public String logDescription() {
        return "[" + propertyName + "] is locked [" + reason + "] by channel [" + lockedByChannel
                + "] through variable [" + lockedByVariable + "]";
    }

    /** The permanent restriction the console reports, null when only a declaration locks the property. */
    public String getEditRefusedReason() {
        return editRefusedReason;
    }
}

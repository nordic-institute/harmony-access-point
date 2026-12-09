package eu.domibus.core.property;

import eu.domibus.api.property.DomibusPropertyException;

/**
 * Refuses a generic edit or reset of a store password the application holds custody of. The
 * value in the configuration is what opens the store on disk, so rewriting it alone leaves the
 * application unable to open its own material at the next start, far from this request. The
 * password changes with the store, through the upload routes that re-key it.
 *
 * <p>This is not a configuration lock. Nothing outranks the console here: the material has
 * another owner, and the way to change the password is to change the store beside it.
 */
public class HarmonyPropertyCustodyException extends DomibusPropertyException {

    /** The restriction the console reports for a property under custody. */
    public static final String EDIT_REFUSED_REASON = "CUSTODY";

    private final String propertyName;

    public HarmonyPropertyCustodyException(String propertyName) {
        super("Property [" + propertyName + "] is the password of a store the application holds custody of,"
                + " so it cannot be changed through the administration console: upload the store to change it.");
        this.propertyName = propertyName;
    }

    public String getPropertyName() {
        return propertyName;
    }
}

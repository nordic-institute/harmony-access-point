package eu.domibus.api.property;

/**
 * @author Ion Perpegel
 * @since 4.1.1
 *
 * REST service class for getting the current value of a domibus property along with its metadata
 */
public class DomibusProperty {
    private String value;

    private String usedValue;

    private boolean locked;

    private String lockedByChannel;

    private String lockedByVariable;

    private String lockReason;

    private String editRefusedReason;

    private boolean hasStoreRow;

    private DomibusPropertyMetadata metadata;

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getUsedValue() {
        return usedValue;
    }

    public void setUsedValue(String usedValue) {
        this.usedValue = usedValue;
    }

    public boolean isLocked() {
        return locked;
    }

    public void setLocked(boolean locked) {
        this.locked = locked;
    }

    public String getLockedByChannel() {
        return lockedByChannel;
    }

    public void setLockedByChannel(String lockedByChannel) {
        this.lockedByChannel = lockedByChannel;
    }

    public String getLockedByVariable() {
        return lockedByVariable;
    }

    public void setLockedByVariable(String lockedByVariable) {
        this.lockedByVariable = lockedByVariable;
    }

    public String getLockReason() {
        return lockReason;
    }

    public void setLockReason(String lockReason) {
        this.lockReason = lockReason;
    }

    public String getEditRefusedReason() {
        return editRefusedReason;
    }

    public void setEditRefusedReason(String editRefusedReason) {
        this.editRefusedReason = editRefusedReason;
    }

    public boolean isHasStoreRow() {
        return hasStoreRow;
    }

    public void setHasStoreRow(boolean hasStoreRow) {
        this.hasStoreRow = hasStoreRow;
    }

    public DomibusPropertyMetadata getMetadata() {
        return metadata;
    }

    public void setMetadata(DomibusPropertyMetadata metadata) {
        this.metadata = metadata;
    }
}

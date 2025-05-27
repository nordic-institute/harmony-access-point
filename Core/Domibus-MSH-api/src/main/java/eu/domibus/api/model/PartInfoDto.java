package eu.domibus.api.model;

public class PartInfoDto {

    protected Long entityId;
    protected String fileName;
    protected String payloadSpiIdentifier;

    public PartInfoDto(Long entityId, String fileName, String payloadSpiIdentifier) {
        this.entityId = entityId;
        this.fileName = fileName;
        this.payloadSpiIdentifier = payloadSpiIdentifier;
    }

    public String getFileName() {
        return fileName;
    }

    public String getPayloadSpiIdentifier() {
        return payloadSpiIdentifier;
    }

    public Long getEntityId() {
        return entityId;
    }
}

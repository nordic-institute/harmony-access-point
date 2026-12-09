package eu.domibus.ext.domain;

import io.swagger.v3.oas.annotations.media.Schema;

import java.io.Serializable;

/**
 * @author Ionut Breaz
 * @since 5.2
 */
@Schema(description = "Search criteria with date + hour (hour is optional)")
public class RestoreFailedMessagesCriteriaRO implements Serializable {

    @Schema(description = "Date and hour to start the search criteria", type = "string", pattern = "([0-9]{4})-(?:[0-9]{2})-([0-9]{2})(T([0-9]{2})H)?", required = true, example = "2022-01-31T20H")
    private String toDate;

    @Schema(description = "Date and hour to end the search criteria (excluded)", type = "string", pattern = "([0-9]{4})-(?:[0-9]{2})-([0-9]{2})(T([0-9]{2})H)?", required = true, example = "2022-01-31T13H")
    private String fromDate;

    @Schema(description = "Filter by From Party ID", example = "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C3")
    private String fromPartyId;

    @Schema(description = "Filter by To Party ID", example = "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C4")
    private String toPartyId;

    @Schema(description = "Filter by Processing Type (PUSH or PULL)", example = "PUSH")
    private String processingType;

    public String getToDate() {
        return toDate;
    }

    public void setToDate(String toDate) {
        this.toDate = toDate;
    }

    public String getFromDate() {
        return fromDate;
    }

    public void setFromDate(String fromDate) {
        this.fromDate = fromDate;
    }

    public String getFromPartyId() {
        return fromPartyId;
    }

    public void setFromPartyId(String fromPartyId) {
        this.fromPartyId = fromPartyId;
    }

    public String getToPartyId() {
        return toPartyId;
    }

    public void setToPartyId(String toPartyId) {
        this.toPartyId = toPartyId;
    }

    public String getProcessingType() {
        return processingType;
    }

    public void setProcessingType(String processingType) {
        this.processingType = processingType;
    }
}


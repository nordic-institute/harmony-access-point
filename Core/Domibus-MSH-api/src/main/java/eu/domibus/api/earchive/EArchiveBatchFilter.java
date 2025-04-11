package eu.domibus.api.earchive;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * @author Joze Rihtarsic
 * @since 5.0
 */
public class EArchiveBatchFilter {

    List<EArchiveRequestType> requestTypes;
    Date startDate;
    Date endDate;
    Long messageStartId;
    Long messageEndId;
    Integer pageStart;
    Integer pageSize;
    List<EArchiveBatchStatus> statusList;
    Boolean includeReExportedBatches;
    Boolean includeDeletedBatches;

    public EArchiveBatchFilter() {
    }

    public EArchiveBatchFilter(List<EArchiveRequestType> requestTypes, Date startDate, Date endDate, Integer pageStart, Integer pageSize) {
        this(new ArrayList<>(), requestTypes, startDate, endDate, null, null, null, pageStart, pageSize, false);
    }

    public EArchiveBatchFilter(List<EArchiveBatchStatus> statusList, List<EArchiveRequestType> requestTypes, Date startDate, Date endDate, Long messageStartId, Long messageEndId, Boolean includeReExportedBatches, Integer pageStart, Integer pageSize, Boolean includeDeletedBatches) {
        this.requestTypes = requestTypes;
        this.startDate = startDate;
        this.endDate = endDate;
        this.messageStartId = messageStartId;
        this.messageEndId = messageEndId;
        this.pageStart = pageStart;
        this.pageSize = pageSize;
        this.statusList = statusList;
        this.includeReExportedBatches = includeReExportedBatches;
        this.includeDeletedBatches = includeDeletedBatches;
    }

    public Boolean getIncludeReExportedBatches() {
        return includeReExportedBatches;
    }

    public EArchiveBatchFilter setIncludeReExportedBatches(Boolean includeReExportedBatches) {
        this.includeReExportedBatches = includeReExportedBatches;
        return this;
    }

    public Boolean getIncludeDeletedBatches() {
        return includeDeletedBatches;
    }

    public EArchiveBatchFilter setIncludeDeletedBatches(Boolean includeDeletedBatches) {
        this.includeDeletedBatches = includeDeletedBatches;
        return this;
    }

    public List<EArchiveRequestType> getRequestTypes() {
        if (requestTypes ==null){
            requestTypes = new ArrayList<>();
        }
        return requestTypes;
    }

    public Date getStartDate() {
        return startDate;
    }

    public EArchiveBatchFilter setStartDate(Date startDate) {
        this.startDate = startDate;
        return this;
    }

    public Date getEndDate() {
        return endDate;
    }

    public EArchiveBatchFilter setEndDate(Date endDate) {
        this.endDate = endDate;
        return this;
    }

    public Integer getPageStart() {
        return pageStart;
    }

    public EArchiveBatchFilter setPageStart(Integer pageStart) {
        this.pageStart = pageStart;
        return this;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public EArchiveBatchFilter setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
        return this;
    }

    public Long getMessageStarId() {
        return messageStartId;
    }

    public EArchiveBatchFilter setMessageStartId(Long messageStartDate) {
        this.messageStartId = messageStartDate;
        return this;
    }

    public Long getMessageEndId() {
        return messageEndId;
    }

    public EArchiveBatchFilter setMessageEndId(Long messageEndDate) {
        this.messageEndId = messageEndDate;
        return this;
    }

    public List<EArchiveBatchStatus> getStatusList() {
        if (statusList == null) {
            statusList = new ArrayList<>();
        }
        return statusList;
    }

    @Override
    public String toString() {
        return "EArchiveBatchFilter{" +
                "requestTypes=" + requestTypes +
                ", startDate=" + startDate +
                ", endDate=" + endDate +
                ", messageStartId=" + messageStartId +
                ", messageEndId=" + messageEndId +
                ", pageStart=" + pageStart +
                ", pageSize=" + pageSize +
                ", statusList=" + statusList +
                ", includeReExportedBatches=" + includeReExportedBatches +
                ", includeDeletedBatches=" + includeDeletedBatches +
                '}';
    }
}

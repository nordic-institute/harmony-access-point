package eu.domibus.web.rest.ro;

import eu.domibus.api.model.*;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * @author Tiago Miguel
 * @since 3.3
 */
public class MessageLogResultRO implements Serializable {

    private Map<String, Object> filter; //NOSONAR
    private List<MessageLogRO> messageLogEntries;

    private MSHRole[] mshRoles;
    private MessageType[] msgTypes;
    private ProcessingType[] processingTypes;
    private MessageStatus[] msgStatus;
    private NotificationStatus[] notifStatus;

    private Long count;
    private boolean estimatedCount;
    private Integer page;
    private Integer pageSize;

    public Map<String, Object> getFilter() {
        return filter;
    }

    public void setFilter(Map<String, Object> filter) {
        this.filter = filter;
    }

    public List<MessageLogRO> getMessageLogEntries() {
        return messageLogEntries;
    }

    public void setMessageLogEntries(List<MessageLogRO> messageLogEntries) {
        this.messageLogEntries = messageLogEntries;
    }

    public MSHRole[] getMshRoles() {
        return mshRoles;
    }

    public void setMshRoles(MSHRole[] mshRoles) {
        this.mshRoles = mshRoles;
    }

    public MessageType[] getMsgTypes() {
        return msgTypes;
    }

    public void setMsgTypes(MessageType[] msgTypes) {
        this.msgTypes = msgTypes;
    }


    public ProcessingType[] getProcessingTypes() {
        return processingTypes;
    }

    public void setProcessingTypes(ProcessingType[] processingTypes) {
        this.processingTypes = processingTypes;
    }


    public MessageStatus[] getMsgStatus() {
        return msgStatus;
    }

    public void setMsgStatus(MessageStatus[] msgStatus) {
        this.msgStatus = msgStatus;
    }

    public NotificationStatus[] getNotifStatus() {
        return notifStatus;
    }

    public void setNotifStatus(NotificationStatus[] notifStatus) {
        this.notifStatus = notifStatus;
    }

    public Long getCount() {
        return count;
    }

    public void setCount(Long count) {
        this.count = count;
    }

    public Integer getPage() {
        return page;
    }

    public void setPage(Integer page) {
        this.page = page;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }

    public Boolean isEstimatedCount() {
        return estimatedCount;
    }

    public void setEstimatedCount(boolean estimatedCount) {
        this.estimatedCount = estimatedCount;
    }
}

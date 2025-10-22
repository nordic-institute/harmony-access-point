package eu.domibus.ext.domain.monitoring;

import org.apache.commons.lang3.builder.ToStringBuilder;

import java.util.List;

/**
 * DTO class that stores Quartz Monitoring Service details
 *
 * @author Soumya Chandran (azhikso)
 * @since 4.2
 */
public class QuartzInfoDTO extends ServiceInfoDTO {

    private static final long serialVersionUID = 1L;

    /**
     * Quartz scheduler instances and their statuses
     */
    protected List<QuartzSchedulerDetailsDTO> quartzSchedulersInfo;

    public List<QuartzSchedulerDetailsDTO> getQuartzSchedulersInfo() {
        return quartzSchedulersInfo;
    }

    public void setQuartzSchedulersInfo(List<QuartzSchedulerDetailsDTO> quartzSchedulersInfo) {
        this.quartzSchedulersInfo = quartzSchedulersInfo;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("quartzSchedulersInfo", quartzSchedulersInfo)
                .append("name", name)
                .append("status", status)
                .toString();
    }
}

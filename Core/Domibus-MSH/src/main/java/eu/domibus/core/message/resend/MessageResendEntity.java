package eu.domibus.core.message.resend;

import eu.domibus.api.model.AbstractBaseEntity;
import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;
import org.apache.commons.lang3.builder.ToStringBuilder;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;

// TODO IB check again
@Entity
@Table(name = "TB_MESSAGES_TO_RESEND")
@NamedQueries({
@NamedQuery(name = "MessageResendEntity.findAllMessageIds",
        query = "select messageResendEntity.messageEntityId from MessageResendEntity messageResendEntity"),
    @NamedQuery(name = "MessageResendEntity.delete",
        query = "delete from MessageResendEntity messageResendEntity where messageResendEntity.messageEntityId=:MESSAGE_ENTITY_ID")
})
public class MessageResendEntity extends AbstractBaseEntity {
    @Column(name = "MESSAGE_ENTITY_ID", nullable = false)
    private long messageEntityId;

    public long getMessageEntityId() {
        return messageEntityId;
    }

    public void setMessageEntityId(long messageEntityId) {
        this.messageEntityId = messageEntityId;
    }

    @Override
    public String toString() {
        return "MessageResendEntity{" +
                "messageEntityId=" + messageEntityId +
                '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        MessageResendEntity that = (MessageResendEntity) o;
        return new EqualsBuilder()
                .appendSuper(super.equals(o))
                .append(messageEntityId, that.messageEntityId)
                .isEquals();
    }

    @Override
    public int hashCode() {
        return new HashCodeBuilder(17, 37)
                .appendSuper(super.hashCode())
                .append(messageEntityId)
                .toHashCode();
    }
}

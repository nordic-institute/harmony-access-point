package eu.domibus.core.message.resend;

import eu.domibus.api.model.AbstractBaseEntity;

import javax.persistence.*;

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
}

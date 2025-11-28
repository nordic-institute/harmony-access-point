package eu.domibus.core.message.resend;

import eu.domibus.api.model.AbstractNoGeneratedPkEntity;

import javax.persistence.*;

@Entity
@Table(name = "TB_MESSAGES_TO_RESEND")
@NamedQueries({
@NamedQuery(name = "MessageResendEntity.findAllMessageIds",
        query = "select messageResendEntity.entityId from MessageResendEntity messageResendEntity"),
@NamedQuery(name = "MessageResendEntity.delete",
        query = "delete from MessageResendEntity messageResendEntity where messageResendEntity.entityId=:ENTITY_ID")
})
public class MessageResendEntity extends AbstractNoGeneratedPkEntity {
}

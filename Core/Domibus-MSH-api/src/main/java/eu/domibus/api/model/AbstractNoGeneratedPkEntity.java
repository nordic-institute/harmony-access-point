package eu.domibus.api.model;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;

@MappedSuperclass
public class AbstractNoGeneratedPkEntity extends AbstractBaseAuditEntity implements DomibusBaseEntity {

    @Id
    @Column(name = "ID_PK")
    protected long entityId;

    @Override
    public long getEntityId() {
        return entityId;
    }

    public void setEntityId(long entityId) {
        this.entityId = entityId;
    }
}

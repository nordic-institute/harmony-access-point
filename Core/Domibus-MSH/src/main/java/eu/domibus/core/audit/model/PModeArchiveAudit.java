package eu.domibus.core.audit.model;

import eu.domibus.api.audit.envers.RevisionLogicalName;
import eu.domibus.core.audit.envers.ModificationType;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import java.util.Date;


/**
 * Entity used to track actions on the Pmode Archive download actions
 *
 * @author Soumya Chandran
 * @since 4.2
 */
@Entity
@DiscriminatorValue("Pmode Archive")
@RevisionLogicalName("Pmode Archive")
public class PModeArchiveAudit extends AbstractGenericAudit {


    public PModeArchiveAudit() {
    }

    public PModeArchiveAudit(
            final long id,
            final String userName,
            final Date revisionDate,
            final ModificationType modificationType) {
        super(String.valueOf(id), userName, revisionDate, modificationType);
    }
}

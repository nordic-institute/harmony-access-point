package eu.domibus.common.model.configuration;

import eu.domibus.api.audit.envers.RevisionLogicalName;
import eu.domibus.api.model.AbstractBaseEntity;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.hibernate.envers.Audited;
import org.hibernate.envers.NotAudited;

import jakarta.persistence.*;
import jakarta.xml.bind.annotation.*;
import java.util.HashSet;
import java.util.Set;

/**
 * @author Christian Koch, Stefan Mueller
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "", propOrder = {

})
@Entity
@Table(name = "TB_PM_CONFIGURATION")
@XmlRootElement(name = "configuration")
@NamedQueries({@NamedQuery(name = "Configuration.count", query = "SELECT COUNT(c.entityId) FROM Configuration c"), @NamedQuery(name = "Configuration.getConfiguration", query = "select conf from Configuration conf")})
@Audited(withModifiedFlag = false)
@RevisionLogicalName("Pmode")
public class Configuration extends AbstractBaseEntity {

    @XmlElement(required = true, name = "businessProcesses")
    @OneToOne(cascade = CascadeType.ALL)
    @JoinColumn(name = "FK_BUSINESSPROCESSES")
    @NotAudited
    protected BusinessProcesses businessProcesses;

    @XmlElement(required = true, name = "mpcs")
    @Transient
    private Mpcs mpcsXml; //NOSONAR

    @XmlTransient
    @OneToMany(cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    @JoinColumn(name = "FK_CONFIGURATION")
    @NotAudited
    private Set<Mpc> mpcs;

    @XmlAttribute(name = "party", required = true)
    @Transient
    private String partyXml;

    @XmlTransient
    @JoinColumn(name = "FK_PARTY")
    @OneToOne
    @NotAudited
    private Party party;

    @XmlTransient
    @Version
    @Column(name = "VERSION")
    @NotAudited
    protected int version = 0;

    @XmlTransient
    @Column(name = "VERSION_SUPPORT")
    @NotAudited
    protected String versionSupport = "";

    private void initMpcs() {
        if (this.mpcs == null) {
            this.mpcs = new HashSet<>(this.mpcsXml.getMpc());
        }
    }

    private void initParty() {
        for (final Party party1 : this.businessProcesses.getParties()) {
            if (party1.getName().equalsIgnoreCase(this.partyXml)) {
                this.party = party1;
                break;
            }
        }
    }

    public BusinessProcesses getBusinessProcesses() {
        return this.businessProcesses;
    }

    public void setBusinessProcesses(final BusinessProcesses businessProcesses) {
        this.businessProcesses = businessProcesses;
    }

    public Party getParty() {
        return this.party;
    }

    public void setParty(final Party party) {
        this.party = party;
    }

    public Set<Mpc> getMpcs() {
        return this.mpcs;
    }

    public Mpcs getMpcsXml() {
        return mpcsXml;
    }

    public void setMpcs(final Set<Mpc> mpcs) {
        this.mpcs = mpcs;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public String getVersionSupport() {
        return versionSupport;
    }

    public void setVersionSupport(String versionSupport) {
        this.versionSupport = versionSupport;
    }

    @PrePersist
    public void preparePersist() {
        this.initMpcs();
        this.businessProcesses.init(this);

        this.initParty();
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("version", version)
                .append(super.toString())
                .toString();
    }
}

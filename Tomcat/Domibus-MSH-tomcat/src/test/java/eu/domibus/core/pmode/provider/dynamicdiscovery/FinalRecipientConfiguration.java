package eu.domibus.core.pmode.provider.dynamicdiscovery;


import eu.europa.ec.dynamicdiscovery.model.SMPEndpoint;
import eu.europa.ec.dynamicdiscovery.model.SMPServiceMetadata;

import java.security.cert.X509Certificate;

/**
 * @author Cosmin Baciu
 * @since 5.1.1
 */
public class FinalRecipientConfiguration {
        protected X509Certificate certificate;
        protected SMPEndpoint serviceEndpoint;

        protected String partyName;

        public FinalRecipientConfiguration(X509Certificate certificate, SMPEndpoint smpEndpoint, String partyName) {
            this.certificate = certificate;
            this.serviceEndpoint = smpEndpoint;
            this.partyName = partyName;
        }

        public X509Certificate getCertificate() {
            return certificate;
        }

        public void setCertificate(X509Certificate certificate) {
            this.certificate = certificate;
        }

        public SMPEndpoint getServiceEndpoint() {
            return serviceEndpoint;
        }

        public void setServiceEndpoint(SMPEndpoint serviceEndpoint) {
            this.serviceEndpoint = serviceEndpoint;
        }

        public String getPartyName() {
            return partyName;
        }

        public void setPartyName(String partyName) {
            this.partyName = partyName;
        }
    }

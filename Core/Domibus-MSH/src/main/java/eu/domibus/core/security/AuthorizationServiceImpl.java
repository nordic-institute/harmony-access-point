package eu.domibus.core.security;

import com.google.common.collect.Lists;
import eu.domibus.api.authorization.AuthorizationService;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.core.certificate.CertificateExchangeType;
import eu.domibus.core.converter.MessageCoreMapper;
import eu.domibus.core.crypto.spi.model.AuthorizationError;
import eu.domibus.core.crypto.spi.model.AuthorizationException;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import java.security.cert.X509Certificate;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SENDER_TRUST_VALIDATION_ONRECEIVING;

/**
 * @author Thomas Dussart
 * @since 4.1
 * <p>
 * Authorization service that will extract data from the SoapMessage before delegating the authorization
 * call to the configured SPI.
 */
@Component
public class AuthorizationServiceImpl {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(AuthorizationServiceImpl.class);

    @Autowired
    private CertificateService certificateService;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    private MessageCoreMapper messageCoreMapper;

    @Autowired
    private AuthorizationService authorizationService;


    public void authorizePullRequest(SOAPMessage request, String mpcValue, SecurityProfile securityProfile) throws EbMS3Exception {
        if (!isAuthorizationEnabled(request)) {
            return;
        }
        final CertificateTrust certificateTrust = getCertificateTrust(request);
        authorizationService.authorize(certificateTrust.getTrustChain(), certificateTrust.getSigningCertificate(), mpcValue, securityProfile);
    }

    public void authorizeUserMessage(SOAPMessage request, UserMessage userMessage, SecurityProfile securityProfile) throws EbMS3Exception {
        if (!isAuthorizationEnabled(request)) {
            return;
        }
        final CertificateTrust certificateTrust = getCertificateTrust(request);

        authorizationService.authorize(certificateTrust.getTrustChain(), certificateTrust.getSigningCertificate(),
                messageCoreMapper.userMessageToUserMessageApi(userMessage), securityProfile);
    }

    private boolean isAuthorizationEnabled(SOAPMessage request) {
        if (!domibusPropertyProvider.getBooleanProperty(DOMIBUS_SENDER_TRUST_VALIDATION_ONRECEIVING)) {
            LOG.debug("No trust verification of sending certificate");
            return false;
        }
        final CertificateExchangeType certificateExchangeType = getCertificateExchangeTypeFromSoapMessage(request);
        if (CertificateExchangeType.NONE.equals(certificateExchangeType)) {
            LOG.debug("Message has no security configured, skipping authorization");
            return false;
        }
        return true;
    }

    private CertificateTrust getCertificateTrust(SOAPMessage request) {
        final List<X509Certificate> x509Certificates = getCertificatesFromSoapMessage(request);
        X509Certificate leafCertificate = (X509Certificate) certificateService.extractLeafCertificateFromChain(x509Certificates);
        final List<X509Certificate> signingCertificateTrustChain = Lists.newArrayList(x509Certificates);
        signingCertificateTrustChain.remove(leafCertificate);
        return new CertificateTrust(leafCertificate, signingCertificateTrustChain);
    }

    private List<X509Certificate> getCertificatesFromSoapMessage(SOAPMessage request) {
        String certificateChainValue;
        try {
            certificateChainValue = (String) request.getProperty(CertificateExchangeType.getValue());
        } catch (SOAPException e) {
            throw new AuthorizationException(AuthorizationError.AUTHORIZATION_OTHER, String.
                    format("At this stage, the property:[%s] of the soap message should contain a certificate", CertificateExchangeType.getValue()), e);
        }
        return certificateService.deserializeCertificateChainFromPemFormat(certificateChainValue, null);

    }

    private CertificateExchangeType getCertificateExchangeTypeFromSoapMessage(SOAPMessage request) {
        String certificateExchangeTypeValue;
        try {
            certificateExchangeTypeValue = (String) request.getProperty(CertificateExchangeType.getKey());
        } catch (SOAPException e) {
            throw new AuthorizationException(AuthorizationError.AUTHORIZATION_OTHER, String.
                    format("At this stage, the property:[%s] of the soap message should contain a certificate", CertificateExchangeType.getValue()), e);
        }

        try {
            return CertificateExchangeType.valueOf(certificateExchangeTypeValue);
        } catch (IllegalArgumentException e) {
            throw new AuthorizationException(AuthorizationError.AUTHORIZATION_OTHER, String.format("Invalid certificate exchange type:[%s]", certificateExchangeTypeValue), e);
        }
    }

}

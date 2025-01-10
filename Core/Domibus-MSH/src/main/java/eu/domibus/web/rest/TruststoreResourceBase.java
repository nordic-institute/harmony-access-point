package eu.domibus.web.rest;

import com.google.common.collect.ImmutableMap;
import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.crypto.SameResourceCryptoException;
import eu.domibus.api.exceptions.RequestValidationException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.*;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.security.CertificatePurpose;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.api.util.DateUtil;
import eu.domibus.api.util.MultiPartFileUtil;
import eu.domibus.core.audit.AuditService;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.converter.PartyCoreMapper;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.ro.ErrorRO;
import eu.domibus.web.rest.ro.TrustStoreRO;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Base class for Store(Keystore/TrustStore) resources common functionality
 *
 * @author Ion Perpegel
 * @since 5.0
 */
public abstract class TruststoreResourceBase extends BaseResource {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TruststoreResourceBase.class);

    public static final String ERROR_MESSAGE_EMPTY_TRUSTSTORE_PASSWORD = "Failed to upload the truststoreFile file since its password was empty."; //NOSONAR

    protected final PartyCoreMapper partyConverter;

    protected final ErrorHandlerService errorHandlerService;

    protected final MultiPartFileUtil multiPartFileUtil;

    protected final AuditService auditService;

    protected final DomainContextProvider domainContextProvider;

    protected final DomibusConfigurationService domibusConfigurationService;

    protected final CertificateHelper certificateHelper;

    protected final KeystorePersistenceService keystorePersistenceService;

    protected final SecurityProfileProvider securityProfileProvider;

    protected final SecurityProfileService securityProfileService;

    public TruststoreResourceBase(PartyCoreMapper partyConverter, ErrorHandlerService errorHandlerService,
                                  MultiPartFileUtil multiPartFileUtil, AuditService auditService,
                                  DomainContextProvider domainContextProvider, DomibusConfigurationService domibusConfigurationService,
                                  CertificateHelper certificateHelper, KeystorePersistenceService keystorePersistenceService, SecurityProfileProvider securityProfileProvider,
                                  SecurityProfileService securityProfileService) {
        this.partyConverter = partyConverter;
        this.errorHandlerService = errorHandlerService;
        this.multiPartFileUtil = multiPartFileUtil;
        this.auditService = auditService;
        this.domainContextProvider = domainContextProvider;
        this.domibusConfigurationService = domibusConfigurationService;
        this.certificateHelper = certificateHelper;
        this.keystorePersistenceService = keystorePersistenceService;
        this.securityProfileProvider = securityProfileProvider;
        this.securityProfileService = securityProfileService;
    }

    @ExceptionHandler({CryptoException.class})
    public ResponseEntity<ErrorRO> handleCryptoException(CryptoException ex) {
        if (ex instanceof SameResourceCryptoException) {
            LOG.info("Caught an instance of SameResourceCryptoException: returning OK status.");
            return errorHandlerService.createResponse(ex, HttpStatus.OK);
        }
        return errorHandlerService.createResponse(ex, HttpStatus.BAD_REQUEST);
    }

    protected void uploadStore(MultipartFile storeFile, String password, Boolean allowChangingDiskStoreProps) {
        byte[] storeFileContent = multiPartFileUtil.validateAndGetFileContent(storeFile);

        if (StringUtils.isBlank(password)) {
            throw new RequestValidationException(ERROR_MESSAGE_EMPTY_TRUSTSTORE_PASSWORD);
        }

        KeyStoreContentInfo storeInfo = certificateHelper.createStoreContentInfo(
                getStoreName(), storeFile.getOriginalFilename(), storeFileContent, password, allowChangingDiskStoreProps);

        doUploadStore(storeInfo);

        auditService.addStoreReplacedAudit(storeInfo.getName());
    }

    protected abstract void doUploadStore(KeyStoreContentInfo storeInfo);

    protected ResponseEntity<ByteArrayResource> downloadTruststoreContent() {
        KeyStoreContentInfo storeInfo = getTrustStoreContent();

        auditService.addKeystoreDownloadedAudit(getStoreName());

        ByteArrayResource resource = new ByteArrayResource(storeInfo.getContent());
        HttpStatus status = HttpStatus.OK;
        if (resource.getByteArray().length == 0) {
            status = HttpStatus.NO_CONTENT;
        }
        return ResponseEntity.status(status)
                .contentType(MediaType.parseMediaType("application/octet-stream"))
                .header("content-disposition", "attachment; filename=" + getFileName(storeInfo))
                .body(resource);
    }

    protected abstract KeyStoreContentInfo getTrustStoreContent();

    protected List<TrustStoreRO> getTrustStoreEntries() {
        List<TrustStoreEntry> trustStoreEntries = doGetStoreEntries();
        return partyConverter.trustStoreEntryListToTrustStoreROList(trustStoreEntries);
    }

    protected abstract List<TrustStoreEntry> doGetStoreEntries();

    protected abstract String getStoreName();

    protected ResponseEntity<String> getEntriesAsCSV(String moduleName) {
        List<TrustStoreRO> entries = Collections.emptyList();
        try {
            entries = getTrustStoreEntries();
        } catch (ConfigurationException ex) {
            LOG.error("Could not find [{}]", getStoreName(), ex);
        }
        getCsvService().validateMaxRows(entries.size());

        return exportToCSV(entries,
                TrustStoreRO.class,
                ImmutableMap.of(
                        "ValidFrom".toUpperCase(), "Valid from",
                        "ValidUntil".toUpperCase(), "Valid until"
                ),
                Arrays.asList("fingerprints", "certificateExpiryAlertDays"), moduleName);
    }

    protected String addCertificate(MultipartFile certificateFile, String partyName,
                                    SecurityProfile securityProfile, CertificatePurpose certificatePurpose) {
        final SecurityProfileConfiguration securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(domainContextProvider.getCurrentDomain(), securityProfile.getCode());
        String alias = securityProfileService.getCertificateAliasForPurpose(partyName, securityProfileConfiguration, certificatePurpose);

        return addCertificate(certificateFile, alias);
    }

    protected String addCertificate(MultipartFile certificateFile, String alias) {
        if (StringUtils.isBlank(alias)) {
            throw new RequestValidationException("Please provide an alias for the certificate.");
        }

        alias = StringUtils.trim(alias);
        byte[] fileContent = multiPartFileUtil.validateAndGetFileContent(certificateFile);

        boolean added = doAddCertificate(alias, fileContent);

        if (added) {
            return "Certificate [" + alias + "] has been successfully added to the [" + getStoreName() + "].";
        }
        throw new DomibusCertificateException("Certificate [" + alias + "] was not added to the [" + getStoreName() + "] most probably because it already contains the same certificate.");
    }

    protected abstract boolean doAddCertificate(String alias, byte[] fileContent);

//    protected String removeCertificate(String partyName, SecurityProfile securityProfile, CertificatePurpose certificatePurpose) {
//        String alias = securityProfileService.getCertificateAliasForPurpose(partyName, securityProfile, certificatePurpose);
//
//        return removeCertificate(alias);
//    }

    protected String removeCertificate(String alias) {
        if (StringUtils.isBlank(alias)) {
            throw new RequestValidationException("Please provide an alias for the certificate.");
        }

        alias = StringUtils.trim(alias);
        boolean removed = doRemoveCertificate(alias);
        if (removed) {
            return "Certificate [" + alias + "] has been successfully removed from the [" + getStoreName() + "].";
        }
        throw new DomibusCertificateException("Certificate [" + alias + "] was not removed from the [" + getStoreName() + "] because it does not exist.");
    }

    protected abstract boolean doRemoveCertificate(String alias);

    protected String getFileName(KeyStoreContentInfo storeInfo) {
        String fileName = getStoreName();
        Domain domain = domainContextProvider.getCurrentDomainSafely();
        if (domibusConfigurationService.isMultiTenantAware() && domain != null) {
            fileName = fileName + "_" + domain.getName();
        }

        fileName = fileName + "_" + LocalDateTime.now().format(DateUtil.DEFAULT_FORMATTER)
                + "." + getStoreFileExtension(storeInfo);
        return fileName;
    }

    protected String getStoreFileExtension(KeyStoreContentInfo storeInfo) {
        return certificateHelper.getStoreFileExtension(storeInfo.getType());
    }
}

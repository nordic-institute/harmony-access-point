package eu.domibus.web.rest;

import com.google.common.collect.ImmutableMap;
import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.crypto.SameResourceCryptoException;
import eu.domibus.api.exceptions.RequestValidationException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.*;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.web.rest.ro.HarmonyImmutableDeliveryRO;
import eu.domibus.web.rest.ro.HarmonyPropertyLockedRO;
import eu.domibus.api.security.CertificatePurpose;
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
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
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

    protected final DomibusPropertyProvider domibusPropertyProvider;

    protected final CertificateHelper certificateHelper;

    protected final KeystorePersistenceService keystorePersistenceService;

    protected final SecurityProfileProvider securityProfileProvider;

    protected final SecurityProfileService securityProfileService;

    public TruststoreResourceBase(PartyCoreMapper partyConverter, ErrorHandlerService errorHandlerService,
                                  MultiPartFileUtil multiPartFileUtil, AuditService auditService,
                                  DomainContextProvider domainContextProvider, DomibusPropertyProvider domibusPropertyProvider,
                                  CertificateHelper certificateHelper, KeystorePersistenceService keystorePersistenceService, SecurityProfileProvider securityProfileProvider,
                                  SecurityProfileService securityProfileService) {
        this.partyConverter = partyConverter;
        this.errorHandlerService = errorHandlerService;
        this.multiPartFileUtil = multiPartFileUtil;
        this.auditService = auditService;
        this.domainContextProvider = domainContextProvider;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.certificateHelper = certificateHelper;
        this.keystorePersistenceService = keystorePersistenceService;
        this.securityProfileProvider = securityProfileProvider;
        this.securityProfileService = securityProfileService;
    }

    /**
     * A store upload that would change a configuration-locked location, type or password property
     * answers 409 with {@link HarmonyPropertyLockedRO}, before any disk write.
     */
    @ExceptionHandler(HarmonyPropertyLockedException.class)
    public ResponseEntity<HarmonyPropertyLockedRO> handlePropertyLockedException(HarmonyPropertyLockedException ex) {
        LOG.info("Store upload refused: property {}", ex.logDescription());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(HarmonyPropertyLockedRO.from(ex));
    }

    /**
     * A store change the delivery medium cannot take answers 409 with
     * {@link HarmonyImmutableDeliveryRO}. The subject store is known here and nowhere below: the
     * write layer refuses on the destination it was handed and never learns what that file is.
     */
    @ExceptionHandler(HarmonyImmutableDeliveryException.class)
    public ResponseEntity<HarmonyImmutableDeliveryRO> handleImmutableDeliveryException(
            HarmonyImmutableDeliveryException ex) {
        LOG.info("Store change refused: [{}] {}", getStoreName(), ex.logDescription());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(HarmonyImmutableDeliveryRO.from(getStoreName(), ex));
    }

    @ExceptionHandler({CryptoException.class})
    public ResponseEntity<ErrorRO> handleCryptoException(CryptoException ex) {
        if (ex instanceof SameResourceCryptoException) {
            LOG.info("Caught an instance of SameResourceCryptoException: returning OK status.");
            return errorHandlerService.createResponse(ex, HttpStatus.OK);
        }
        List<Throwable> chain = ExceptionUtils.getThrowableList(ex);
        if (chain.get(chain.size() - 1) instanceof FileSystemException fileSystemRoot) {
            LOG.error(ex.getMessage(), ex);
            String answer = fileSystemFailureAnswer(chain.get(chain.size() - 2), fileSystemRoot);
            return errorHandlerService.createResponse(answer, HttpStatus.BAD_REQUEST);
        }
        return errorHandlerService.createResponse(ex, HttpStatus.BAD_REQUEST);
    }

    /**
     * The root of a filesystem failure is often only a path, so the answer starts from the sentence
     * directly above it, which names the step that failed, then adds what the filesystem said and
     * the file it said it about. A denied permission carries no reason of its own and is worded
     * from its type.
     */
    private static String fileSystemFailureAnswer(Throwable failedStep, FileSystemException root) {
        StringBuilder answer = new StringBuilder(failedStep.getMessage());
        String reason = root instanceof AccessDeniedException ? "access denied" : root.getReason();
        if (reason != null) {
            answer.append(": ").append(reason);
        }
        if (root.getFile() != null) {
            answer.append(" [").append(root.getFile()).append(']');
        }
        return answer.toString();
    }

    protected List<ValidationIssue> uploadStore(MultipartFile storeFile, String password, Boolean allowChangingDiskStoreProps) {
        byte[] storeFileContent = multiPartFileUtil.validateAndGetFileContent(storeFile);

        if (StringUtils.isBlank(password)) {
            throw new RequestValidationException(ERROR_MESSAGE_EMPTY_TRUSTSTORE_PASSWORD);
        }

        KeyStoreContentInfo storeInfo = certificateHelper.createStoreContentInfo(
                getStoreName(), storeFile.getOriginalFilename(), storeFileContent, password, allowChangingDiskStoreProps);

        List<ValidationIssue> issues = doUploadStore(storeInfo);

        auditService.addStoreReplacedAudit(storeInfo.getName());

        return issues;
    }

    protected abstract List<ValidationIssue> doUploadStore(KeyStoreContentInfo storeInfo);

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
                                    String securityProfile, CertificatePurpose certificatePurpose) {
        final SecurityProfileConfiguration securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(securityProfile);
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
        if (domibusPropertyProvider.isMultiTenantAware() && domain != null) {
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

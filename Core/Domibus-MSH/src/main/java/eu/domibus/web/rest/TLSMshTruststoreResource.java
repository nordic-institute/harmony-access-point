package eu.domibus.web.rest;

import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.exceptions.RequestValidationException;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.security.CertificatePurpose;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.api.util.MultiPartFileUtil;
import eu.domibus.api.validators.SkipWhiteListed;
import eu.domibus.core.audit.AuditService;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.converter.PartyCoreMapper;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.ro.TrustStoreListRO;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import java.util.List;

import static eu.domibus.api.crypto.TLSMshCertificateManager.TLS_MSH_TRUSTSTORE_NAME;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
@RestController
@RequestMapping(value = "/rest/internal/admin/tlstruststore")
public class TLSMshTruststoreResource extends TruststoreResourceBase {

    private final TLSMshCertificateManager tlsMshCertificateManager;

    public TLSMshTruststoreResource(TLSMshCertificateManager tlsMshCertificateManager,
                                    PartyCoreMapper coreMapper,
                                    ErrorHandlerService errorHandlerService,
                                    MultiPartFileUtil multiPartFileUtil,
                                    AuditService auditService,
                                    DomainContextProvider domainContextProvider,
                                    DomibusConfigurationService domibusConfigurationService,
                                    CertificateHelper certificateHelper,
                                    KeystorePersistenceService keystorePersistenceService,
                                    SecurityProfileService securityProfileService) {
        super(coreMapper, errorHandlerService, multiPartFileUtil, auditService, domainContextProvider, domibusConfigurationService,
                certificateHelper, keystorePersistenceService, securityProfileService);
        this.tlsMshCertificateManager = tlsMshCertificateManager;
    }

    @PostMapping()
    public String uploadTLSTruststoreFile(@RequestPart("file") MultipartFile file,
                                          @SkipWhiteListed @RequestParam("password") String password,
                                          @RequestParam("allowChangingDiskStoreProps") Boolean allowChangingDiskStoreProps) throws RequestValidationException {
        uploadStore(file, password, allowChangingDiskStoreProps);
        return "TLS truststore file has been successfully replaced.";
    }

    @GetMapping(produces = "application/octet-stream")
    public ResponseEntity<ByteArrayResource> downloadTLSTrustStore() {
        return downloadTruststoreContent();
    }

    @GetMapping(value = {"/entries"})
    public TrustStoreListRO getTLSTruststoreEntries() {
        return new TrustStoreListRO()
                .setTrustStoreList(getTrustStoreEntries());
    }

    @GetMapping(path = "/entries/csv")
    public ResponseEntity<String> getTLSEntriesAsCsv() {
        return getEntriesAsCSV(getStoreName());
    }

    //TODO: remove with EDELIVERY-11496
    @PostMapping(value = "/entries")
    public String addTLSCertificate(@RequestPart("file") MultipartFile certificateFile,
                                    @RequestParam("alias") @Valid @NotNull String alias) throws RequestValidationException {
        return addCertificate(certificateFile, alias);
    }

    @PostMapping(value = "/certificates")
    public String addTLSCertificate(@RequestPart("file") MultipartFile certificateFile,
                                    @RequestParam("partyName") @Valid @NotNull String partyName,
                                    @RequestParam("securityProfile") @Valid @NotNull SecurityProfile securityProfile,
                                    @RequestParam("certificatePurpose") @Valid @NotNull CertificatePurpose certificatePurpose) throws RequestValidationException {
        return addCertificate(certificateFile, partyName, securityProfile, certificatePurpose);
    }

    //TODO: remove with EDELIVERY-11496
    @DeleteMapping(value = "/entries/{alias:.+}")
    public String removeTLSCertificate(@PathVariable String alias) throws RequestValidationException {
        return removeCertificate(alias);
    }

    @DeleteMapping(value = "/certificates/{partyName:.+}")
    public String removeTLSCertificate(@PathVariable String partyName,
                                       @RequestParam("securityProfile") @Valid @NotNull SecurityProfile securityProfile,
                                       @RequestParam("certificatePurpose") @Valid @NotNull CertificatePurpose certificatePurpose) throws RequestValidationException {
        return removeCertificate(partyName, securityProfile, certificatePurpose);
    }

    @Override
    protected void doUploadStore(KeyStoreContentInfo storeInfo) {
        tlsMshCertificateManager.replaceTrustStore(storeInfo);
    }

    @Override
    protected KeyStoreContentInfo getTrustStoreContent() {
        return tlsMshCertificateManager.getTruststoreContent();
    }

    @Override
    protected List<TrustStoreEntry> doGetStoreEntries() {
        return tlsMshCertificateManager.getTrustStoreEntries();
    }

    @Override
    protected String getStoreName() {
        return TLS_MSH_TRUSTSTORE_NAME;
    }

    @Override
    protected boolean doAddCertificate(String alias, byte[] fileContent) {
        return tlsMshCertificateManager.addCertificate(fileContent, alias);
    }

    @Override
    protected boolean doRemoveCertificate(String alias) {
        return tlsMshCertificateManager.removeCertificate(alias);
    }

}

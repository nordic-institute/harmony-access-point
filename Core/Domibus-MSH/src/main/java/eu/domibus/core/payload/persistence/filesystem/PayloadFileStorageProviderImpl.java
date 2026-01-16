package eu.domibus.core.payload.persistence.filesystem;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.core.spi.payload.DeleteFolderResult;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FileUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Ion Perpegel
 * @since 4.0
 */
@Service
public class PayloadFileStorageProviderImpl implements PayloadFileStorageProvider {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PayloadFileStorageProviderImpl.class);

    @Autowired
    protected PayloadFileStorageFactory storageFactory;

    @Autowired
    protected DomainService domainService;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    protected Map<Domain, PayloadFileStorage> instances = new HashMap<>();


    @Override
    public void initialize() {
        LOG.info("Initializing PayloadFileStorage for all domains");

        final List<Domain> domains = domainService.getDomains();
        createStorage(domains);

        LOG.info("Initialized PayloadFileStorage for all domains");
    }

    @Override
    public void onDomainAdded(final Domain domain) {
        createStorage(domain);
    }

    @Override
    public void onDomainRemoved(Domain domain) {
    }

    protected void createStorage(List<Domain> domains) {
        for (Domain domain : domains) {
            createStorage(domain);
        }
    }

    private void createStorage(Domain domain) {
        PayloadFileStorage instance = storageFactory.create(domain);
        instances.put(domain, instance);
        LOG.info("Storage initialized for domain [{}]", domain);
    }

    private void removeStorage(Domain domain) {
        if (!instances.containsKey(domain)) {
            LOG.warn("Could not find storage for domain [{}]", domain);
            return;
        }
        instances.remove(domain);
    }

    @Override
    public PayloadFileStorage forDomain(Domain domain) {
        return instances.get(domain);
    }

    @Override
    public PayloadFileStorage getCurrentStorage() {
        Domain currentDomain = domainContextProvider.getCurrentDomainSafely();
        PayloadFileStorage currentStorage = forDomain(currentDomain);
        LOG.debug("Retrieved Storage for domain [{}]", currentDomain);
        if (currentStorage == null) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not retrieve Storage for domain" + currentDomain + " is null");
        }
        return currentStorage;
    }

    @Override
    public boolean isPayloadsPersistenceInDatabaseConfigured() {
        final PayloadFileStorage currentStorage = getCurrentStorage();
        return currentStorage.getStorageDirectory() == null || currentStorage.getStorageDirectory().getName() == null;
    }

    @Override
    public boolean isPayloadsPersistenceFileSystemConfigured() {
        return !isPayloadsPersistenceInDatabaseConfigured();
    }

    @Override
    public DeleteFolderResult deleteFolder(String currentDomain, String folderLocation) {
        DeleteFolderResult deleteFolderResult = new DeleteFolderResult();
        deleteFolderResult.setTotal(1);//We delete one folder.

        String absolutePayloadLocation = new File(getCurrentStorage().getStorageDirectory(), folderLocation).getAbsolutePath();
        LOG.info("Delete folder [{}]", absolutePayloadLocation);
        try {
            FileUtils.deleteDirectory(new File(absolutePayloadLocation));
            deleteFolderResult.setResult(DeleteFolderResult.Result.OK);
        } catch (IOException e) {
            LOG.error("Folder could not be deleted [{}]", absolutePayloadLocation, e);
            deleteFolderResult.setResult(DeleteFolderResult.Result.ERROR);
            deleteFolderResult.addFailed(Arrays.asList(String.format("Folder could not be deleted [%s] [%s] for domain [%s]", absolutePayloadLocation, e.getMessage(), currentDomain)));
        }
        return deleteFolderResult;
    }
}

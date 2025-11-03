package eu.domibus.core.pmode.provider;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.dynamicdyscovery.DynamicDiscoveryLookupEntity;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.model.DynamicDiscoveryValueSource;
import eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryLookupDao;
import eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryLookupHelper;
import eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryLookupService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.PKIUtil;
import jakarta.persistence.OptimisticLockException;
import org.apache.commons.lang3.time.DateUtils;
import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.retry.RecoveryCallback;
import org.springframework.retry.support.RetryTemplate;

import java.math.BigInteger;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryConfig.RETRY_MAX_ATTEMPTS;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Cosmin Baciu
 * @since 5.1.1
 */
public class DynamicDiscoveryLookupServiceTestIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicDiscoveryLookupServiceTestIT.class);

    @Autowired
    protected DynamicDiscoveryLookupDao dynamicDiscoveryLookupDao;

    @Autowired
    protected DynamicDiscoveryLookupService dynamicDiscoveryLookupService;

    @Autowired
    protected DynamicDiscoveryLookupHelper dynamicDiscoveryLookupHelper;

    @Autowired
    protected RetryTemplate dynamicDiscoveryRetryTemplate;

    @BeforeEach
    public void initialize() {
        deleteAllEntriesFromDB();
    }

    @AfterEach
    public void clean() {
        deleteAllEntriesFromDB();
    }

    protected void deleteAllEntriesFromDB() {
        //we delete all data from DB to check if the URL is retrieved from the cache
        dynamicDiscoveryLookupDao.deleteAll(dynamicDiscoveryLookupDao.findAll());
    }

    @Test
    public void saveFinalRecipientEndpoint() {
        final String finalRecipient = "0208:111";
        final String endpointUrl = "http://localhost/domibus/services/msh";
        String partyName = "myPartyName";
        String partyType = "myPartyType";
        Long certificateSerialNumber = 1111L;

        final PKIUtil pkiUtil = new PKIUtil();
        final X509Certificate partyCertificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(certificateSerialNumber), "CN=" + partyName + ",OU=Domibus,O=eDelivery,C=EU");
        dynamicDiscoveryLookupHelper.saveDynamicDiscoveryLookupTime(finalRecipient, endpointUrl, partyName, partyType, List.of("myProcess"), partyName, partyCertificate, DynamicDiscoveryValueSource.FINAL_RECIPIENT);

        final List<DynamicDiscoveryLookupEntity> dynamicDiscoveryLookupEntities = dynamicDiscoveryLookupDao.findAll();
        assertEquals(1, dynamicDiscoveryLookupEntities.size());

        //we clear the cache
        dynamicDiscoveryLookupService.clearFinalRecipientAccessPointUrlsCache();

        //the final recipient URL should be retrieved from database and added in the cache
        assertEquals(endpointUrl, dynamicDiscoveryLookupService.getEndpointURL(finalRecipient));

        //we delete all data from DB to check if the URL is retrieved from the cache
        deleteAllEntriesFromDB();

        //the final recipient URL should be retrieved from the cache
        assertEquals(endpointUrl, dynamicDiscoveryLookupService.getEndpointURL(finalRecipient));
    }

    @Test
    public void testUniqueConstraintViolation() {
        final DynamicDiscoveryLookupEntity lookupEntity = createNewDynamicDiscoveryLookupEntityInstance();

        dynamicDiscoveryLookupDao.createOrUpdate(lookupEntity);

        final DynamicDiscoveryLookupEntity lookupEntity2 = createNewDynamicDiscoveryLookupEntityInstance();
        // first call produce DataIntegrityViolationException
        try {
            dynamicDiscoveryLookupDao.createOrUpdate(lookupEntity2);
            fail("It should have triggered a unique constraint violation");
        } catch (DataIntegrityViolationException e) {
            //in a cluster environment, an entity associated for a final recipient can be created in parallel and a unique constraint is raised
            //in case a constraint violation occurs we don't do anything because the other node added the latest data in parallel
            LOG.warn("Could not create or update lookup entity with entity id [{}]. It could be that another node updated the same entity in parallel", lookupEntity2.getEntityId(), e);
        }

        // second call produce OptimisticLockException
        try {
            dynamicDiscoveryLookupDao.createOrUpdate(lookupEntity2);
            fail("It should have triggered a unique constraint violation");
        } catch (OptimisticLockException e) {
            //in a cluster environment, an entity associated for a final recipient can be created in parallel and a unique constraint is raised
            //in case a constraint violation occurs we don't do anything because the other node added the latest data in parallel
            LOG.warn("Could not create or update lookup entity with entity id [{}]. It could be that another node updated the same entity in parallel", lookupEntity2.getEntityId(), e);
        }

        dynamicDiscoveryLookupDao.delete(lookupEntity);

    }

    @Test
    public void testUniqueConstraintViolation_retryAndFail() {

        final DynamicDiscoveryLookupEntity lookupEntity = createNewDynamicDiscoveryLookupEntityInstance();

        dynamicDiscoveryLookupDao.createOrUpdate(lookupEntity);

        final DynamicDiscoveryLookupEntity lookupEntity2 = createNewDynamicDiscoveryLookupEntityInstance();
        DomibusCoreException test = assertThrows(DomibusCoreException.class, () -> dynamicDiscoveryRetryTemplate.execute(
                context -> {
                    dynamicDiscoveryLookupDao.createOrUpdate(lookupEntity2);
                    return null;
                },
                (RecoveryCallback<String>) context -> {
                    throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, getMessage(context.getRetryCount()), context.getLastThrowable());
                }
        ));

        //First exception is DataIntegrityViolationException, then it is OptimisticLockException
        assertInstanceOf(OptimisticLockException.class, test.getCause());
        assertThat(test.getMessage(), CoreMatchers.containsString(getMessage(RETRY_MAX_ATTEMPTS)));
        createNewDynamicDiscoveryLookupEntityInstance();

        dynamicDiscoveryLookupDao.delete(dynamicDiscoveryLookupDao.findByPartyName(lookupEntity2.getPartyName()));

    }

    private String getMessage(int retryCount) {
        return "TEST: retried " + retryCount + " times";
    }

    @Test
    public void testRetry() {
        final DynamicDiscoveryLookupEntity lookupEntity = createNewDynamicDiscoveryLookupEntityInstance2("myFinalRecipient",
                "http://localhost/domibus/services/msh",
                "myPartyName",
                "myPartyType",
                List.of("myProcess"),
                "myCn",
                new TestX509Certificate("mySubject", BigInteger.valueOf(1111), "myIssuer"),
                DynamicDiscoveryValueSource.FINAL_RECIPIENT);

        dynamicDiscoveryLookupDao.createOrUpdate(lookupEntity);

        dynamicDiscoveryLookupService.afterDynamicDiscoveryLookup("myFinalRecipient",
                "http://localhost/domibus/services/msh",
                "myPartyName",
                "myPartyType",
                List.of("myProcess"),
                "myCn",
                new TestX509Certificate("mySubject", BigInteger.valueOf(1111), "myIssuer"),
                DynamicDiscoveryValueSource.FINAL_RECIPIENT);

        dynamicDiscoveryLookupDao.delete(lookupEntity);

    }

    protected DynamicDiscoveryLookupEntity createNewDynamicDiscoveryLookupEntityInstance() {
        return createNewDynamicDiscoveryLookupEntityInstance2("myFinalRecipient",
                "http://localhost/domibus/services/msh",
                "myPartyName",
                "myPartyType",
                List.of("myProcess"),
                "myCn",
                new TestX509Certificate("mySubject", BigInteger.valueOf(1111), "myIssuer"),
                DynamicDiscoveryValueSource.FINAL_RECIPIENT);
    }

    protected DynamicDiscoveryLookupEntity createNewDynamicDiscoveryLookupEntityInstance2(String finalRecipientValue,
                                                                                          String finalRecipientUrl,
                                                                                          String partyName,
                                                                                          String partyType,
                                                                                          List<String> partyProcessNames,
                                                                                          String certificateCn,
                                                                                          final X509Certificate certificate,
                                                                                          DynamicDiscoveryValueSource dynamicDiscoveryValueSource) {

        DynamicDiscoveryLookupEntity result = new DynamicDiscoveryLookupEntity();
        result.setFinalRecipientValue(finalRecipientValue);
        result.setFinalRecipientUrl(finalRecipientUrl);
        result.setPartyName(partyName);
        result.setPartyType(partyType);
        result.setPartyProcesses(partyProcessNames);
        result.setIssuerSubject(certificate.getIssuerDN().getName());
        result.setCn(certificateCn);
        result.setSubject(certificate.getSubjectDN().getName());
        result.setSerial(certificate.getSerialNumber() + "");
        result.setFingerprint("myFingerprint");
        result.setDynamicDiscoveryTime(new Date());
        result.setDynamicDiscoveryValueSource(dynamicDiscoveryValueSource);
        return result;
    }

    @Test
    public void deleteFinalRecipients() {
        final String finalRecipient = "0208:111";
        final String endpointUrl = "http://localhost/domibus/services/msh";
        String partyName = "myPartyName";
        String partyType = "myPartyType";
        Long certificateSerialNumber = 1111L;

        final PKIUtil pkiUtil = new PKIUtil();
        final X509Certificate partyCertificate = pkiUtil.createCertificateWithSubject(BigInteger.valueOf(certificateSerialNumber), "CN=" + partyName + ",OU=Domibus,O=eDelivery,C=EU");
        dynamicDiscoveryLookupHelper.saveDynamicDiscoveryLookupTime(finalRecipient, endpointUrl, partyName, partyType, Arrays.asList("myProcess"), partyName, partyCertificate, DynamicDiscoveryValueSource.FINAL_RECIPIENT);


        //we set the DDC time for the finalRecipient to 2h ago so that it's expired
        Date ddcTimeFinalRecipient = DateUtils.addHours(new Date(), 2 * -1);
        setDynamicDiscoveryTime(finalRecipient, ddcTimeFinalRecipient);

        List<DynamicDiscoveryLookupEntity> dynamicDiscoveryLookupEntities = dynamicDiscoveryLookupDao.findAll();
        assertEquals(1, dynamicDiscoveryLookupEntities.size());

        dynamicDiscoveryLookupService.deleteExpiredDdcFinalRecipients(new Date());

        dynamicDiscoveryLookupEntities = dynamicDiscoveryLookupDao.findAll();
        assertEquals(0, dynamicDiscoveryLookupEntities.size());
    }

    protected void setDynamicDiscoveryTime(String finalRecipient, Date date) {
        final DynamicDiscoveryLookupEntity finalRecipient1Entity = dynamicDiscoveryLookupDao.findByFinalRecipient(finalRecipient);
        finalRecipient1Entity.setDynamicDiscoveryTime(date);
        dynamicDiscoveryLookupDao.createOrUpdate(finalRecipient1Entity);
    }
}

package eu.domibus.web.rest;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusProperty;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.core.property.HarmonyPropertyCustodyException;
import eu.domibus.web.rest.ro.HarmonyPropertyCustodyRO;
import eu.domibus.web.rest.ro.HarmonyPropertyLockedRO;
import eu.domibus.core.converter.DomibusCoreMapper;
import eu.domibus.core.csv.CsvServiceImpl;
import eu.domibus.core.property.DomibusPropertiesFilter;
import eu.domibus.core.property.DomibusPropertyMetadataMapper;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.core.property.DomibusPropertyResourceHelper;
import eu.domibus.core.property.GlobalPropertyMetadataManager;
import eu.domibus.core.util.SecurityUtilImpl;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.ro.DomibusPropertyRO;
import eu.domibus.web.rest.ro.PropertyFilterRequestRO;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Mocked;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Ion Perpegel
 * @since 4.0
 */
@ExtendWith(JMockitExtension.class)
public class DomibusPropertyResourceTest {

    @Tested
    DomibusPropertyResource domibusPropertyResource;

    @Injectable
    private DomibusPropertyResourceHelper domibusPropertyResourceHelper;

    @Injectable
    private ErrorHandlerService errorHandlerService;

    @Injectable
    private DomainContextProvider domainContextProvider;

    @Injectable
    private DomibusCoreMapper coreMapper;

    @Injectable
    CsvServiceImpl csvService;

    @Injectable
    SecurityUtilImpl securityUtil;

    @Injectable
    DomibusPropertyMetadataMapper domibusPropertyMetadataMapper;

    @Injectable
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    /**
     * A password reaches the helper as typed, spaces included, while every other value keeps the
     * ordinary trim and an absent body stays empty for both.
     */
    @Test
    public void setProperty_keepsAPasswordAsTypedAndTrimsTheRest() {
        new Expectations() {{
            globalPropertyMetadataManager.hasKnownProperty("domibus.mail.smtp.password");
            result = true;
            globalPropertyMetadataManager.getPropertyMetadata("domibus.mail.smtp.password");
            result = new DomibusPropertyMetadata("domibus.mail.smtp.password", DomibusPropertyMetadata.Type.PASSWORD, true,
                    DomibusPropertyMetadata.Usage.DOMAIN, false, true);
            globalPropertyMetadataManager.hasKnownProperty("domibus.ui.title.name");
            result = true;
            globalPropertyMetadataManager.getPropertyMetadata("domibus.ui.title.name");
            result = new DomibusPropertyMetadata("domibus.ui.title.name", DomibusPropertyMetadata.Usage.DOMAIN, true);
        }};

        domibusPropertyResource.setProperty("domibus.mail.smtp.password", true, "  spaced secret  ");
        domibusPropertyResource.setProperty("domibus.mail.smtp.password", true, null);
        domibusPropertyResource.setProperty("domibus.ui.title.name", true, "  Harmony  ");

        new Verifications() {{
            domibusPropertyResourceHelper.setPropertyValue("domibus.mail.smtp.password", true, "  spaced secret  ");
            domibusPropertyResourceHelper.setPropertyValue("domibus.mail.smtp.password", true, "");
            domibusPropertyResourceHelper.setPropertyValue("domibus.ui.title.name", true, "Harmony");
        }};
    }

    @Test
    public void getProperty(@Mocked DomibusProperty prop, @Mocked DomibusPropertyRO convertedProp) {
        new Expectations() {{
            domibusPropertyResourceHelper.getProperty("propertyName");
            result = prop;
//            coreMapper.propertyApiToPropertyRO(prop);
//            result = convertedProp;
        }};

        DomibusPropertyRO res = domibusPropertyResource.getProperty("propertyName");

        Assertions.assertEquals(convertedProp, res);
    }

    @Test
    public void getCsv(@Injectable DomibusProperty prop, @Injectable DomibusPropertyRO convertedProp,
                       @Injectable DomibusPropertiesFilter filter,
                       @Injectable PropertyFilterRequestRO request) {

        List<DomibusPropertyRO> convertedItems = new ArrayList<>();
        convertedItems.add(convertedProp);
        List<DomibusProperty> items = new ArrayList<>();
        items.add(prop);

        new Expectations() {{
//            coreMapper.domibusPropertyFilterRequestTOdomibusPropertiesFilter(request);
//            result = filter;
            domibusPropertyResourceHelper.getAllProperties(filter);
            result = items;
//            coreMapper.domibusPropertyListToDomibusPropertyROList(items);
//            result = convertedItems;
        }};

        ResponseEntity<String> res = domibusPropertyResource.getCsv(request);

        Assertions.assertEquals(HttpStatus.OK, res.getStatusCode());
    }

    /**
     * A write or reset against a configuration-locked property answers 409 carrying only the
     * structured lock fields: the admin UI client renders the message, no server text crosses.
     */
    @Test
    public void handlePropertyLockedException_answers409WithTheStructuredLockFields() {
        HarmonyPropertyLockedException ex =
                new HarmonyPropertyLockedException("domibus.datasource.url", "OPERATOR", "HARMONY_DB_URL",
                        HarmonyPropertyLockedException.Reason.DECLARED, null);

        ResponseEntity<HarmonyPropertyLockedRO> res = domibusPropertyResource.handlePropertyLockedException(ex);

        Assertions.assertEquals(HttpStatus.CONFLICT, res.getStatusCode());
        Assertions.assertEquals("domibus.datasource.url", res.getBody().propertyName());
        Assertions.assertEquals("OPERATOR", res.getBody().lockedByChannel());
        Assertions.assertEquals("HARMONY_DB_URL", res.getBody().lockedByVariable());
        Assertions.assertEquals("DECLARED", res.getBody().reason());
        Assertions.assertNull(res.getBody().editRefusedReason());
    }

    /** A deployment-owned property answers its reason and restriction with no channel to name. */
    @Test
    public void handlePropertyLockedException_carriesTheReasonAndTheRestrictionWithoutAFeed() {
        HarmonyPropertyLockedException ex = new HarmonyPropertyLockedException("domibus.cache.location", null, null,
                HarmonyPropertyLockedException.Reason.DEPLOYMENT_ONLY, "DEPLOYMENT_ONLY");

        ResponseEntity<HarmonyPropertyLockedRO> res = domibusPropertyResource.handlePropertyLockedException(ex);

        Assertions.assertEquals(HttpStatus.CONFLICT, res.getStatusCode());
        Assertions.assertEquals("DEPLOYMENT_ONLY", res.getBody().reason());
        Assertions.assertEquals("DEPLOYMENT_ONLY", res.getBody().editRefusedReason());
        Assertions.assertNull(res.getBody().lockedByChannel());
    }

    /** A store password under custody answers 409 with the property alone: no channel, no variable. */
    @Test
    public void handlePropertyCustodyException_answers409WithThePropertyAlone() {
        ResponseEntity<HarmonyPropertyCustodyRO> res = domibusPropertyResource.handlePropertyCustodyException(
                new HarmonyPropertyCustodyException("domibus.security.keystore.password"));

        Assertions.assertEquals(HttpStatus.CONFLICT, res.getStatusCode());
        Assertions.assertEquals("domibus.security.keystore.password", res.getBody().propertyUnderCustody());
    }
}

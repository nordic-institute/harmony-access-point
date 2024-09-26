package eu.domibus.core.ebms3.ws.policy;

import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Security;
import eu.domibus.core.cxf.DomibusBus;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.property.DomibusConfigLocationProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.apache.cxf.ws.policy.PolicyBuilder;
import org.apache.cxf.ws.policy.PolicyBuilderImpl;
import org.apache.neethi.Policy;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Arun Raj
 * @since 3.3
 */
@ExtendWith(JMockitExtension.class)
public class PolicyServiceImplTest {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PolicyServiceImplTest.class);
    private static final String TEST_RESOURCES_DIR = "src/test/resources/policy";

    @Injectable
    DomibusConfigurationService domibusConfigurationService;

    @Injectable
    DomibusBus busCore;

    @Tested
    PolicyServiceImpl policyService;

    @Test
    public void testIsNoSecurityPolicy_NullPolicy() {
        //when null policy is specified
        boolean result1 = policyService.isNoSecurityPolicy(null);
        assertTrue(result1, "Expected NoSecurityPolicy as true when null input provided");
    }

    @Test
    public void testIsNoSecurityPolicy_DoNothingPolicy(@Injectable final Policy doNothingPolicy) {
        //when doNothingPolicy.xml is specified
        new Expectations() {{
            doNothingPolicy.isEmpty();
            result = true;
        }};

        boolean result2 = policyService.isNoSecurityPolicy(doNothingPolicy);
        assertTrue(result2);
    }

    @Test
    public void testIsNoSecurityPolicy_SignOnPolicy(@Injectable final Policy signOnlyPolicy) {
        new Expectations() {{
            signOnlyPolicy.isEmpty();
            result = false;
        }};

        boolean result3 = policyService.isNoSecurityPolicy(signOnlyPolicy);
        assertFalse(result3);
    }

    @Test
    public void testParsePolicyException() {
        final File domibusConfigLocation = new File("target/test-classes");
        String absolutePath = domibusConfigLocation.getAbsolutePath();

        PolicyBuilder pb = new PolicyBuilderImpl();
        new Expectations() {{
            busCore.getExtension(PolicyBuilder.class);
            result = pb;

            new MockUp<DomibusConfigLocationProvider>() {
                @Mock
                public String getDomibusConfigLocation() {
                    return absolutePath;
                }
            };
        }};
        try {
            policyService.parsePolicy("NonExistentFileLocation", SecurityProfile.RSA);
            fail();
        } catch (Exception e) {
            assertTrue(e instanceof DomibusCoreException, "Expecting DomibusCoreException");
        }
    }

    @Disabled
    @Test
    public void testSignOnlyPolicy() {
        final File domibusConfigLocation = new File("target/test-classes");
        String absolutePath = domibusConfigLocation.getAbsolutePath();

        PolicyBuilder pb = new PolicyBuilderImpl();
        new Expectations() {{
            busCore.getExtension(PolicyBuilder.class);
            result = pb;

            new MockUp<DomibusConfigLocationProvider>() {
                @Mock
                public String getDomibusConfigLocation() {
                    return absolutePath;
                }
            };
        }};

        Policy policy = policyService.parsePolicy( "policy/eDeliveryAS4Policy_test_signOnly.xml", SecurityProfile.RSA);
        assertTrue(policyService.isNoEncryptionPolicy(policy));
        policy = policyService.parsePolicy("policy/eDeliveryAS4Policy_test.xml", SecurityProfile.RSA);
        assertFalse(policyService.isNoEncryptionPolicy(policy));
        policy = policyService.parsePolicy( "policy/eDeliveryAS4Policy_test_donothing.xml", SecurityProfile.RSA);
        assertTrue(policyService.isNoEncryptionPolicy(policy));
    }

    @Test
    public void testGetPolicy() {
        final File domibusConfigLocation = new File("target/test-classes");
        String absolutePath = domibusConfigLocation.getAbsolutePath();

        PolicyBuilder pb = new PolicyBuilderImpl();
        new Expectations() {{
            busCore.getExtension(PolicyBuilder.class);
            result = pb;

            new MockUp<DomibusConfigLocationProvider>() {
                @Mock
                public String getDomibusConfigLocation() {
                    return absolutePath;
                }
            };
        }};

        LegConfiguration legConfiguration = new LegConfiguration();
        Security securityPolicy = new Security();
        securityPolicy.setPolicy("NonExistentPolicy");
        legConfiguration.setSecurity(securityPolicy);

        try {
            policyService.getPolicy(legConfiguration);
            fail();
        } catch (Exception e) {
            assertTrue(e instanceof DomibusCoreException, "Expecting DomibusCoreException");
        }
    }

}

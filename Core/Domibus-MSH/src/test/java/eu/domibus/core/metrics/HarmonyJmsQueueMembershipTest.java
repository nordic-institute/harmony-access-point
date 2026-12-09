package eu.domibus.core.metrics;

import com.codahale.metrics.Metric;
import eu.domibus.api.jms.JMSDestination;
import eu.domibus.api.jms.JMSManager;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.api.security.functions.AuthenticatedFunction;
import eu.domibus.api.server.ServerInfoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyJmsQueueMembershipTest {

    @Mock
    JMSManager jmsManager;

    @Mock
    AuthUtils authUtils;

    @Mock
    DomibusTaskExecutor domainTaskExecutor;

    @Mock
    ServerInfoService serverInfoService;

    @BeforeEach
    void theSecurityContextRunsTheFunctionItIsHanded() {
        when(authUtils.runFunctionWithSecurityContext(any(), eq("jms_metrics_user"), eq("jms_metrics_password"), eq(AuthRole.ROLE_AP_ADMIN)))
                .thenAnswer(invocation -> ((AuthenticatedFunction<?>) invocation.getArgument(0)).invoke());
    }

    @Test
    void aSharedQueueNameMakesAClusteredNodeReadyWithoutAskingTheServerName() {
        destinations("domibus.internal.dispatch.queue");

        assertTrue(clusteredNode().isNodeReady());

        verifyNoInteractions(serverInfoService);
    }

    @Test
    void twoSharedQueueNamesGiveTwoGauges() {
        destinations("domibus.internal.dispatch.queue", "domibus.internal.pull.queue");

        Map<String, Metric> metrics = clusteredNode().getMetrics();

        assertEquals(2, metrics.size());
        assertTrue(metrics.containsKey("domibus.internal.dispatch.queue"));
        assertTrue(metrics.containsKey("domibus.internal.pull.queue"));
    }

    @Test
    void aMemberOfThisServerIsIncluded() {
        destinations("serverA@domibus.internal.dispatch.queue");
        when(serverInfoService.getServerName()).thenReturn("serverA");

        Map<String, Metric> metrics = clusteredNode().getMetrics();

        assertEquals(1, metrics.size());
        assertTrue(metrics.containsKey("serverA@domibus.internal.dispatch.queue"));
    }

    @Test
    void aMemberOfAnotherServerIsExcluded() {
        destinations("serverB@domibus.internal.dispatch.queue");
        when(serverInfoService.getServerName()).thenReturn("serverA");

        assertTrue(clusteredNode().getMetrics().isEmpty());
    }

    @Test
    void aServerNameThatIsOnlyAPrefixOfTheMemberIsExcluded() {
        destinations("node10@domibus.internal.dispatch.queue");
        when(serverInfoService.getServerName()).thenReturn("node1");

        assertTrue(clusteredNode().getMetrics().isEmpty());
    }

    private JMSQueuesCountSet clusteredNode() {
        return new JMSQueuesCountSet(jmsManager, authUtils, domainTaskExecutor, 20, false, serverInfoService, true);
    }

    private void destinations(String... names) {
        TreeMap<String, JMSDestination> destinations = new TreeMap<>();
        for (String name : names) {
            JMSDestination destination = new JMSDestination();
            destination.setName(name);
            destinations.put(name, destination);
        }
        when(jmsManager.getDestinations()).thenReturn(destinations);
    }
}

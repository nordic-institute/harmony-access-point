package eu.domibus.core.clustering;

import eu.domibus.api.cluster.ClusterNodeIdentifierService;
import eu.domibus.api.multitenancy.lock.DomibusSynchronizationException;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.core.multitenancy.lock.SynchronizationService;
import eu.domibus.core.spring.DomibusApplicationContextListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyClusterNodeAssignmentTest {

    @Mock
    DomibusConfigurationService domibusConfigurationService;

    @Mock
    ClusterNodeIdentifierService clusterNodeIdentifierService;

    @Mock
    SynchronizationService synchronizationService;

    private HarmonyClusterNodeAssignment assignment() {
        return new HarmonyClusterNodeAssignment(domibusConfigurationService, clusterNodeIdentifierService,
                synchronizationService);
    }

    @Test
    void aClusteredDeploymentFetchesOrCreatesTheNodeIdentifierUnderTheBootstrapLock() {
        when(domibusConfigurationService.isClusterDeployment()).thenReturn(true);

        assignment().assignNodeIdentifier();

        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(synchronizationService).execute(task.capture(),
                eq(DomibusApplicationContextListener.SYNC_LOCK_KEY), isNull());
        verifyNoInteractions(clusterNodeIdentifierService);
        task.getValue().run();
        verify(clusterNodeIdentifierService).fetchOrCreateNodeId();
    }

    @Test
    void aSingleNodeAssignsNothingAndTakesNoLock() {
        when(domibusConfigurationService.isClusterDeployment()).thenReturn(false);

        assignment().assignNodeIdentifier();

        verifyNoInteractions(synchronizationService, clusterNodeIdentifierService);
    }

    @Test
    void anAssignmentThatCannotBeConfirmedPropagates() {
        when(domibusConfigurationService.isClusterDeployment()).thenReturn(true);
        DomibusSynchronizationException unconfirmed = new DomibusSynchronizationException("the lock row could not be taken");
        doThrow(unconfirmed).when(synchronizationService).execute(any(Runnable.class), any(), any());

        DomibusSynchronizationException refused = assertThrows(DomibusSynchronizationException.class,
                () -> assignment().assignNodeIdentifier());

        assertSame(unconfirmed, refused);
    }
}

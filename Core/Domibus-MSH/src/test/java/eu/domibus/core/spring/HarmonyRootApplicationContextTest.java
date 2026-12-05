package eu.domibus.core.spring;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.spring.SpringContextProvider;
import eu.domibus.core.certificate.HarmonyTlsResourceAuthority;
import eu.domibus.core.certificate.provision.HarmonyIdentityMaterialAdmission;
import eu.domibus.core.clustering.HarmonyClusterNodeAssignment;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockServletContext;

import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class HarmonyRootApplicationContextTest {

    private final HarmonyPropertyStore store = mock(HarmonyPropertyStore.class);

    private final DomibusLocalCacheService cache = mock(DomibusLocalCacheService.class);

    private final HarmonyTlsResourceAuthority tlsResourceAuthority = mock(HarmonyTlsResourceAuthority.class);

    private final HarmonyEncryptionKeyFile encryptionKeyFile = mock(HarmonyEncryptionKeyFile.class);

    private final HarmonyClusterNodeAssignment nodeAssignment = mock(HarmonyClusterNodeAssignment.class);

    private final HarmonyIdentityMaterialAdmission identityAdmission = mock(HarmonyIdentityMaterialAdmission.class);

    private final Runnable consumerBuilt = mock(Runnable.class);

    private ApplicationContext heldBeforeTheCase;

    @BeforeEach
    void isolateTheContextHolder() {
        heldBeforeTheCase = SpringContextProvider.getApplicationContext();
    }

    @AfterEach
    void restoreTheContextHolder() {
        new SpringContextProvider().setApplicationContext(heldBeforeTheCase);
    }

    @Test
    void runsTheSixStepsInOrderBeforeAnOrdinaryConsumerIsBuilt() {
        HarmonyRootApplicationContext context = contextWithAnOrdinaryConsumer();

        context.refresh();

        InOrder order = inOrder(store, cache, tlsResourceAuthority, encryptionKeyFile, nodeAssignment, identityAdmission, consumerBuilt);
        order.verify(store).refreshSnapshot();
        order.verify(cache).clearCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE);
        order.verify(tlsResourceAuthority).requireCoherentDeclarations();
        order.verify(encryptionKeyFile).provisionAtConfiguredLocation();
        order.verify(nodeAssignment).assignNodeIdentifier();
        order.verify(identityAdmission).admit();
        order.verify(consumerBuilt).run();
        context.close();
    }

    @Test
    void theAdmissionRunsWithTheContextHolderAlreadyHoldingThisContext() {
        AtomicReference<ApplicationContext> heldAtAdmission = new AtomicReference<>();
        doAnswer(invocation -> {
            heldAtAdmission.set(SpringContextProvider.getApplicationContext());
            return null;
        }).when(identityAdmission).admit();
        HarmonyRootApplicationContext context = contextWithAnOrdinaryConsumer();

        context.refresh();

        Assertions.assertSame(context, heldAtAdmission.get());
        context.close();
    }

    @Test
    void aStoreThatCannotBeReadFailsTheRefreshBeforeAnyOrdinaryConsumer() {
        IllegalStateException unreadable = new IllegalStateException("the configuration store cannot be read");
        doThrow(unreadable).when(store).refreshSnapshot();
        HarmonyRootApplicationContext context = contextWithAnOrdinaryConsumer();

        IllegalStateException refused = Assertions.assertThrows(IllegalStateException.class, context::refresh);

        Assertions.assertSame(unreadable, refused);
        verify(store).refreshSnapshot();
        verifyNoInteractions(cache, tlsResourceAuthority, encryptionKeyFile, nodeAssignment, identityAdmission, consumerBuilt);
    }

    @Test
    void aTlsDeclarationThatContradictsTheConnectorFailsTheRefreshOverTheLoadedStore() {
        IllegalStateException conflict = new IllegalStateException("the declared credential does not match");
        doThrow(conflict).when(tlsResourceAuthority).requireCoherentDeclarations();
        HarmonyRootApplicationContext context = contextWithAnOrdinaryConsumer();

        IllegalStateException refused = Assertions.assertThrows(IllegalStateException.class, context::refresh);

        Assertions.assertSame(conflict, refused);
        verify(store).refreshSnapshot();
        verify(cache).clearCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE);
        verifyNoInteractions(encryptionKeyFile, nodeAssignment, identityAdmission, consumerBuilt);
    }

    @Test
    void aKeyArmThatRefusesFailsTheRefreshAfterTheTlsCheckAndBeforeThePreparation() {
        IllegalStateException keyLost = new IllegalStateException("the key is gone while rows are encrypted under it");
        doThrow(keyLost).when(encryptionKeyFile).provisionAtConfiguredLocation();
        HarmonyRootApplicationContext context = contextWithAnOrdinaryConsumer();

        IllegalStateException refused = Assertions.assertThrows(IllegalStateException.class, context::refresh);

        Assertions.assertSame(keyLost, refused);
        verify(tlsResourceAuthority).requireCoherentDeclarations();
        verifyNoInteractions(nodeAssignment, identityAdmission, consumerBuilt);
    }

    @Test
    void aNodeAssignmentThatCannotBeConfirmedFailsTheRefreshBeforeTheAdmission() {
        IllegalStateException unconfirmed = new IllegalStateException("the node identifier could not be confirmed");
        doThrow(unconfirmed).when(nodeAssignment).assignNodeIdentifier();
        HarmonyRootApplicationContext context = contextWithAnOrdinaryConsumer();

        IllegalStateException refused = Assertions.assertThrows(IllegalStateException.class, context::refresh);

        Assertions.assertSame(unconfirmed, refused);
        verify(encryptionKeyFile).provisionAtConfiguredLocation();
        verifyNoInteractions(identityAdmission, consumerBuilt);
    }

    @Test
    void anIdentityAdmissionThatRefusesFailsTheRefreshAfterThePreparationAndBeforeAnyOrdinaryConsumer() {
        IllegalStateException identityLost = new IllegalStateException("the identity keystore is gone while its establishment is on record");
        doThrow(identityLost).when(identityAdmission).admit();
        HarmonyRootApplicationContext context = contextWithAnOrdinaryConsumer();

        IllegalStateException refused = Assertions.assertThrows(IllegalStateException.class, context::refresh);

        Assertions.assertSame(identityLost, refused);
        verify(nodeAssignment).assignNodeIdentifier();
        verifyNoInteractions(consumerBuilt);
    }

    private HarmonyRootApplicationContext contextWithAnOrdinaryConsumer() {
        HarmonyRootApplicationContext context = new HarmonyRootApplicationContext();
        context.setServletContext(new MockServletContext());
        context.addBeanFactoryPostProcessor(beanFactory -> {
            DefaultListableBeanFactory registry = (DefaultListableBeanFactory) beanFactory;
            registry.registerBeanDefinition("store", BeanDefinitionBuilder
                    .genericBeanDefinition(HarmonyPropertyStore.class, () -> store).getBeanDefinition());
            registry.registerBeanDefinition("cache", BeanDefinitionBuilder
                    .genericBeanDefinition(DomibusLocalCacheService.class, () -> cache).getBeanDefinition());
            registry.registerBeanDefinition("tlsResourceAuthority", BeanDefinitionBuilder
                    .genericBeanDefinition(HarmonyTlsResourceAuthority.class, () -> tlsResourceAuthority).getBeanDefinition());
            registry.registerBeanDefinition("encryptionKeyFile", BeanDefinitionBuilder
                    .genericBeanDefinition(HarmonyEncryptionKeyFile.class, () -> encryptionKeyFile).getBeanDefinition());
            registry.registerBeanDefinition("springContextProvider", BeanDefinitionBuilder
                    .genericBeanDefinition(SpringContextProvider.class).getBeanDefinition());
            registry.registerBeanDefinition("nodeAssignment", BeanDefinitionBuilder
                    .genericBeanDefinition(HarmonyClusterNodeAssignment.class, () -> nodeAssignment).getBeanDefinition());
            registry.registerBeanDefinition("identityAdmission", BeanDefinitionBuilder
                    .genericBeanDefinition(HarmonyIdentityMaterialAdmission.class, () -> identityAdmission).getBeanDefinition());
            registry.registerBeanDefinition("ordinaryConsumer", BeanDefinitionBuilder
                    .genericBeanDefinition(OrdinaryConsumer.class, () -> new OrdinaryConsumer(consumerBuilt))
                    .getBeanDefinition());
        });
        return context;
    }

    private static final class OrdinaryConsumer {

        OrdinaryConsumer(Runnable built) {
            built.run();
        }
    }
}

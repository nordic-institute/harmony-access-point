package eu.domibus.core.jpa;

import eu.domibus.api.datasource.DataSourceConstants;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.property.PrimitivePropertyTypesManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DATASOURCE_REPLICA_URL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BaseDatasourceConfigurationTest {

    interface ClosablePool extends DataSource, AutoCloseable {
    }

    @Test
    void withoutAReplicaUrlThereIsNoReadOnlyBeanAndTheRoutingReadsThroughTheReadWritePool() throws Exception {
        ClosablePool mainPool = mock(ClosablePool.class);
        WrappingPostProcessor wrapping = new WrappingPostProcessor();
        TransactionRoutingDataSource routing;
        DataSource readWriteBean;

        try (AnnotationConfigApplicationContext context = context("", mainPool, null, wrapping)) {
            readWriteBean = context.getBean("readWriteDataSource", DataSource.class);
            assertFalse(context.getBeansOfType(DataSource.class).containsKey("readOnlyDataSource"),
                    "no replica, no read-only datasource bean (the factory method's null is a NullBean, never a datasource)");
            routing = context.getBean(DataSourceConstants.DOMIBUS_JDBC_DATA_SOURCE, TransactionRoutingDataSource.class);
        }

        assertSame(readWriteBean, routing.getResolvedDataSources().get(DataSourceType.READ_WRITE));
        assertFalse(routing.getResolvedDataSources().containsKey(DataSourceType.READ_ONLY));
        assertSame(readWriteBean, routing.getResolvedDefaultDataSource());
        assertEquals(List.of("readWriteDataSource"), wrapping.processedNames, "the main pool is processed once, under its own name");
        assertSame(wrapping.wrappedOf(mainPool), readWriteBean, "the routing's target is the processed bean");
        verify(mainPool, times(1)).close();
    }

    @Test
    void withAReplicaUrlEachPoolIsItsOwnBeanProcessedOnceAndClosedOnce() throws Exception {
        ClosablePool mainPool = mock(ClosablePool.class);
        ClosablePool replicaPool = mock(ClosablePool.class);
        WrappingPostProcessor wrapping = new WrappingPostProcessor();
        TransactionRoutingDataSource routing;
        DataSource readWriteBean;
        DataSource readOnlyBean;

        try (AnnotationConfigApplicationContext context = context("jdbc:replica", mainPool, replicaPool, wrapping)) {
            readWriteBean = context.getBean("readWriteDataSource", DataSource.class);
            readOnlyBean = context.getBean("readOnlyDataSource", DataSource.class);
            routing = context.getBean(DataSourceConstants.DOMIBUS_JDBC_DATA_SOURCE, TransactionRoutingDataSource.class);
        }

        assertSame(readWriteBean, routing.getResolvedDataSources().get(DataSourceType.READ_WRITE));
        assertSame(readOnlyBean, routing.getResolvedDataSources().get(DataSourceType.READ_ONLY));
        assertSame(wrapping.wrappedOf(mainPool), readWriteBean);
        assertSame(wrapping.wrappedOf(replicaPool), readOnlyBean);
        assertEquals(List.of("readWriteDataSource", "readOnlyDataSource"), wrapping.processedNames);
        verify(mainPool, times(1)).close();
        verify(replicaPool, times(1)).close();
    }

    private static AnnotationConfigApplicationContext context(String replicaUrl, DataSource mainPool,
                                                              DataSource replicaPool, WrappingPostProcessor wrapping) {
        DomibusPropertyProvider provider = mock(DomibusPropertyProvider.class);
        when(provider.getProperty(DOMIBUS_DATASOURCE_REPLICA_URL)).thenReturn(replicaUrl);
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean(DomibusPropertyProvider.class, () -> provider);
        context.registerBean(PrimitivePropertyTypesManager.class, () -> mock(PrimitivePropertyTypesManager.class));
        context.registerBean(BeanPostProcessor.class, () -> wrapping);
        context.registerBean(TwoPoolsConfiguration.class, () -> new TwoPoolsConfiguration(provider, mainPool, replicaPool));
        context.refresh();
        return context;
    }

    static class WrappingPostProcessor implements BeanPostProcessor {

        final List<String> processedNames = new ArrayList<>();
        private final List<DelegatingDataSource> wrappers = new ArrayList<>();

        @Override
        public Object postProcessAfterInitialization(Object bean, String beanName) {
            if (!(bean instanceof DataSource dataSource) || bean instanceof TransactionRoutingDataSource) {
                return bean;
            }
            processedNames.add(beanName);
            DelegatingDataSource wrapper = new DelegatingDataSource(dataSource);
            wrappers.add(wrapper);
            return wrapper;
        }

        DataSource wrappedOf(DataSource raw) {
            for (DelegatingDataSource wrapper : wrappers) {
                if (wrapper.getTargetDataSource() == raw) {
                    return wrapper;
                }
            }
            return fail("no wrapper holds the given pool");
        }
    }

    static class TwoPoolsConfiguration extends BaseDatasourceConfiguration {

        private final DataSource mainPool;
        private final DataSource replicaPool;

        TwoPoolsConfiguration(DomibusPropertyProvider domibusPropertyProvider, DataSource mainPool, DataSource replicaPool) {
            super(domibusPropertyProvider, mock(PrimitivePropertyTypesManager.class));
            this.mainPool = mainPool;
            this.replicaPool = replicaPool;
        }

        @Override
        protected DataSource getReadWriteDataSource() {
            return mainPool;
        }

        @Override
        protected DataSource getReadOnlyDataSource() {
            return replicaPool != null ? replicaPool : fail("no replica URL is set, so no replica datasource is built");
        }
    }
}

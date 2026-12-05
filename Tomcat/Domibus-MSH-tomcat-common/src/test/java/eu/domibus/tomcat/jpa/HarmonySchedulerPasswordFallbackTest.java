package eu.domibus.tomcat.jpa;

import com.zaxxer.hikari.HikariDataSource;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.property.PrimitivePropertyTypesManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonySchedulerPasswordFallbackTest {

    private static final String MAIN_PASSWORD = "main-datasource-password";

    private static final String SCHEDULER_PASSWORD = "scheduler-datasource-password";

    @Mock
    private DomibusPropertyProvider propertyProvider;

    @Mock
    private PrimitivePropertyTypesManager primitivePropertyTypesManager;

    @Mock
    private TomcatDatasourceHelper tomcatDatasourceHelper;

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void aBlankSchedulerPasswordReadsTheMainDatasourcePassword(String schedulerPassword) {
        givenAnInertSchedulerPool(schedulerPassword);
        when(propertyProvider.getProperty(DOMIBUS_DATASOURCE_PASSWORD)).thenReturn(MAIN_PASSWORD);

        try (HikariDataSource dataSource = schedulerDataSource()) {
            assertEquals(MAIN_PASSWORD, dataSource.getPassword());
        }
    }

    @Test
    void anExplicitSchedulerPasswordWins() {
        givenAnInertSchedulerPool(SCHEDULER_PASSWORD);

        try (HikariDataSource dataSource = schedulerDataSource()) {
            assertEquals(SCHEDULER_PASSWORD, dataSource.getPassword());
        }
    }

    private void givenAnInertSchedulerPool(String schedulerPassword) {
        when(propertyProvider.getProperty(DOMIBUS_QUARTZ_DATASOURCE_JNDI_NAME)).thenReturn("");
        when(propertyProvider.getProperty(DOMIBUS_QUARTZ_DATASOURCE_DRIVER_CLASS_NAME)).thenReturn("org.h2.Driver");
        when(propertyProvider.getProperty(DOMIBUS_QUARTZ_DATASOURCE_URL)).thenReturn("jdbc:h2:mem:scheduler-password-fallback");
        when(propertyProvider.getProperty(DOMIBUS_QUARTZ_DATASOURCE_USER)).thenReturn("scheduler");
        when(propertyProvider.getProperty(DOMIBUS_QUARTZ_DATASOURCE_PASSWORD)).thenReturn(schedulerPassword);
        when(propertyProvider.getIntegerProperty(DOMIBUS_QUARTZ_DATASOURCE_MAX_LIFETIME)).thenReturn(1800);
        when(propertyProvider.getIntegerProperty(DOMIBUS_QUARTZ_DATASOURCE_MAX_POOL_SIZE)).thenReturn(2);
        when(propertyProvider.getIntegerProperty(DOMIBUS_QUARTZ_DATASOURCE_CONNECTION_TIMEOUT)).thenReturn(30);
        when(propertyProvider.getIntegerProperty(DOMIBUS_QUARTZ_DATASOURCE_IDLE_TIMEOUT)).thenReturn(600);
        when(propertyProvider.getIntegerProperty(DOMIBUS_QUARTZ_DATASOURCE_MINIMUM_IDLE)).thenReturn(1);
        when(propertyProvider.getProperty(DOMIBUS_QUARTZ_DATASOURCE_POOL_NAME)).thenReturn("scheduler-password-fallback");
    }

    private HikariDataSource schedulerDataSource() {
        return (HikariDataSource) new TomcatDatasourceConfiguration(propertyProvider, primitivePropertyTypesManager,
                tomcatDatasourceHelper).quartzDatasource();
    }
}

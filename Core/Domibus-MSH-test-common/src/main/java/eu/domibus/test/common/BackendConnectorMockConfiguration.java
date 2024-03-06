package eu.domibus.test.common;


import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;

@Configuration
public class BackendConnectorMockConfiguration {

    @Bean
    @Scope(BeanDefinition.SCOPE_PROTOTYPE)
    public BackendConnectorMock backendConnectorMock() {
        return new BackendConnectorMock(BackendConnectorMock.BACKEND_CONNECTOR_NAME);
    }
}

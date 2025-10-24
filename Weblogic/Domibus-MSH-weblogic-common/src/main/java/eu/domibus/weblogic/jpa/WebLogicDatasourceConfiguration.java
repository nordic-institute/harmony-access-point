package eu.domibus.weblogic.jpa;

import eu.domibus.api.datasource.DataSourceConstants;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.jpa.BaseJndiDatasourceConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jndi.JndiObjectFactoryBean;

/**
 * @author Cosmin Baciu
 * @since 4.2
 */
@Configuration
public class WebLogicDatasourceConfiguration extends BaseJndiDatasourceConfiguration {
    private JndiObjectFactoryBean jndiObjectFactoryDomibusBean;
    private JndiObjectFactoryBean jndiObjectFactoryQuartzBean;

    @Bean(DataSourceConstants.DOMIBUS_JDBC_DATA_SOURCE)
    public JndiObjectFactoryBean domibusDatasource(DomibusPropertyProvider domibusPropertyProvider) {
        return getJndiObjectFactoryBean(domibusPropertyProvider, jndiObjectFactoryDomibusBean, DomibusPropertyMetadataManagerSPI.DOMIBUS_JDBC_DATASOURCE_JNDI_NAME);
    }

    @Bean(DataSourceConstants.DOMIBUS_JDBC_QUARTZ_DATA_SOURCE)
    public JndiObjectFactoryBean quartzDatasource(DomibusPropertyProvider domibusPropertyProvider) {
        return getJndiObjectFactoryBean(domibusPropertyProvider, jndiObjectFactoryQuartzBean, DomibusPropertyMetadataManagerSPI.DOMIBUS_JDBC_DATASOURCE_QUARTZ_JNDI_NAME);
    }
}

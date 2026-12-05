package eu.domibus.core.jpa;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.jndi.JndiObjectFactoryBean;

import javax.sql.DataSource;

/**
 * @author Ion Perpegel
 * @since 5.2
 *
 * This class should not be annotated with @Configuration because it is done only in weblogic and wildfly servers and not in tomcat
 */
public abstract class BaseJndiDatasourceConfiguration {
    private static final DomibusLogger LOGGER = DomibusLoggerFactory.getLogger(BaseJndiDatasourceConfiguration.class);

    protected synchronized JndiObjectFactoryBean getJndiObjectFactoryBean(DomibusPropertyProvider domibusPropertyProvider,
                                                                        JndiObjectFactoryBean jndiObjectFactoryBean,
                                                                        String dataSourceJndiPropertyName) {
        if (jndiObjectFactoryBean == null) {
            jndiObjectFactoryBean = new JndiObjectFactoryBean();
            jndiObjectFactoryBean.setExpectedType(DataSource.class);
            String jndiName = domibusPropertyProvider.getProperty(dataSourceJndiPropertyName);

            LOGGER.debug("Configured property [{}] with [{}]", dataSourceJndiPropertyName, jndiName);
            jndiObjectFactoryBean.setJndiName(jndiName);
        }
        return jndiObjectFactoryBean;
    }

}

package eu.domibus.configuration.api;


import java.util.List;

public interface DomibusConfigurationProvider {

    //the location of the jar file containing the custom configuration provider
    String DOMIBUS_CONFIGURATION_PROVIDER_LOCATION = "domibus.configuration.provider.location";

    //the configuration provider class which will be loaded from the configuration provider jar
    String DOMIBUS_CONFIGURATION_PROVIDER_CLASS = "domibus.configuration.provider.class";

    String getName();

    void initialize();

    //get a Domibus configuration resource or a jar file: domibus.properties, domains/super-domibus.properties, domains/tenant1-domibus.properties, plugins/config/ws-plugin.properties, etc
    DomibusResource getFile(String name);//relative to the domibus/config directory

    //get the list of available domains so that we can get the resources via the getConfigurationFile
    List<String> getDomains();

    //find configuration files for the plugins, plugins/domains, extension, extension/domains
    List<DomibusResource> findConfigurationFiles(String parent, String pattern);//relative to the domibus/config directory
}

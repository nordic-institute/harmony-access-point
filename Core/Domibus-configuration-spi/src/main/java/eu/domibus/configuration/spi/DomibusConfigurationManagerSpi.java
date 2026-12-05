package eu.domibus.configuration.spi;


import java.io.IOException;
import java.util.List;

/**
 * This SPI may be implemented to retrieve the configuration from a custom location eg S3
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
public interface DomibusConfigurationManagerSpi {

    //the location of the jar file containing the custom configuration provider
    String DOMIBUS_CONFIGURATION_PROVIDER_LOCATION = "domibus.configuration.provider.location";

    //the configuration provider class which will be loaded from the configuration provider jar
    String DOMIBUS_CONFIGURATION_PROVIDER_CLASS = "domibus.configuration.provider.class";

    /**
     * The name of the configuration provider
     */
    String getName();

    /**
     * It is called by Domibus to initialize the configuration provider
     */
    void initialize();

    /**
     * Retrieve a Domibus configuration resource or a jar file: eg domibus.properties, domains/super-domibus.properties, domains/tenant1-domibus.properties, plugins/config/ws-plugin.properties, etc
     *
     * @param location    The location of the resource relative to the domibus/config directory
     * @param description The description of the resource, it can contain the name or the type of the resource eg domibus.properties, pluginJar, extensionJar, etc
     * @return The retrieved resource
     * @throws DomibusConfigurationManagerSpiException if the resource cannot be read
     */
    DomibusResource getResource(String location, String description) throws DomibusConfigurationManagerSpiException;

    /**
     * check if the file exists
     *
     * @param location    The location of the resource relative to the domibus/config directory
     * @return true if the file exists
     */
    boolean exists(String location);

    /**
     * Stores the Domibus resource into the provided location. Will close domibusResource
     *
     * @param domibusResource The Domibus resource to store
     * @throws DomibusConfigurationManagerSpiException if the resource cannot be written at the location
     */
    void storeResource(DomibusResource domibusResource) throws DomibusConfigurationManagerSpiException;

    /**
     * Stores the Domibus resource at a location that holds nothing, refusing one that is already
     * taken instead of replacing it. Will close domibusResource.
     *
     * <p>The caller's part of the contract: it holds the arbitration agreed for that location, from
     * the moment it observed the absence until this call returns. This is not a compare and set
     * over the storage, so a writer outside that arbitration is outside the contract, and the
     * refusal below only excludes the writers that share it.
     *
     * <p>A provider that cannot publish a complete resource without replacing whatever is there
     * refuses the capability, which is what this default does, so an existing provider keeps
     * loading and no caller silently falls back to replacing.
     *
     * @param domibusResource The Domibus resource to create
     * @throws DomibusConfigurationManagerSpiException if the location is taken, if the provider
     *                                                 does not support creating, or if the resource
     *                                                 cannot be written at the location
     */
    default void createResource(DomibusResource domibusResource) throws DomibusConfigurationManagerSpiException {
        DomibusConfigurationManagerSpiException refusal = new DomibusConfigurationManagerSpiException(
                "Configuration provider [" + getName() + "] cannot create a resource at ["
                        + domibusResource.getLocation() + "]: it can only replace what is already there");
        try {
            domibusResource.close();
        } catch (IOException closeFailure) {
            refusal.addSuppressed(closeFailure);
        }
        throw refusal;
    }

    /**
     * Closes the Domibus resource and deletes the file associated with it
     *
     * @param domibusResource The resource to delete
     * @throws DomibusConfigurationManagerSpiException if the resource cannot be deleted
     */
    void deleteResource(DomibusResource domibusResource) throws DomibusConfigurationManagerSpiException;

    /**
     * Backup the provided Domibus resource into the provided location. Does not close domibusResource
     *
     * @param domibusResource The Domibus resource to backup
     * @param location        The backup location is relative to the original resource location
     * @throws DomibusConfigurationManagerSpiException if the resource cannot be saved
     */
    void backupResource(DomibusResource domibusResource, String location) throws DomibusConfigurationManagerSpiException;

    /**
     * Get the list of available domains in case of multitenant deployment. It is used by Domibus to get the domain configuration resources
     *
     * @return The list of available domains
     * @throws DomibusConfigurationManagerSpiException if the resource is not accessible
     */
    List<String> getDomains() throws DomibusConfigurationManagerSpiException;

    /**
     * Find the Domibus configuration resources in the specified parent location based on a pattern eg files for the plugins, plugins/domains, extension, extension/domains
     *
     * @param parent         The parent location where to look for resources
     * @param pattern        The pattern to use for matching the resources
     * @param searchStrategy Which strategy to use for searching for files
     * @param description    The description of the resource normally it is a value from DomibusResourceType class. It can contain the name or the type of the resource eg domibus.properties, pluginJar, extensionJar, etc
     * @return The found resources
     * @throws DomibusConfigurationManagerSpiException if the resource cannot be found
     */
    List<DomibusResource> findFiles(String parent,
                                    String pattern,
                                    SearchStrategy searchStrategy,
                                    List<String> excludeIfContaining,
                                    String description) throws DomibusConfigurationManagerSpiException;

}

package eu.domibus.api.pmode;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
public interface PModeInitializer {

    /**
     * Uploads a default Domibus Pmode with blue and red parties in case there is no PMode present in the database.
     */
    void initializePModeIfNotPresent();
}

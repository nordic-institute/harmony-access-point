package eu.domibus.configuration.spi;

public enum SearchStrategy {

    /**
     * Search only the current location(first level)
     */
    CURRENT_LOCATION,

    /**
     * Search in the current location and all descendants(all levels)
     */
    CURRENT_LOCATION_AND_DESCENDANTS;
}

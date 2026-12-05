package eu.domibus.configuration.spi;

/**
 * There is nothing at the location, confirmed by inspecting it. A provider raises this only when
 * it looked and found the name free, never when it could not look and never when the resource was
 * there and then failed to open.
 *
 * <p>The distinction is the point of the type. A caller that settles new material on an absence
 * has to act on an answer rather than on an unanswered question, so everything indeterminate stays
 * an ordinary {@link DomibusConfigurationManagerSpiException} and only a confirmed absence carries
 * this one.
 */
public class DomibusResourceNotFoundException extends DomibusConfigurationManagerSpiException {

    public DomibusResourceNotFoundException(String message) {
        super(message);
    }
}

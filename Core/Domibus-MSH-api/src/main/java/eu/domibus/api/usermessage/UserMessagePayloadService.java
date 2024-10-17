package eu.domibus.api.usermessage;

import javax.activation.DataHandler;

/**
 * @author François Gautier
 * @since 5.2
 */
public interface UserMessagePayloadService {

    long getLength(DataHandler dataHandler);

}

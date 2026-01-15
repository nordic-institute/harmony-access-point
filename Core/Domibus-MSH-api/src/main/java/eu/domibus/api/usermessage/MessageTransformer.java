package eu.domibus.api.usermessage;

import eu.domibus.api.model.UserMessage;

public interface MessageTransformer<T> {
    UserMessage transformFrom(T submission) throws Exception;
}

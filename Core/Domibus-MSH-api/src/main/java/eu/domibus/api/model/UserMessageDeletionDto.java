package eu.domibus.api.model;

import eu.domibus.common.MessageDeleteScope;

public class UserMessageDeletionDto {
    private final UserMessageLogDto userMessageLogDto;
    private final MessageDeleteScope messageDeleteScope;

    public UserMessageDeletionDto(UserMessageLogDto userMessageLogDto, MessageDeleteScope messageDeleteScope) {
        this.userMessageLogDto = userMessageLogDto;
        this.messageDeleteScope = messageDeleteScope;
    }

    public UserMessageLogDto getUserMessageLogDto() {
        return userMessageLogDto;
    }

    public MessageDeleteScope getMessageDeleteScope() {
        return messageDeleteScope;
    }

    @Override
    public String toString() {
        return "UserMessageDeletionDto{" +
                "userMessageLogDto=" + userMessageLogDto +
                ", messageDeleteScope=" + messageDeleteScope +
                '}';
    }
}

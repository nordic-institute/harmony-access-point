package eu.domibus.ext.delegate.services.message;

import eu.domibus.api.model.UserMessage;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.api.util.DomibusStringUtil;
import eu.domibus.ext.services.MessageExtService;
import eu.domibus.plugin.Submission;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * @author Sebastian-Ion TINCU
 * @since 4.1
 */
@Service
public class MessageServiceImpl implements MessageExtService {

    private final DomibusStringUtil domibusStringUtil;
    private final UserMessageService userMessageService;

    public MessageServiceImpl(DomibusStringUtil domibusStringUtil, UserMessageService userMessageService) {
        this.domibusStringUtil = domibusStringUtil;
        this.userMessageService = userMessageService;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String cleanMessageIdentifier(String messageId) {
        return StringUtils.trimToEmpty(messageId);
    }

    @Override
    public boolean isTrimmedStringLengthLongerThanDefaultMaxLength(String messageId){
        return domibusStringUtil.isTrimmedStringLengthLongerThanDefaultMaxLength(messageId);
    }

    @Override
    public String sanitizeFileName(String fileName){
        return domibusStringUtil.sanitizeFileName(fileName);
    }

    @Override
    public Date getUserMessageTimestamp(Submission submission) {
        UserMessage userMessage = userMessageService.getByMessageEntityId(submission.getMessageEntityId());
        return userMessage.getTimestamp();
    }
}

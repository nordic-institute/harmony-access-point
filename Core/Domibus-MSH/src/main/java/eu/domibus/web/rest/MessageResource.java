package eu.domibus.web.rest;

import eu.domibus.api.messaging.MessageNotFoundException;
import eu.domibus.api.messaging.MessagingException;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.MessageType;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.usermessage.UserMessageRestoreService;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.ext.exceptions.DomibusErrorCode;
import eu.domibus.ext.exceptions.MessageExtException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.ro.ErrorRO;
import eu.domibus.web.rest.ro.MessageLogFilterRequestRO;
import eu.domibus.web.rest.ro.MessageLogRO;
import io.swagger.v3.oas.annotations.Operation;
import eu.domibus.web.rest.ro.RestoreSelectedFailedMessagesResponseRO;
import eu.domibus.api.usermessage.RestoreFailedMessagesResponse;
import org.apache.commons.lang3.ArrayUtils;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;

/**
 * Created by musatmi on 10/05/2017.
 */
@RestController
@RequestMapping(value = "/rest")
public class MessageResource {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageResource.class);
    private static final String PROPERTY_MESSAGE_STATUS = "messageStatus";

    private final UserMessageService userMessageService;

    private final ErrorHandlerService errorHandlerService;

    protected DomibusPropertyProvider domibusPropertyProvider;

    private final UserMessageRestoreService restoreService;

    private final RequestFilterUtils requestFilterUtils;

    public MessageResource(UserMessageService userMessageService, ErrorHandlerService errorHandlerService, DomibusPropertyProvider domibusPropertyProvider,
                           UserMessageRestoreService restoreService,  RequestFilterUtils requestFilterUtils) {
        this.userMessageService = userMessageService;
        this.errorHandlerService = errorHandlerService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.restoreService = restoreService;
        this.requestFilterUtils = requestFilterUtils;
    }

    @ExceptionHandler({MessagingException.class})
    public ResponseEntity<ErrorRO> handleMessagingException(MessagingException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.EXPECTATION_FAILED);
    }

    @ExceptionHandler({eu.domibus.messaging.MessageNotFoundException.class})
    public ResponseEntity<ErrorRO> handleMessageNotFoundException(eu.domibus.messaging.MessageNotFoundException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.NOT_FOUND);
    }

    @Operation(description = "Resend directly a message that is in WAITING_FOR_RETRY, SEND_ENQUEUED or SEND_FAILURE status")
    @RequestMapping(path = "/internal/admin/message/restore", method = RequestMethod.PUT)
    public void resend(@RequestParam(value = "messageId", required = true) String messageId) {
        restoreService.resendEnqueuedFailedOrWaitingMessage(messageId);
    }

    @Operation(description = "Resend directly a list of failed messages")
    @PutMapping("/internal/admin/message/failed/restore/selected")
    public ResponseEntity<RestoreSelectedFailedMessagesResponseRO> restoreSelectedFailedMessages(@RequestBody List<MessageLogRO> messageLogEntries) {
        int total = 0;
        if (messageLogEntries != null) {
            total = messageLogEntries.size();
        }
        LOG.info("Restoring [{}] Selected Failed Messages...", total);

        RestoreSelectedFailedMessagesResponseRO response = new RestoreSelectedFailedMessagesResponseRO();
        response.setTotalSelected(total);

        if (total == 0) {
            response.computeMessage();
            return ResponseEntity.ok(response);
        }

        List<String> messageIds = messageLogEntries.stream()
                .map(MessageLogRO::getMessageId)
                .toList();

        for (String messageId : messageIds) {
            try {
                LOG.debug("Restoring message with ID [{}]", messageId);
                restoreService.restoreFailedMessage(messageId);
                response.addRestoredMessageId(messageId);
            } catch (Exception e) {
                LOG.error("Failed to restore message [{}]", messageId, e);
                response.addFailedMessage(messageId, e.getMessage());
            }
        }

        response.computeMessage();

        return ResponseEntity.ok(response);
    }

    @Operation(description = "Resend all failed messages using a filter. Uses TB_MESSAGES_TO_RESEND table and the MessageResendJob")
    @PutMapping(value = "/internal/admin/message/failed/restore/filtered")
    public ResponseEntity<RestoreFailedMessagesResponse> restoreFilteredFailedMessages(@RequestBody MessageLogFilterRequestRO request) {
        LOG.debug("Resend all failed messages with filter");

        HashMap<String, Object> filters = requestFilterUtils.createFilterMap(request);
        requestFilterUtils.setDefaultFilters(request, filters);
        filters.put(PROPERTY_MESSAGE_STATUS, MessageStatus.SEND_FAILURE);

        if (request.getMessageType() == MessageType.SIGNAL_MESSAGE) {
            throw new MessageExtException(DomibusErrorCode.DOM_001, "This feature works only for user messages.");
        }
        if (request.getMessageStatus() != null && request.getMessageStatus() != MessageStatus.SEND_FAILURE) {
            throw new MessageExtException(DomibusErrorCode.DOM_001, "This feature works only for messages in SEND_FAILURE.");
        }

        RestoreFailedMessagesResponse result = restoreService.restoreFailedMessagesWithJob(filters, request.getMessageType());
        return ResponseEntity.ok(result);
    }

    @RequestMapping(value = "/internal/user/message/download")
    public ResponseEntity<ByteArrayResource> downloadUserMessage(@RequestParam(value = "messageId", required = true) String messageId,
                                                                 @RequestParam(value = "mshRole") MSHRole mshRole)
            throws MessageNotFoundException, IOException {
        try {
            byte[] zip = userMessageService.getMessageWithAttachmentsAsZip(messageId, mshRole);

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("application/zip"))
                    .header("content-disposition", "attachment; filename=" + messageId + ".zip")
                    .body(new ByteArrayResource(zip));
        } catch (Exception ex) {
            LOG.warn("Could not get content for user message [{}]; returning empty.", messageId, ex);
            return ResponseEntity.noContent().build();
        }
    }

    @RequestMapping(value = "/internal/user/message/exists", method = RequestMethod.GET)
    public void checkCanDownload(@RequestParam(value = "messageId") String messageId,
                                 @RequestParam(value = "mshRole") MSHRole mshRole) {
        userMessageService.checkCanGetMessageContent(messageId, mshRole);
    }

    @GetMapping(value = "/internal/user/message/envelopes")
    public ResponseEntity<ByteArrayResource> downloadEnvelopes(@RequestParam(value = "messageId", required = true) String messageId,
                                                               @RequestParam(value = "mshRole") MSHRole mshRole) {
        return getByteArrayResourceResponseEntity(messageId, mshRole);
    }

    protected ResponseEntity<ByteArrayResource> getByteArrayResourceResponseEntity(String messageId, MSHRole mshRole) {
        byte[] zip = userMessageService.getMessageEnvelopesAsZip(messageId, mshRole);

        if (ArrayUtils.isEmpty(zip)) {
            return ResponseEntity.noContent().build();
        }

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header("content-disposition", "attachment; filename=message_envelopes_" + messageId + ".zip")
                .body(new ByteArrayResource(zip));
    }
}

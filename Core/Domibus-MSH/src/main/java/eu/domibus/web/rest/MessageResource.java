package eu.domibus.web.rest;

import eu.domibus.api.messaging.MessageNotFoundException;
import eu.domibus.api.messaging.MessagingException;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.usermessage.UserMessageRestoreService;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.core.message.MessagesLogService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.ro.ErrorRO;
import eu.domibus.web.rest.ro.MessageLogFilterRequestRO;
import eu.domibus.web.rest.ro.MessageLogRO;
import eu.domibus.web.rest.ro.MessageLogResultRO;
import org.apache.commons.lang3.ArrayUtils;
import org.quartz.SchedulerException;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;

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

    private final MessagesLogService messagesLogService;

    public MessageResource(UserMessageService userMessageService, ErrorHandlerService errorHandlerService, DomibusPropertyProvider domibusPropertyProvider,
                           UserMessageRestoreService restoreService,  RequestFilterUtils requestFilterUtils, MessagesLogService messagesLogService) {
        this.userMessageService = userMessageService;
        this.errorHandlerService = errorHandlerService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.restoreService = restoreService;
        this.requestFilterUtils = requestFilterUtils;
        this.messagesLogService = messagesLogService;
    }

    @ExceptionHandler({MessagingException.class})
    public ResponseEntity<ErrorRO> handleMessagingException(MessagingException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.EXPECTATION_FAILED);
    }

    @ExceptionHandler({eu.domibus.messaging.MessageNotFoundException.class})
    public ResponseEntity<ErrorRO> handleMessageNotFoundException(eu.domibus.messaging.MessageNotFoundException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.NOT_FOUND);
    }

    @RequestMapping(path = "/internal/admin/message/restore", method = RequestMethod.PUT)
    public void resend(@RequestParam(value = "messageId", required = true) String messageId) {
        restoreService.resendEnqueuedFailedOrWaitingMessage(messageId);
    }

    @PutMapping("/internal/admin/message/failed/restore/selected")
    public void restoreSelectedFailedMessages(@RequestBody List<MessageLogRO> messageLogEntries) throws SchedulerException {
        LOG.info("Restoring [{}] Selected Failed Messages...", messageLogEntries.size());
        List<String> messageIds = messageLogEntries.stream()
                .map(messageLogRO -> messageLogRO.getMessageId())
                .collect(Collectors.toList());

        restoreService.restoreFailedMessages(messageIds);
    }


    @PutMapping(value = "/internal/admin/message/failed/restore/filtered")
    // TODO IB make sure I can return string here
    public String restoreFilteredFailedMessages(@RequestBody MessageLogFilterRequestRO request) throws SchedulerException {
        // TODO IB revert these messages to debug. Remove numbers
        LOG.info("Getting message entity IDs to restore (optimized) 3");
        final int MAX_IDS = 100000;

        HashMap<String, Object> filters = requestFilterUtils.createFilterMap(request);
        requestFilterUtils.setDefaultFilters(request, filters);
        filters.put(PROPERTY_MESSAGE_STATUS, MessageStatus.SEND_FAILURE);


        Date date1 = new Date();
        List<Long> messageEntityIds = messagesLogService.findMessageEntityIds(request.getMessageType(), filters, MAX_IDS + 1);
        if (messageEntityIds == null || messageEntityIds.isEmpty()) {
            LOG.debug("No failed messages found to resend");
            return "No failed messages found to resend.";
        }

        Date date2 = new Date();


        LOG.info("Getting all messages to restore 3");

        //creating the filters
        // HashMap<String, Object> filters = requestFilterUtils.createFilterMap(request);

        // requestFilterUtils.setDefaultFilters(request, filters);
        // filters.put(PROPERTY_MESSAGE_STATUS, MessageStatus.SEND_FAILURE);

        int messageCount = (int) messagesLogService.countMessages(request.getMessageType(),filters );
        if (messageCount == 0) {
            LOG.debug("No failed messages found to restore");
            return "No failed messages found to resend.";
        }
        MessageLogResultRO result = messagesLogService.countAndFindPaged(request.getMessageType(), request.getPageSize() * request.getPage(),
                messageCount, request.getOrderBy(), request.getAsc(), filters, Collections.emptyList());


        List<String> messageIds = result.getMessageLogEntries().stream()
                .map(messageLogRO -> messageLogRO.getMessageId())
                .collect(Collectors.toList());
        
        Date date3 = new Date();


        long firstDuration = date2.getTime() - date1.getTime();
        long secondDuration = date3.getTime() - date2.getTime();
        LOG.info("Time comparison: First operation took {} ms, second operation took {} ms. First operation was {} times {}",
                firstDuration, secondDuration,
                secondDuration / firstDuration,
                firstDuration < secondDuration ? "faster" : "slower");

        LOG.info("TEMP: Finish getting all messages to restore 3");

        // TODO IB this needs to return number of marked messages
        int marked = 5;
        // restoreService.restoreFailedMessages(messageIds);

        boolean moreThanMax = messageEntityIds.size() > MAX_IDS;
        if (moreThanMax) {
            return "More than " + MAX_IDS + " failed messages found. " + marked + " messages marked for resent.";
        }
        return marked + " messages marked for resent.";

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

//    // New endpoint: restore filtered failed messages using only message entity IDs
//    @PutMapping(value = "/internal/admin/message/failed/restore/filtered2")
//    public String restoreFilteredFailedMessages2(@RequestBody MessageLogFilterRequestRO request) throws SchedulerException {
//        LOG.debug("Getting message entity IDs to restore (optimized)");
//        final int MAX_IDS = 100000;
//        final int MAX_PLUS_ONE = MAX_IDS + 1;
//
//        HashMap<String, Object> filters = requestFilterUtils.createFilterMap(request);
//        requestFilterUtils.setDefaultFilters(request, filters);
//        filters.put(PROPERTY_MESSAGE_STATUS, MessageStatus.SEND_FAILURE);
//
//        // Load up to 100001 message entity IDs to detect if there are more
//        List<Long> messageEntityIds = messagesLogService.findMessageEntityIds(request.getMessageType(), filters, MAX_PLUS_ONE);
//        if (messageEntityIds == null || messageEntityIds.isEmpty()) {
//            LOG.debug("No failed messages found to restore");
//            return "No failed messages found to restore.";
//        }
//
//        boolean moreThanMax = messageEntityIds.size() > MAX_IDS; // true if we loaded 100001
//        List<Long> toUse = messageEntityIds.size() > MAX_IDS ? messageEntityIds.subList(0, MAX_IDS) : messageEntityIds;
//
//        // Map message entity IDs directly to messageIds
//        List<String> messageIds = messagesLogService.findMessageIdsByMessageEntityIds(toUse);
//        if (messageIds != null && !messageIds.isEmpty()) {
//            restoreService.restoreFailedMessages(messageIds);
//        }
//        int added = messageIds == null ? 0 : messageIds.size();
//
//        if (moreThanMax) {
//            return "More than 100,000 were in sent Failure. Added " + added + " to be resent.";
//        }
//        return "Added " + added + " to be resent.";
//    }

}

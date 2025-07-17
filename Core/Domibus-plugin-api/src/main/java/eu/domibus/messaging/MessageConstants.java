package eu.domibus.messaging;

/**
 * @author Christian Koch, Stefan Mueller
 * @author Cosmin Baciu
 */
public final class MessageConstants {

    private MessageConstants() {
    }

    public static final String MESSAGE_ID = "MESSAGE_ID";
    public static final String MSH_ROLE = "MSH_ROLE";
    public static final String MESSAGE_ENTITY_ID = "MESSAGE_ENTITY_ID";
    public static final String BATCH_ID = "BATCH_ID";
    public static final String BATCH_ENTITY_ID = "BATCH_ENTITY_ID";
    public static final String DOMAIN = "DOMAIN";
    public static final String ENDPOINT = "ENDPOINT";
    public static final String DELAY = "DELAY";
    public static final String NOTIFICATION_TYPE = "NOTIFICATION_TYPE";
    public static final String ORIGINAL_SENDER = "originalSender";
    public static final String FINAL_RECIPIENT = "finalRecipient";
    public static final String ERROR_CODE = "errorCode";
    public static final String ERROR_DETAIL = "errorDetail";
    public static final String RETRY_COUNT = "RETRY_COUNT";
    public static final String FILE_NAME = "FILE_NAME";
    public static final String STATUS_FROM = "fromStatus";
    public static final String STATUS_TO = "toStatus";
    public static final String CHANGE_TIMESTAMP = "changeTimestamp";
    public static final String SERVICE = "service";
    public static final String SERVICE_TYPE = "serviceType";
    public static final String ACTION = "action";
    public static final String CONVERSATION_ID = "conversationId";
    public static final String REF_TO_MESSAGE_ID = "refToMessageId";
    public static final String FROM_PARTY_ID = "fromPartyId";
    public static final String FROM_PARTY_TYPE = "fromPartyType";
    public static final String FROM_PARTY_ROLE = "fromPartyRole";
    public static final String TO_PARTY_ID = "toPartyId";
    public static final String TO_PARTY_TYPE = "toPartyType";
    public static final String TO_PARTY_ROLE = "toPartyRole";

    public static final String COMPRESSION_PROPERTY_KEY = "CompressionType";
    public static final String COMPRESSION_PROPERTY_VALUE = "application/gzip";

    public static final String HTTP_CONTENT_TYPE = "DOMIBUS_CONTENT_TYPE";
    public static final String HTTP_PROTOCOL_HEADERS = "DOMIBUS_PROTOCOL_HEADERS";
    public static final String HTTP_MESSAGE_PROPERTIES = "DOMIBUS_HTTP_MESSAGE_PROPERTIES";


    /**
     * we used this attribute name and not FileName to avoid name collision with Domibus core class SubmissionAS4Transformer
     */
    public static final String PAYLOAD_PROPERTY_FILE_NAME = "PayloadName";

    public static final String PAYLOAD_PROPERTY_FILE_PATH = "FilePath";

    /**
     * property name used to share a ebms3Messaging object between interceptors (e.g. for taking the userMessage inside to
     * transmit details to plugins in case of early faults)
     */
    public static final String EMBS3_MESSAGING_OBJECT = "ebms3.messaging.obj";

    /**
     * User Message envelope content
     */
    public static final String RAW_MESSAGE_XML = "RAW_MESSAGE_XML";

    public static final String MESSAGE_DELETE_SCOPE = "messageDeleteScope";
}

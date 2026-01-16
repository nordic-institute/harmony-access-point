package eu.domibus.core.logging.cxf;

import org.apache.cxf.ext.logging.AbstractLoggingInterceptor;
import org.apache.cxf.ext.logging.event.EventType;
import org.apache.cxf.ext.logging.event.LogEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import static org.apache.cxf.ext.logging.AbstractLoggingInterceptor.CONTENT_SUPPRESSED;

/**
 * {@inheritDoc}
 */
@Service
public class DomibusLoggingEventHelperImpl implements DomibusLoggingEventHelper {

    private static final Logger LOG = LoggerFactory.getLogger(DomibusLoggingEventHelperImpl.class);

    static final String CONTENT_TYPE_MARKER = "Content-Type:";

    static final String VALUE_START_MARKER = "<value";
    static final String VALUE_END_MARKER = "</value";

    @Override
    public void stripPayload(LogEvent logEvent) {
        final String operationName = logEvent.getOperationName();
        final EventType eventType = logEvent.getType();
        final boolean isMultipart = logEvent.isMultipartContent();
        LOG.debug("operationName=[{}] eventType=[{}] multipart=[{}]", operationName, eventType, isMultipart);

        if (!(EventType.REQ_OUT == logEvent.getType())) {
            LOG.debug("payload not striped for operationName=[{}] eventType=[{}]", operationName, eventType);
            return;
        }
        String payload = logEvent.getPayload();
        if(logEvent.isMultipartContent()) {
            payload = replacePayloadMSH(payload);
        } else {
            payload = replaceBodyContent(payload);
        }
        logEvent.setPayload(payload);

    }

    protected String replaceBodyContent(String xml) {
        // Find start of any *:Body or <Body
        int bodyStart = xml.indexOf(":Body");
        if (bodyStart == -1) {
            bodyStart = xml.indexOf("<Body");
            if (bodyStart == -1) {
                return xml;
            }
        } else {
            // rewind to '<'
            bodyStart = xml.lastIndexOf('<', bodyStart);
        }

        int startClose = xml.indexOf('>', bodyStart);
        if (startClose == -1) {
            return xml;
        }

        // Find matching closing tag </*:Body>
        int bodyEnd = xml.indexOf("</", startClose);
        while (bodyEnd != -1) {
            int nameStart = bodyEnd + 2;
            int nameEnd = xml.indexOf('>', nameStart);
            if (nameEnd == -1) break;

            String tagName = xml.substring(nameStart, nameEnd).trim();
            if (tagName.endsWith("Body")) {
                return xml.substring(0, startClose + 1)
                        + CONTENT_SUPPRESSED
                        + xml.substring(bodyEnd);
            }
            bodyEnd = xml.indexOf("</", nameEnd);
        }

        return xml;
    }


    private String replaceInPayloadValues(String payload, String xmlNode) {
        String newPayload = payload;

        //first we find the xml node starting index - e.g submitRequest
        int xmlNodeStartIndex = newPayload.indexOf(xmlNode);
        if (xmlNodeStartIndex == -1) {
            LOG.debug("[{}] xml node wasn't found in the payload so no striping will occur", xmlNode);
            return newPayload;
        }

        int startTagLength = VALUE_START_MARKER.length() + 1;
        int endTagLength = VALUE_END_MARKER.length() + 1;
        int indexEnd = 0, fromIndex = 0;
        String replaceWith = CONTENT_SUPPRESSED;

        int indexStart = newPayload.indexOf(VALUE_START_MARKER, fromIndex);
        while (indexStart >= 0) {
            indexEnd = newPayload.indexOf(VALUE_END_MARKER, fromIndex);
            // the payload content is so large that it was trimmed, but we need to replace it nevertheless
            if (indexEnd < 0) {
                // go till the end and close the tag
                indexEnd = indexStart + startTagLength + newPayload.substring(indexStart + endTagLength).length() + 1;
                replaceWith += VALUE_END_MARKER + ">\n</payload>";
            }
            String toBeReplaced = newPayload.substring(indexStart + startTagLength, indexEnd);
            newPayload = newPayload.replace(toBeReplaced, replaceWith);

            fromIndex = indexStart + startTagLength + replaceWith.length() + endTagLength;
            indexStart = newPayload.indexOf(VALUE_START_MARKER, fromIndex);
        }

        return newPayload;
    }

    /**
     * Replaces the payload for MSH invocation C2 -> C3
     *
     * @param payload
     * @return
     */
    private String replacePayloadMSH(final String payload) {
        String newPayload = payload;

        String[] payloadSplits = payload.split(CONTENT_TYPE_MARKER);
        //keeping only first 2 Content-Type elements
        if (payloadSplits.length >= 2) {
            newPayload = payloadSplits[0] + CONTENT_TYPE_MARKER + payloadSplits[1] + AbstractLoggingInterceptor.CONTENT_SUPPRESSED;
        }
        return newPayload;
    }

}

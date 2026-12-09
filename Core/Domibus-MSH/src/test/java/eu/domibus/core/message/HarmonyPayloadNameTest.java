package eu.domibus.core.message;

import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.PartProperty;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.FileServiceUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.HashSet;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PAYLOAD_BUSINESS_CONTENT_ATTACHMENT_ENABLED;
import static eu.domibus.core.message.UserMessageDefaultService.MIME_TYPE;
import static eu.domibus.core.message.UserMessageDefaultService.PAYLOAD_NAME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/**
 * The switch that names a downloaded payload after its businessContentAttachment part property.
 * A standard name takes its extension from the payload's MimeType property, so the payload
 * that keeps its standard name under a content id carries that property as well.
 */
@ExtendWith(MockitoExtension.class)
class HarmonyPayloadNameTest {

    // The sender writes this name on the message, so it is spelled out here and never taken
    // from the production constant, which would follow a rename the senders cannot follow.
    private static final String BUSINESS_CONTENT_ATTACHMENT = "businessContentAttachment";

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @Mock
    FileServiceUtil fileServiceUtil;

    @InjectMocks
    UserMessageDefaultService userMessageDefaultService;

    @Test
    void anEnabledSwitchNamesThePayloadAfterItsBusinessContentAttachmentProperty() {
        theSwitchIs(true);
        PartInfo payload = payloadWith(property(BUSINESS_CONTENT_ATTACHMENT, "file.xml"));

        assertEquals("file.xml", userMessageDefaultService.getPayloadName(payload));
    }

    @Test
    void anEnabledSwitchWithoutThatPropertyKeepsTheStandardName() {
        theSwitchIs(true);
        PartInfo payload = payloadWith(property(PAYLOAD_NAME, "other.xml"));

        assertEquals("bodyload.xml", userMessageDefaultService.getPayloadName(payload));
    }

    @Test
    void aDisabledSwitchIgnoresTheBusinessContentAttachmentProperty() {
        theSwitchIs(false);
        when(fileServiceUtil.getExtension("text/xml")).thenReturn(".xml");
        PartInfo payload = payloadWith(
                property(BUSINESS_CONTENT_ATTACHMENT, "file.xml"),
                property(MIME_TYPE, "text/xml"));
        payload.setHref("cid:1234");

        assertEquals("1234Payload.xml", userMessageDefaultService.getPayloadName(payload));
    }

    private void theSwitchIs(boolean enabled) {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_PAYLOAD_BUSINESS_CONTENT_ATTACHMENT_ENABLED))
                .thenReturn(enabled);
    }

    private static PartInfo payloadWith(PartProperty... properties) {
        PartInfo payload = new PartInfo();
        payload.setPartProperties(new HashSet<>(Arrays.asList(properties)));
        return payload;
    }

    private static PartProperty property(String name, String value) {
        PartProperty property = new PartProperty();
        property.setName(name);
        property.setValue(value);
        return property;
    }
}

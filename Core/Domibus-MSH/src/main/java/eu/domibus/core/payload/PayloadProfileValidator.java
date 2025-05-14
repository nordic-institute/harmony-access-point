package eu.domibus.core.payload;

import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.PartProperty;
import eu.domibus.api.model.Property;
import eu.domibus.api.model.UserMessage;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Payload;
import eu.domibus.common.model.configuration.PayloadProfile;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.messaging.MessageConstants;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import static eu.domibus.common.model.configuration.Payload.REGEX_MARKER;

/**
 * @author Christian Koch, Stefan Mueller
 */
@Service
public class PayloadProfileValidator {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PayloadProfileValidator.class);

    public void validate(final UserMessage userMessage, List<PartInfo> partInfoList, final LegConfiguration legConfiguration) throws EbMS3Exception {
        final boolean isCompressEnabledInPMode = legConfiguration.isCompressPayloads();

        validateCompressPayloads(isCompressEnabledInPMode, userMessage, partInfoList);
        validatePayloadProfile(legConfiguration, userMessage, partInfoList);
    }

    public void validateCompressPayloads(final boolean isCompressEnabledInPmode, final UserMessage userMessage, List<PartInfo> partInfoList) throws EbMS3Exception {
        if (CollectionUtils.isEmpty(partInfoList)) {
            return;
        }
        for (final PartInfo partInfo : partInfoList) {
            validateCompressPartInfo(isCompressEnabledInPmode, partInfo, userMessage.getMessageId());
        }

    }

    protected void validateCompressPartInfo(final boolean isCompressEnabledInPmode, final PartInfo partInfo, String messageId) throws EbMS3Exception {

        if (partInfo.getPartProperties() == null) {
            if (isCompressEnabledInPmode) {
                LOG.warn("Compression is enabled in the pMode, CompressionType and MimeType properties are not present in [{}]", partInfo.getHref());
            }
            return;
        }

        boolean compress = false;
        String mimeType = null;
        for (Property property : partInfo.getPartProperties()) {
            if (MessageConstants.COMPRESSION_PROPERTY_KEY.equalsIgnoreCase(property.getName())) {
                if (!MessageConstants.COMPRESSION_PROPERTY_VALUE.equalsIgnoreCase(property.getValue())) {
                    throw EbMS3ExceptionBuilder.getInstance()
                            .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0052)
                            .message(MessageConstants.COMPRESSION_PROPERTY_VALUE + " is the only accepted value for CompressionType. Got " + property.getValue())
                            .refToMessageId(messageId)
                            .build();
                }
                compress = true;
            }
            if (Property.MIME_TYPE.equalsIgnoreCase(property.getName())) {
                mimeType = property.getValue();
            }
        }

        if (compress && mimeType == null) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0052)
                    .message("Missing MimeType property when compressions is required")
                    .refToMessageId(messageId)
                    .build();
        }
    }

    protected void validatePayloadProfile(final LegConfiguration legConfiguration, final UserMessage userMessage, List<PartInfo> partInfos) throws EbMS3Exception {
        final String messageId = userMessage.getMessageId();

        final PayloadProfile profile = legConfiguration.getPayloadProfile();
        if (profile == null || CollectionUtils.isEmpty(profile.getPayloads())) {
            LOG.businessInfo(DomibusMessageCode.BUS_PAYLOAD_PROFILE_VALIDATION_SKIP, legConfiguration.getName());
            // no profile means everything is valid
            return;
        }

        Optional<Payload> payloadWithRegex = profile.getPayloads()
                .stream()
                .filter(payload -> StringUtils.containsIgnoreCase(payload.getCid(), REGEX_MARKER) || StringUtils.containsIgnoreCase(payload.getMimeType(), REGEX_MARKER))
                .findAny();
        final List<Payload> modifiableProfileList = new ArrayList<>(profile.getPayloads());

        payloadWithRegex.ifPresent(modifiableProfileList::remove);

        for (final PartInfo partInfo : partInfos) {
            Payload profiled = getProfiled(userMessage, modifiableProfileList, partInfo, payloadWithRegex);
            modifiableProfileList.remove(profiled);
            partInfo.setMaxSize(profiled.getMaxSize());
        }
        assertPayloadRequired(modifiableProfileList, messageId);

        LOG.businessInfo(DomibusMessageCode.BUS_PAYLOAD_PROFILE_VALIDATION, profile.getName());
    }

    private void assertPayloadRequired(List<Payload> modifiableProfileList, String messageId) throws EbMS3Exception {
        for (final Payload payload : modifiableProfileList) {
            if (payload.isRequired()) {
                LOG.businessError(DomibusMessageCode.BUS_PAYLOAD_MISSING, payload);
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message("Payload profiling error, missing payload:" + payload)
                        .refToMessageId(messageId)
                        .build();

            }
        }
    }

    private Payload getProfiled(UserMessage userMessage, List<Payload> modifiableProfileList, PartInfo partInfo, Optional<Payload> payloadWithRegex) throws EbMS3Exception {
        final String cid = (partInfo.getHref() == null ? StringUtils.EMPTY : partInfo.getHref());
        Payload profiled = null;
        for (final Payload p : modifiableProfileList) {
            String payloadCid = StringUtils.trimToEmpty(p.getCid());
            if (StringUtils.equalsIgnoreCase(payloadCid, cid)) {
                profiled = p;
                break;
            }
        }
        if (profiled == null && payloadWithRegex.isPresent()) {
            Payload payload = payloadWithRegex.get();
            String payloadCid = (payload.getCid() == null) ? "" : payload.getCid().replaceAll("\\s+", ""); // Remove all spaces
            if (equalsIgnoreCaseAndRegex(payloadCid, cid)) {
                profiled = payload;
            }
        }
        if (profiled == null) {
            LOG.businessError(DomibusMessageCode.BUS_PAYLOAD_WITH_CID_MISSING, cid);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("Payload profiling for this exchange does not include a payload with CID: " + cid)
                    .refToMessageId(userMessage.getMessageId())
                    .build();
        }

        validatePayloadProfiling(partInfo, profiled, userMessage);
        return profiled;
    }

    private static void validatePayloadProfiling(PartInfo partInfo, Payload profiled, UserMessage userMessage) throws EbMS3Exception {
        String partInfoMime = getMime(partInfo);
        boolean mimeMismatch = profiled.getMimeType() != null &&
                !equalsIgnoreCaseAndRegex(profiled.getMimeType(),  (partInfoMime == null) ? "" : partInfoMime);
        boolean inBodyMismatch = partInfo.isInBody() != profiled.isInBody();

        if (mimeMismatch || inBodyMismatch) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("Payload profiling error: expected: " + profiled + ", got " + partInfo)
                    .refToMessageId(userMessage.getMessageId())
                    .build();
        }
    }

    private static boolean equalsIgnoreCaseAndRegex(String valueWithRegex, String value) {
        return StringUtils.equalsIgnoreCase(valueWithRegex, value) || Pattern.matches(StringUtils.removeStart(StringUtils.removeEnd(valueWithRegex, ")"), REGEX_MARKER), value);
    }

    private static String getMime(PartInfo partInfo) {
        String mime = null;
        if (partInfo.getPartProperties() != null) {
            final Collection<PartProperty> partProperties = partInfo.getPartProperties();
            for (final Property partProperty : partProperties) {
                if (Property.MIME_TYPE.equalsIgnoreCase(partProperty.getName())) {
                    mime = partProperty.getValue();
                    break;
                }
            }
        }
        return mime;
    }
}

package eu.domibus.core.crypto;

import eu.domibus.api.security.ElementPart;
import eu.domibus.api.security.SignatureParts;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

@Service
public class SignaturePartsHelper {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SignaturePartsHelper.class);

    private static final String SIGNATURE_PARTS_SEPARATOR = ";";
    private static final String ATTACHMENTS_SIGNATURE_PART = "cid:Attachments";

    protected SignatureParts parseSignatureParts(String signaturePartsValue) {
        if(StringUtils.isBlank(signaturePartsValue)) {
            LOG.info("No signature parts defined");
            return null;
        }

        SignatureParts result = new SignatureParts();
        for (String rawPart : signaturePartsValue.split(SIGNATURE_PARTS_SEPARATOR)) {
            String part = StringUtils.trimToEmpty(rawPart);
            if (part.isEmpty()) {
                LOG.debug("Skipping empty signature part value");
                continue;
            }
            if (StringUtils.containsIgnoreCase(part, ATTACHMENTS_SIGNATURE_PART)) {
                result.setAttachmentsRequired(true);
                LOG.debug("Signature parts include attachments");
                continue;
            }

            ElementPart elementPart = parseElementPart(part);
            if (elementPart == null) {
                LOG.debug("Skipping unsupported signature part [{}]", part);
                continue;
            }
            result.addElementPart(elementPart);
        }
        return result;
    }

    protected ElementPart parseElementPart(String part) {
        String prefix;
        if (StringUtils.startsWith(part, "{Element}{")) {
            prefix = "{Element}{";
        } else if (StringUtils.startsWith(part, "{Content}{")) {
            prefix = "{Content}{";
        } else {
            LOG.debug("Signature part does not start with expected Element/Content prefix [{}]", part);
            return null;
        }

        int nsStart = prefix.length();
        int nsEnd = part.indexOf('}', nsStart);
        if (nsEnd < 0) {
            LOG.debug("Signature part missing namespace closing brace [{}]", part);
            return null;
        }
        String namespace = StringUtils.trimToEmpty(part.substring(nsStart, nsEnd));
        String localName = StringUtils.trimToEmpty(part.substring(nsEnd + 1));
        if (StringUtils.isBlank(localName)) {
            LOG.debug("Signature part has empty local name [{}]", part);
            return null;
        }
        return new ElementPart(namespace, localName);
    }
}

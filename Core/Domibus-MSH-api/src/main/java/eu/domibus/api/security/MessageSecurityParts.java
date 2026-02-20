package eu.domibus.api.security;

import java.util.ArrayList;
import java.util.List;

public class MessageSecurityParts {
        private final List<ElementPart> elementParts = new ArrayList<>();
        private boolean attachmentsRequired;

        public List<ElementPart> getElementParts() {
            return elementParts;
        }

        public void addElementPart(ElementPart elementPart) {
            elementParts.add(elementPart);
        }

        public boolean isAttachmentsRequired() {
            return attachmentsRequired;
        }

        public void setAttachmentsRequired(boolean attachmentsRequired) {
            this.attachmentsRequired = attachmentsRequired;
        }
    }

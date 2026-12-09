
package eu.domibus.messaging;

import eu.domibus.common.ErrorCode;

/**
 * This exception indicates that a message is not corresponding to its associated PMode and thus cannot be processed.
 *
 * @author Christian Koch, Stefan Mueller
 */
public class PModeMismatchException extends MessagingProcessingException {
    private ErrorCode.EbMS3ErrorCode ebMS3ErrorCode;

    String messageId;

    String mshRole;

    public PModeMismatchException(ErrorCode.EbMS3ErrorCode ebMS3ErrorCode, String message) {
        super(message);
        this.ebMS3ErrorCode = ebMS3ErrorCode;
    }

    public ErrorCode.EbMS3ErrorCode getEbMS3ErrorCode() {
        return ebMS3ErrorCode;
    }

    public String getErrorDetail() {
        return getMessage();
    }

    public String getMessageId() {
        return messageId;
    }

    public String getMshRole() {
        return mshRole;
    }

    public void setRefToMessageId(String messageId) {
        this.messageId = messageId;
    }

    public void setMshRole(String mshRole) {
        this.mshRole = mshRole;
    }

    public PModeMismatchException(Throwable cause) {
        super(cause);
    }

    public PModeMismatchException(String message, Throwable cause) {
        super(message, cause);
        super.setEbms3ErrorCode(ErrorCode.EBMS_0010);
    }

}

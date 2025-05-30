//package eu.domibus.core.pmode;
//
//import eu.domibus.api.exceptions.DomibusCoreErrorCode;
//import eu.domibus.api.exceptions.DomibusCoreException;
//import eu.domibus.api.model.MSHRole;
//import eu.domibus.common.ErrorCode;
//
///**
// * @author Ion Perpegel
// * @since 5.2
// */
//public class PModeMatchingException extends DomibusCoreException {
//    private final ErrorCode.EbMS3ErrorCode ebMS3ErrorCode;
//
//    private final String errorDetail;
//
//    String messageId;
//
//    MSHRole mshRole;
//
//    public PModeMatchingException(ErrorCode.EbMS3ErrorCode ebMS3ErrorCode, String message) {
//        super(DomibusCoreErrorCode.DOM_003, message);
//        this.ebMS3ErrorCode = ebMS3ErrorCode;
//        this.errorDetail = message;
//    }
//
//    public ErrorCode.EbMS3ErrorCode getEbMS3ErrorCode() {
//        return ebMS3ErrorCode;
//    }
//
//    public String getErrorDetail() {
//        return errorDetail;
//    }
//
//    public String getMessageId() {
//        return messageId;
//    }
//
//    public MSHRole getMshRole() {
//        return mshRole;
//    }
//
//    public void setRefToMessageId(String messageId) {
//        this.messageId = messageId;
//    }
//
//    public void setMshRole(MSHRole mshRole) {
//        this.mshRole = mshRole;
//    }
//}

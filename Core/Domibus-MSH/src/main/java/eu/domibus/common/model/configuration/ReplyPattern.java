
package eu.domibus.common.model.configuration;

/**
 * @author Christian Koch, Stefan Mueller
 */
public enum ReplyPattern {
    RESPONSE, // the acknowledgment is sent synchronously as part of the HTTP response to the original request
    CALLBACK, // the acknowledgment is sent asynchronously via a separate HTTP request (callback)
}

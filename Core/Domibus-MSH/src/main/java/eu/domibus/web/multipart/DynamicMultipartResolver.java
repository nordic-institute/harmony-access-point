package eu.domibus.web.multipart;

import eu.domibus.api.property.DomibusPropertyException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.multipart.MultipartResolver;
import org.springframework.web.multipart.support.StandardServletMultipartResolver;

/**
 * @author G. Maier
 * @since 5.2
 */
public class DynamicMultipartResolver implements MultipartResolver {
    protected static final String MESSAGE_INVALID_SIZE = "The maximum upload size has to be greater than zero";
    private final StandardServletMultipartResolver delegate;
    private volatile long maxUploadSize;

    /**
     * @param maxUploadSize initial maximum upload size; strictly positive value
     */
    public DynamicMultipartResolver(long maxUploadSize) {
        if (maxUploadSize <= 0) {
            throw new DomibusPropertyException(MESSAGE_INVALID_SIZE);
        }
        this.maxUploadSize = maxUploadSize;
        delegate = new StandardServletMultipartResolver();
    }

    @Override
    public MultipartHttpServletRequest resolveMultipart(HttpServletRequest request) throws MultipartException {
        validateSize(request);
        return delegate.resolveMultipart(request);
    }

    private void validateSize(HttpServletRequest request) {
        long contentLength = request.getContentLengthLong();
        if (contentLength > maxUploadSize) {
            throw new MaxUploadSizeExceededException(maxUploadSize);
        }
    }

    public long getMaxUploadSize() {
        return maxUploadSize;
    }

    public void setMaxUploadSize(long maxUploadSize) {
        if (maxUploadSize <= 0) {
            throw new DomibusPropertyException(MESSAGE_INVALID_SIZE);
        }
        this.maxUploadSize = maxUploadSize;
    }

    @Override
    public boolean isMultipart(HttpServletRequest request) {
        return delegate.isMultipart(request);
    }

    @Override
    public void cleanupMultipart(MultipartHttpServletRequest request) {
        delegate.cleanupMultipart(request);
    }
}

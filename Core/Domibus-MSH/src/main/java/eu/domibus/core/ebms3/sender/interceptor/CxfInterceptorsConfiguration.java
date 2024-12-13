package eu.domibus.core.ebms3.sender.interceptor;

import org.apache.cxf.interceptor.AttachmentOutInterceptor;
import org.apache.cxf.ws.security.wss4j.WSS4JOutInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CxfInterceptorsConfiguration {

    @Bean("wss4JOutInterceptor")
    public WSS4JOutInterceptor wss4JOutInterceptor() {
        return new WSS4JOutInterceptor();
    }

    @Bean("attachmentOutInterceptor")
    public AttachmentOutInterceptor attachmentOutInterceptor() {
        return new AttachmentOutInterceptor();
    }
}

package eu.domibus.core.ebms3.receiver.interceptor;

import eu.domibus.core.ebms3.receiver.policy.SetPolicyInClientInterceptor;
import eu.domibus.core.util.MessageUtil;
import org.apache.cxf.interceptor.AttachmentInInterceptor;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.springframework.stereotype.Component;

@Component(value = "clearThreadLocalValuesInterceptor")
public class ClearThreadLocalValuesInterceptor
        extends AbstractPhaseInterceptor<Message> {

    public ClearThreadLocalValuesInterceptor() {
        super(Phase.POST_INVOKE);
    }

    @Override
    public void handleMessage(Message message) {
        SetPolicyInClientInterceptor.RAW_MESSAGE_XML.remove();
    }

    @Override
    public void handleFault(Message message) {
        SetPolicyInClientInterceptor.RAW_MESSAGE_XML.remove();
    }
}

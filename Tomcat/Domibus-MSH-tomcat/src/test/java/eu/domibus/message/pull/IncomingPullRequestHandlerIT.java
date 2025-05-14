package eu.domibus.message.pull;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.common.dao.UserMessageLogDaoIT;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.SoapSampleUtil;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Date;

import static java.util.UUID.randomUUID;

public class IncomingPullRequestHandlerIT extends AbstractTomcatTestIT {
    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageLogDaoIT.class);
    public static final String PULL_MPC = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull";
    private UserMessageLog msg1;
    private String messageOneId;

    @Autowired
    protected SoapSampleUtil soapSampleUtil;

    @BeforeEach
    public void setup() throws Exception {
        deleteAllMessages();

        uploadPMode();
        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString()))
                .thenReturn(backendConnectorMock);
        messageOneId = "msg1-" + randomUUID();

        LOG.putMDC(DomibusLogger.MDC_USER, "test_user");
    }


    @Test
    void pull() throws Exception {
        //prepare message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC);
        Assertions.assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());



//// Create a CXF Message instance for the SOAP request
//        SoapMessage cxfMessage = new SoapMessage(new MessageImpl());
//        cxfMessage.setContent(SOAPMessage.class, soapSampleUtil.createSOAPMessage("soapEnvelope-PullRequest-defaultTemplate.xml",null,null, false));
//
//// Create and configure the Exchange object
//        Exchange exchange = new ExchangeImpl();
//        cxfMessage.setExchange(exchange);
//
//// Get the CXF Endpoint from the JAX-WS Endpoint
//        Endpoint endpoint = ((org.apache.cxf.jaxws.EndpointImpl) mshEndPoint).getServer().getEndpoint();
//        exchange.put(Endpoint.class, endpoint);
////        exchange.setEndpoint(endpoint);
//
//// Attach the Interceptor Chain
//        PhaseInterceptorChain chain = new PhaseInterceptorChain(((EndpointImpl) mshEndPoint).getBinding().getHandlerChain());
//        cxfMessage.setInterceptorChain(chain);
//
//// Set the message in the chain (this ensures interceptors recognize it)
//        PhaseInterceptorChain.setCurrentMessage(null, cxfMessage);
//
//// If the implementor supports Provider<SOAPMessage>, invoke it
//        Object implementor = endpoint.getImplementor();
//        if (implementor instanceof Provider) {
//            @SuppressWarnings("unchecked")
//            Provider<SOAPMessage> provider = (Provider<SOAPMessage>) implementor;
//
//            // Invoke the service
//            SOAPMessage response = provider.invoke(soapMessage);
//
//            // Interceptors should now execute properly
//        }



//        Object implementor = endpoint.getImplementor();
//
//// Check if the implementor supports direct invocation
//        if (implementor instanceof Provider) {
//            @SuppressWarnings("unchecked")
//            Provider<SOAPMessage> provider = (Provider<SOAPMessage>) implementor;
//
//            // Invoke the service method using the SOAPMessage
//            SOAPMessage response = provider.invoke(soapSampleUtil.createSOAPMessage("soapEnvelope-PullRequest-defaultTemplate.xml",null,null, false));
//
//            // Now your PhaseInterceptors should be triggered automatically!
//        }


//// Create the Exchange and Message objects
////        Exchange exchange = new ExchangeImpl();
//        Message message = new MessageImpl();
//
//// Set up the message with the SOAP request
//        message.setContent(SOAPMessage.class,  soapSampleUtil.createSOAPMessage("soapEnvelope-PullRequest-defaultTemplate.xml",null,null, false));
////        exchange.setInMessage(message);
//
//// Attach to the CXF Bus (so interceptors remain functional)
////        message.put(Message.ENDPOINT_ADDRESS, endpoint.getAddress());
//        message.put(Message.REQUESTOR_ROLE, Boolean.FALSE);
//
//        message.getExchange().setInMessage(message);
//// Invoke the actual endpoint
////        endpoint.getSBinding().getHandlerChain().getService().getInvoker().invoke(exchange);
//        ((EndpointImpl) endpoint).getServer().getEndpoint().getBinding().getBindingInfo().getService().getInvoker().invoke(exchange);
//// Get the response message
//        SOAPMessage responseMessage = message.getContent(SOAPMessage.class);
//
//
//        //Send PullRequest
        itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml",null, false, null );
    }

    private UserMessageLog receiveMessage(String messageId, Date timeT, boolean isFragment) throws Exception {
        itTestsService.receiveMessage(messageId);
        UserMessageLog msg = userMessageLogDao.findByMessageId(messageId);
        MessageDaoTestUtil.setUserMessageLogDates(msg, timeT, null);
        if (isFragment) {
            msg.getUserMessage().setMessageFragment(true);
        }
        return msg;
    }

}

package eu.domibus.jms.activemq;

import jakarta.jms.*;
import org.apache.activemq.ActiveMQConnectionFactory;

import java.util.UUID;

public class SendTaxudJMSMessageOnTomcat {

    /**
     * @param args first argument is the port number
     */
    public static void main(String[] args) {
        long port = getPort(args);

        try {
            ActiveMQConnectionFactory connectionFactory = new ActiveMQConnectionFactory("tcp://localhost:" + port);
            Connection connection = connectionFactory.createConnection("domibus", "changeit"); //username and password of the default JMS broker

            Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
            Destination destination = session.createQueue("domibus.backend.jms.inQueue");
            MessageProducer producer = session.createProducer(destination);
            producer.setDeliveryMode(DeliveryMode.PERSISTENT);

//            MapMessage messageMap0 = createTaxudMessage2(session);
//            sendMessage(session, destination, producer, messageMap0);

//            MapMessage messageMap1 = createPUSHTaxudMessage(session);
//            sendMessage(session, destination, producer, messageMap1);

            MapMessage messageMap2 = createPULLTaxudMessage(session);
            sendMessage(session, destination, producer, messageMap2);

            connection.close();
        } catch (JMSException e) {
            e.printStackTrace();
        }
    }

    private static void sendMessage(Session session, Destination destination, MessageProducer producer, MapMessage messageMap) throws JMSException {
        producer.send(messageMap);
        MessageConsumer consumer = session.createConsumer(destination);
        Message message = consumer.receive(6000);
    }

    private static MapMessage createPUSHTaxudMessage(Session session) throws JMSException {
        MapMessage messageMap = createTaxudMessage(session);
        messageMap.setStringProperty("mpc", "urn:fdc:ec.europa.eu:2019:eu_ics2_c2t");
        return messageMap;
    }

    private static MapMessage createPULLTaxudMessage(Session session) throws JMSException {
        MapMessage messageMap = createTaxudMessage(session);
        messageMap.setStringProperty("mpc", "urn:fdc:ec.europa.eu:2019:eu_ics2_c2t/EORI/BE00000001");
        return messageMap;
    }

    private static MapMessage createTaxudMessage(Session session) throws JMSException {
        MapMessage messageMap = session.createMapMessage();

        messageMap.setStringProperty("username", "plugin_admin");
        messageMap.setStringProperty("password", "123456");

        messageMap.setStringProperty("messageType", "submitMessage");
        messageMap.setStringProperty("service", "eu_ics2_c2t");
        messageMap.setStringProperty("serviceType", "eu-customs-service-types");
        messageMap.setStringProperty("action", "IE3Q02");
        messageMap.setStringProperty("fromPartyId", "sti-taxud");
        messageMap.setStringProperty("fromPartyType", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:eu-customs:authority");
        messageMap.setStringProperty("toPartyId", "BE00000001");
        messageMap.setStringProperty("toPartyType", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:eu-customs:EORI");
        messageMap.setStringProperty("fromRole", "Customs");
        messageMap.setStringProperty("toRole", "Trader");
        messageMap.setStringProperty("originalSender", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1");
        messageMap.setStringProperty("finalRecipient", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C4");
//        messageMap.setStringProperty("mpc", "urn:fdc:ec.europa.eu:2019:eu_ics2_c2t/EORI/BE00000001");
        messageMap.setStringProperty("agreementRef", "EU-ICS2-TI-V1.0");
        messageMap.setStringProperty("protocol", "AS4");

        messageMap.setStringProperty("messageId", "TAXUD-002-" + UUID.randomUUID().toString());

        messageMap.setStringProperty("totalNumberOfPayloads", "1");
        messageMap.setStringProperty("payload_1_mimeContentId", "cid:message");
        messageMap.setStringProperty("payload_1_mimeType", "text/xml");
        messageMap.setStringProperty("payload_1_description", "message");
        String pay1 = "PD94bWwgdmVyc2lvbj0iMS4wIiBlbmNvZGluZz0iVVRGLTgiPz4KPGhlbGxvPndvcmxkPC9oZWxsbz4=";
        byte[] payload = pay1.getBytes();
        messageMap.setBytes("payload_1", payload);

        return messageMap;
    }

    private static MapMessage createTaxudMessage2(Session session) throws JMSException {
        MapMessage messageMap = session.createMapMessage();

        messageMap.setStringProperty("username", "plugin_admin");
        messageMap.setStringProperty("password", "123456");

        messageMap.setStringProperty("messageType", "submitMessage");
        messageMap.setStringProperty("service", "eu_ics2_c2t");
        messageMap.setStringProperty("serviceType", "eu-customs-service-type");
        messageMap.setStringProperty("action", "IE3Q02");
        messageMap.setStringProperty("fromPartyId", "sti-taxud");
        messageMap.setStringProperty("fromPartyType", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:eu-customs:auth");
        messageMap.setStringProperty("toPartyId", "G37PRD@DE966882266928828");
        messageMap.setStringProperty("toPartyType", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:eu-customs:EORI");
        messageMap.setStringProperty("fromRole", "Customs");
        messageMap.setStringProperty("toRole", "Trader");
        messageMap.setStringProperty("originalSender", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1");
        messageMap.setStringProperty("finalRecipient", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C4");
        messageMap.setStringProperty("agreementRef", "EU-ICS2-TI-V2.0");
        messageMap.setStringProperty("protocol", "AS4");

        messageMap.setStringProperty("messageId", "TAXUD-" + UUID.randomUUID().toString());

        messageMap.setStringProperty("totalNumberOfPayloads", "1");
        messageMap.setStringProperty("payload_1_mimeContentId", "cid:message");
        messageMap.setStringProperty("payload_1_mimeType", "text/xml");
        messageMap.setStringProperty("payload_1_description", "message");
        String pay1 = "PD94bWwgdmVyc2lvbj0iMS4wIiBlbmNvZGluZz0iVVRGLTgiPz4KPGhlbGxvPndvcmxkPC9oZWxsbz4=";
        byte[] payload = pay1.getBytes();
        messageMap.setBytes("payload_1", payload);

        return messageMap;
    }

    private static void createMessage(MapMessage messageMap) throws JMSException {
        messageMap.setStringProperty("username", "plugin_admin");
        messageMap.setStringProperty("password", "123456");

        // Declare message as submit
        messageMap.setStringProperty("messageType", "submitMessage");
        messageMap.setStringProperty("messageId", UUID.randomUUID().toString());

        // Set up the Communication properties for the message
        messageMap.setStringProperty("service", "bdx:noprocess");
        messageMap.setStringProperty("serviceType", "tc1");
        messageMap.setStringProperty("agreementRef", "A1");
        messageMap.setStringProperty("agreementRefType", "T1");

        messageMap.setStringProperty("action", "TC1Leg1");
        messageMap.setStringProperty("conversationId", "123");
        messageMap.setStringProperty("fromPartyId", "domibus-blue");
        messageMap.setStringProperty("fromPartyType", "urn:oasis:names:tc:ebcore:partyid-type:unregistered"); // Mandatory

        messageMap.setStringProperty("fromRole", "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/sender");

        messageMap.setStringProperty("toPartyId", "domibus-red");
        messageMap.setStringProperty("toPartyType", "urn:oasis:names:tc:ebcore:partyid-type:unregistered"); // Mandatory

        messageMap.setStringProperty("toRole", "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/receiver");

        messageMap.setStringProperty("originalSender", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1");
        messageMap.setStringProperty("finalRecipient", "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C4");
        messageMap.setStringProperty("protocol", "AS4");

        messageMap.setStringProperty("mpc", "urn:fdc:ec.europa.eu:2019:eu_ics2_c2t/EORI/BE1234567890");

        messageMap.setJMSCorrelationID("12345");
        //Set up the payload properties
        messageMap.setStringProperty("totalNumberOfPayloads", "1");
        messageMap.setStringProperty("payload_1_description", "message");
        messageMap.setStringProperty("payload_1_mimeContentId", "cid:message");
        messageMap.setStringProperty("payload_1_mimeType", "text/xml");

        //send the payload in the JMS message as byte array
        String pay1 = "<test>test</test>";
        byte[] payload = pay1.getBytes();
        messageMap.setBytes("payload_1", payload);
    }

    private static long getPort(String[] args) {
        long port = 61616L;
        if (args != null && args.length > 0) {
            try {
                port = Long.parseLong(args[0]);
            } catch (NumberFormatException nfe) {
                //do nothing
            }
        } else {
            System.out.print("No Arguments passed");
        }
        return port;
    }

}

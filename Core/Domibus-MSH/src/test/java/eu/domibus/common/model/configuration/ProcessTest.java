package eu.domibus.common.model.configuration;

import mockit.integration.junit5.JMockitExtension;
//import org.hibernate.collection.internal.PersistentSet;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;


/**
 * @author  Joze Ritharsic
 * @since 4.2
 */
@ExtendWith(JMockitExtension.class)
public class ProcessTest {

    @Disabled("Enable with EDELIVERY-15352")
    @Test
    public void detachParties_testUpdateValues() {
        // given
        Party partyOne = new Party();
        partyOne.setName("partyOne");
        Party partyTwo = new Party();
        partyOne.setName("partyTwo");
        Party partyThree = new Party();
        partyThree.setName("partyThree");

        Set<Party> initiatorParties = new HashSet<>();
        Set<Party>  responderParties = new HashSet<>();
        ReflectionTestUtils.setField(initiatorParties,"initialized",true);
        ReflectionTestUtils.setField(responderParties,"initialized",true);
        ReflectionTestUtils.setField(initiatorParties,"set",new HashSet());
        ReflectionTestUtils.setField(responderParties,"set",new HashSet());
        initiatorParties.add(partyOne);
        initiatorParties.add(partyTwo);
        responderParties.add(partyThree);


        Process testInstance = new Process();
        ReflectionTestUtils.setField(testInstance,"initiatorParties",initiatorParties);
        ReflectionTestUtils.setField(testInstance,"responderParties",responderParties);
        assertTrue(testInstance.getInitiatorParties() instanceof Set<Party> );
        assertTrue(testInstance.getResponderParties() instanceof Set<Party>);
        // when
        testInstance.detachParties();

        //then
        assertTrue(testInstance.getInitiatorParties() instanceof HashSet );
        assertTrue(testInstance.getResponderParties() instanceof HashSet);

        assertEquals(2, testInstance.getInitiatorParties().size());
        assertTrue(testInstance.getInitiatorParties().contains(partyOne));
        assertTrue(testInstance.getInitiatorParties().contains(partyTwo));
        assertEquals(1, testInstance.getResponderParties().size());
        assertTrue(testInstance.getResponderParties().contains(partyThree));
    }
}

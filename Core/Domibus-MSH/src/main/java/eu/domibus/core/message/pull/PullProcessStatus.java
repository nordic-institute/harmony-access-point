package eu.domibus.core.message.pull;

/**
 * @author Thomas Dussart
 * @since 3.3
 */
public enum PullProcessStatus {
    TOO_MANY_RESPONDER("Pull process should only have one responder configured for mpc"),
    NO_RESPONDER("No responder configured"),
    MORE_THAN_ONE_LEG_FOR_THE_SAME_MPC("More than one leg for the same mpc"),
    NO_PROCESSES("No process was found for the configuration"),
    NO_PROCESS_LEG("No leg configuration found"),
    INVALID_SOAP_MESSAGE("Invalid soap message"),
    ONE_MATCHING_PROCESS(""),
    INVALID_MEP("Invalid mep. Only one way supported"),
    MULTIPLE_LEGS_DIFFERENT_SECURITY("Different security policies configured in legs authorized with the same mpc in a oneway pull process");

    private final String description;

    PullProcessStatus(String description) {
        this.description = description;
    }

    @Override
    public String toString() {
        return this.description;
    }
}


package eu.domibus.ext.domain;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
public class PullRequestDTO {


    private String mpc;

    public PullRequestDTO() { }

    public PullRequestDTO(String mpc) {
        this.mpc = mpc;
    }

    public String getMpc() {
        return mpc;
    }

    public void setMpc(String mpc) {
        this.mpc = mpc;
    }
}

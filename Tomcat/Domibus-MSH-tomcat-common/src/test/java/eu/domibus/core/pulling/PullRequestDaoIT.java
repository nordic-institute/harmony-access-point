package eu.domibus.core.pulling;

import eu.domibus.AbstractTomcatTestIT;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

public class PullRequestDaoIT extends AbstractTomcatTestIT {

    @Autowired
    private PullRequestDao pullRequestDao;

    private void savePullRequestTransactional(PullRequest pullRequest) {
        pullRequestDao.savePullRequest(pullRequest);
    }

    @Test
    public void testPersist() {
        String uuid = UUID.randomUUID().toString();
        savePullRequestTransactional(getPullRequest(uuid, "mpc"));

        Assertions.assertEquals(1L, pullRequestDao.countPendingPullRequest());
        pullRequestDao.deletePullRequest(uuid);
    }

    private PullRequest getPullRequest(String string, String mpc) {
        PullRequest pullRequest = new PullRequest();
        pullRequest.setUuid(string);
        pullRequest.setMpc(mpc);
        return pullRequest;
    }

    @Test
    public void testDeletePullRequest() {
        String uuid = UUID.randomUUID().toString();
        savePullRequestTransactional(getPullRequest(uuid, "mpc"));

        pullRequestDao.deletePullRequest(uuid);

        Assertions.assertEquals(0L, pullRequestDao.countPendingPullRequest());
    }

    @Test
    public void countPendingPullRequest() {
        String uuid1 = UUID.randomUUID().toString();
        savePullRequestTransactional(getPullRequest(uuid1, "mpc"));
        String uuid2 = UUID.randomUUID().toString();
        savePullRequestTransactional(getPullRequest(uuid2, "mpc"));
        String uuid3 = UUID.randomUUID().toString();
        savePullRequestTransactional(getPullRequest(uuid3, "mpc"));

        Assertions.assertEquals(3L, pullRequestDao.countPendingPullRequest());

        pullRequestDao.deletePullRequest(uuid1);
        pullRequestDao.deletePullRequest(uuid2);
        pullRequestDao.deletePullRequest(uuid3);
    }

}
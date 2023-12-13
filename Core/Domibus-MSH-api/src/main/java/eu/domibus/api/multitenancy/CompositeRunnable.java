package eu.domibus.api.multitenancy;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
public class CompositeRunnable implements Runnable {

    public static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CompositeRunnable.class);

    /**
     * A list of runnables to run before the main task
     */
    protected List<Runnable> preRunnables = new ArrayList<>();

    /**
     * The main task to run
     */
    protected Runnable mainTask;

    /**
     * Trigger the execution of the composite runnable.
     * It executes first all runnables tasks and at last the main task
     *
     * @return
     * @throws Exception
     */
    @Override
    public void run() {
        for (Runnable runnable : preRunnables) {
            runnable.run();
        }
        mainTask.run();
    }

    public void addRunnable(Runnable runnable) {
        preRunnables.add(runnable);
    }

    public void setMainTask(Runnable mainTask) {
        this.mainTask = mainTask;
    }
}

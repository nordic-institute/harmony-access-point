package eu.domibus.core.property.store;

import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.core.env.MapPropertySource;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

/**
 * The configuration store as a Spring property source: the durable, cluster-shared tier below the
 * process environment and above the catalog defaults. It serves one immutable {@link Snapshot} at
 * a time, installed by the store after each database read: the first install is the root
 * context's ordinary load, the later ones follow local writes, resets and peer signals. The swap
 * is one volatile publication, so a concurrent reader sees the previous or the next snapshot and
 * never a half-applied one.
 *
 * <p>Only the effective entries are served and enumerated. The physical rows the store does not
 * apply ({@link HarmonyStoreExclusions}) stay in the snapshot's inventory for presence checks and
 * for the startup report, and never reach a read.
 *
 * <p>Until the first install the source observes the keys it is asked for. A key read before the
 * configuration was loaded took a lower value, so the install reports, once and in one bounded
 * line, the stored settings that were read too early. The observation is a diagnostic aid for
 * keyed reads through this source and claims nothing about enumeration, presence checks or reads
 * that reached the environment before this source was registered. It closes inside the first
 * install, and after that every read takes the volatile fast path without synchronizing or
 * recording anything.
 *
 * <p>A read may mask one served key on its own thread ({@link #withRowMasked}): the key answers as
 * absent from this source while every other row keeps serving, which is how a reset's candidate,
 * the value the ladder serves once that row is gone, is computed before the row goes.
 *
 * <p>A stored value is what the operator typed in the console, so a password is returned
 * byte for byte.
 */
public class HarmonyStoredPropertySource extends MapPropertySource {

    public static final String NAME = "harmonyPropertyStore";

    /** The rendered length a startup summary never exceeds, the fixed wording and count included. */
    static final int SUMMARY_CHARACTER_CAP = 500;

    /** How many scope-qualified names a summary spells out before counting the rest. */
    static final int SUMMARY_SAMPLE_SIZE = 3;

    static final String READ_BEFORE_LOAD_PREFIX = "Saved settings read before configuration was loaded";
    static final String READ_BEFORE_LOAD_ACTION = "Startup continues. Check the affected features after configuration changes.";

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyStoredPropertySource.class);

    /**
     * One physical row of the store, kept with its canonical name and scope so diagnostics never
     * parse a served key.
     */
    public record StoredRow(String domainCode, String propertyName, String storedValue) {

        public StoredRow {
            Objects.requireNonNull(domainCode, "domainCode");
            Objects.requireNonNull(propertyName, "propertyName");
        }

        /** The name diagnostics render: {@code global/}, {@code super/} or the domain code before the property. */
        public String scopedName() {
            if (HarmonyPropertyScope.GLOBAL_SENTINEL.equals(domainCode)) {
                return "global/" + propertyName;
            }
            if (HarmonyPropertyScope.SUPER_SENTINEL.equals(domainCode)) {
                return "super/" + propertyName;
            }
            return domainCode + "/" + propertyName;
        }

        /** The value never renders: a row may hold a secret. */
        @Override
        public String toString() {
            return "StoredRow[domainCode=" + domainCode + ", propertyName=" + propertyName + "]";
        }
    }

    /**
     * One read of the store, published whole: the entries resolution serves and the inventory of
     * every physical row, both keyed by the served key of their scope.
     */
    public record Snapshot(Map<String, Object> effectiveValues, Map<String, StoredRow> storedRows) {

        private static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of());

        public Snapshot {
            effectiveValues = Map.copyOf(effectiveValues);
            storedRows = Map.copyOf(storedRows);
        }

        public static Snapshot empty() {
            return EMPTY;
        }

        /** Counts only: the values never render. */
        @Override
        public String toString() {
            return "Snapshot[applied=" + effectiveValues.size() + ", rows=" + storedRows.size() + "]";
        }
    }

    private volatile Snapshot current = Snapshot.empty();

    /** Open until the first install: while it is, keyed reads are remembered under the handoff lock. */
    private volatile boolean observing = true;

    private final Object initialHandoff = new Object();

    /** The keys asked for before the first install, guarded by {@link #initialHandoff}. */
    private final Set<String> keysReadBeforeInstall = new HashSet<>();

    /** The served key the calling thread's reads must not see, null when none is masked. */
    private final ThreadLocal<String> maskedKey = new ThreadLocal<>();

    public HarmonyStoredPropertySource() {
        super(NAME, Collections.emptyMap());
    }

    /**
     * Runs a read with one served key masked on the calling thread. Every other row keeps
     * serving, the global fallback of a domain key included, so the read answers what the
     * ladder would serve once that row is gone. A nested mask restores the outer one on exit.
     */
    public <T> T withRowMasked(String servedKey, Supplier<T> read) {
        String outer = maskedKey.get();
        maskedKey.set(servedKey);
        try {
            return read.get();
        } finally {
            if (outer == null) {
                maskedKey.remove();
            } else {
                maskedKey.set(outer);
            }
        }
    }

    private boolean masked(String name) {
        return name.equals(maskedKey.get());
    }

    /**
     * Publishes a fresh read. The first install closes the observation before it lets go of the
     * handoff lock, so a read racing with it is either recorded and reported or served from the
     * installed snapshot, never lost between the two.
     */
    public void install(Snapshot snapshot) {
        if (!observing) {
            current = snapshot;
            return;
        }
        synchronized (initialHandoff) {
            if (observing) {
                current = snapshot;
                observing = false;
                reportReadsBeforeInstall(snapshot);
                keysReadBeforeInstall.clear();
                return;
            }
        }
        current = snapshot;
    }

    /** The snapshot currently served. */
    public Snapshot snapshot() {
        return current;
    }

    @Override
    public Map<String, Object> getSource() {
        // the constructor hands the superclass a placeholder: the live snapshot is this field
        return current.effectiveValues();
    }

    /**
     * While the first install is pending, a read records its key and takes its value under the
     * handoff lock, so a recorded read is exactly one that was served the snapshot before the load.
     */
    @Override
    public Object getProperty(String name) {
        if (masked(name)) {
            return null;
        }
        if (observing) {
            synchronized (initialHandoff) {
                if (observing) {
                    keysReadBeforeInstall.add(name);
                    return current.effectiveValues().get(name);
                }
            }
        }
        return current.effectiveValues().get(name);
    }

    @Override
    public boolean containsProperty(String name) {
        return !masked(name) && current.effectiveValues().containsKey(name);
    }

    @Override
    public String[] getPropertyNames() {
        return current.effectiveValues().keySet().toArray(new String[0]);
    }

    /**
     * The admitted stored settings a keyed read asked for before this install, by their served
     * key in the scope the read used: at most one WARN, bounded, names only. Nothing is logged when
     * no such read happened.
     */
    private void reportReadsBeforeInstall(Snapshot installed) {
        Set<String> readTooEarly = new TreeSet<>();
        for (String key : keysReadBeforeInstall) {
            if (installed.effectiveValues().containsKey(key)) {
                readTooEarly.add(installed.storedRows().get(key).scopedName());
            }
        }
        if (readTooEarly.isEmpty()) {
            return;
        }
        LOG.warn(boundedSummary(READ_BEFORE_LOAD_PREFIX, readTooEarly, READ_BEFORE_LOAD_ACTION));
        LOG.debug("Saved settings read before configuration was loaded, all [{}]: {}", readTooEarly.size(), readTooEarly);
    }

    /**
     * Renders {@code <prefix> [N]: [<up to three sorted names>, +M more]. <action>} within
     * {@link #SUMMARY_CHARACTER_CAP} characters. The prefix, the count, the omitted-name
     * indication and the action always survive: only the sample text is cut, with an ellipsis.
     * The caller passes scope-qualified names and never values.
     */
    static String boundedSummary(String prefix, Collection<String> scopedNames, String action) {
        List<String> sorted = new ArrayList<>(new TreeSet<>(scopedNames));
        int count = sorted.size();
        String samples = String.join(", ", sorted.subList(0, Math.min(SUMMARY_SAMPLE_SIZE, count)));
        String omitted = count > SUMMARY_SAMPLE_SIZE ? ", +" + (count - SUMMARY_SAMPLE_SIZE) + " more" : "";
        String head = prefix + " [" + count + "]: [";
        String tail = omitted + "]. " + action;
        int room = SUMMARY_CHARACTER_CAP - head.length() - tail.length();
        if (samples.length() > room) {
            samples = samples.substring(0, Math.max(0, room - 3)) + "...";
        }
        return head + samples + tail;
    }
}

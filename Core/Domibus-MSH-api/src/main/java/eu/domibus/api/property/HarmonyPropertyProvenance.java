package eu.domibus.api.property;

/** The effective provenance of upstream property keys in the boot snapshot. */
public interface HarmonyPropertyProvenance {

    /**
     * Whether the upstream property key has an effective DERIVED feed in the boot snapshot.
     * A classified variable that published no property does not constitute that feed.
     * Other channels and absence return false. The argument is an upstream key such as
     * {@code activeMQ.JMXURL}, never the name of a curated environment variable.
     */
    boolean isDerived(String propertyName);
}

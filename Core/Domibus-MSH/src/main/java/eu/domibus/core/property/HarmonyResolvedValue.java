package eu.domibus.core.property;

/** A present value, including empty text, and its decryption tier. Absence is a null record. */
public record HarmonyResolvedValue(String text, Tier tier) {

    /**
     * Where a password came from, for the decryption decision: a CURATED value is one the bootstrap
     * published from a HARMONY row and stays literal, every other source may carry an envelope the
     * deployment key opens.
     */
    public enum Tier { CURATED, OTHER }

    public static HarmonyResolvedValue other(String text) {
        return text == null ? null : new HarmonyResolvedValue(text, Tier.OTHER);
    }

    public static String textOf(HarmonyResolvedValue value) {
        return value == null ? null : value.text();
    }

    @Override
    public String toString() {
        return "HarmonyResolvedValue[tier=" + tier + "]";
    }
}

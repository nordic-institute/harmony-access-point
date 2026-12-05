package eu.domibus.core.property.tools;

import java.util.Arrays;
import java.util.List;

/**
 * One catalog translate row, read for the property keys it declares. The {@code translate} field
 * has the grammar {@code <Kind> [args...] <property.key>}, the key spelled exactly as the
 * application registers it, and a {@code MultiTarget} row names every token after the kind as a
 * key. The bootstrap applies the row before the JVM starts, so this type carries no transform: the
 * published-catalog check inspects the declarations, and the provenance reads the keys the
 * bootstrap actually fed from the class indexes. Both copies must stay identical.
 */
public record HarmonyTranslateRow(String translate) {

    private static final String MULTI_TARGET = "MultiTarget";

    /**
     * The property key(s) this row declares. A row shorter than a kind and a key is malformed and
     * refuses, so a broken catalog never yields a silent partial map.
     *
     * @param harmonyName the HARMONY_* variable (diagnostics only)
     * @return the property keys in row order (one, except MultiTarget)
     */
    public List<String> propertyKeys(String harmonyName) {
        String[] tokens = translate.trim().split("\\s+");
        if (tokens.length < 2) {
            throw new IllegalArgumentException(harmonyName + ": malformed translate row '" + translate + "'");
        }
        if (MULTI_TARGET.equals(tokens[0])) {
            return List.of(Arrays.copyOfRange(tokens, 1, tokens.length));
        }
        return List.of(tokens[tokens.length - 1]);
    }
}

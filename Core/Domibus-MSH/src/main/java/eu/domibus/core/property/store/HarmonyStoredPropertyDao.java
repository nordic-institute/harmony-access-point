package eu.domibus.core.property.store;

import java.util.List;
import java.util.Optional;

/**
 * Persistence boundary for the UI-owned configuration store ({@link HarmonyStoredPropertyEntity}).
 * The admin write path upserts a single {@code (domainCode, propertyName)} row, reset deletes it,
 * and the snapshot refresh enumerates every row, the root context's initial load included.
 */
public interface HarmonyStoredPropertyDao {

    Optional<HarmonyStoredPropertyEntity> find(String domainCode, String propertyName);

    List<HarmonyStoredPropertyEntity> findAll();

    /**
     * Upserts the value for one key: updates the row when it exists, inserts it otherwise. An empty
     * value is a legitimate set (set-to-empty), so it is stored as an empty string, never null.
     */
    void saveOrUpdate(String domainCode, String propertyName, String value);

    /**
     * Deletes the row for one key (the reset primitive), leaving an absent row absent.
     */
    void deleteByKey(String domainCode, String propertyName);

    /** Whether any stored value is encrypted (an {@code ENC(} row), across all domains. */
    boolean hasEncryptedRows();
}

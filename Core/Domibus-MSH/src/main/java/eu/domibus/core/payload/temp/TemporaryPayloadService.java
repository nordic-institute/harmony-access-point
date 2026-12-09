package eu.domibus.core.payload.temp;

import eu.domibus.api.multitenancy.Domain;

import java.util.function.BooleanSupplier;

/**
 * @author Cosmin Baciu
 * @since 4.1.2
 */
public interface TemporaryPayloadService {

    void cleanTemporaryPayloads(Domain domain, BooleanSupplier shouldStop);
}

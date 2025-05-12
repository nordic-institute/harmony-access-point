package eu.domibus.core.pmode.provider;

import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Process;
import org.apache.commons.lang3.StringUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * @author Ion Perpegel
 * @since 5.2
 */
public class PModeMatchingErrors {

    private final Map<Process, String> processMismatchErrors;
    private final Map<LegConfiguration, String> legMismatchErrors;

    public PModeMatchingErrors() {
        this.processMismatchErrors = new HashMap<>();
        this.legMismatchErrors = new HashMap<>();
    }

    public void addProcessMismatchError(Process process, String newErrorDetail) {
        if (process == null || StringUtils.isBlank(newErrorDetail)) {
            return;
        }
        if (!processMismatchErrors.containsKey(process)) {
            processMismatchErrors.put(process, "For Process:[" + process.getName() + "]");
        }
        processMismatchErrors.put(process, processMismatchErrors.get(process).concat(", ").concat(newErrorDetail));
    }

    public String getProcessMismatchErrorDetails() {
        return String.join("\n", processMismatchErrors.values());
    }

    public void addLegMismatchError(LegConfiguration legConfiguration, String newErrorDetail) {
        if (legConfiguration == null || StringUtils.isBlank(newErrorDetail)) {
            return;
        }
        if (!legMismatchErrors.containsKey(legConfiguration)) {
            legMismatchErrors.put(legConfiguration, "For LegConfiguration:[" + legConfiguration.getName() + "]");
        }
        legMismatchErrors.put(legConfiguration, legMismatchErrors.get(legConfiguration).concat(", ").concat(newErrorDetail));
    }

    public String getLegConfigurationMismatchErrorDetails() {
        return String.join("\n", legMismatchErrors.values());
    }

}

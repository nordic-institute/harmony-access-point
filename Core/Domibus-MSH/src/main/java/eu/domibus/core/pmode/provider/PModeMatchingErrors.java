package eu.domibus.core.pmode.provider;

import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Process;
import org.apache.commons.lang3.StringUtils;

import java.util.*;
import java.util.stream.Collectors;

/**
 * @author Ion Perpegel
 * @since 5.2
 */
public class PModeMatchingErrors {

    private final Map<Process, List<ErrorInfo>> processMismatchErrors;
    private final Map<LegConfiguration, String> legMismatchErrors;

    public PModeMatchingErrors() {
        this.processMismatchErrors = new HashMap<>();
        this.legMismatchErrors = new HashMap<>();
    }

    public void addProcessMismatchError(Process process, String newErrorDetail, boolean shouldTriggerDynamicDiscovery) {
        if (process == null || StringUtils.isBlank(newErrorDetail)) {
            return;
        }
        if (!processMismatchErrors.containsKey(process)) {
            ErrorInfo errorInfo = new ErrorInfo("For Process:[" + process.getName() + "]");
            List<ErrorInfo> list = new ArrayList<>();
            list.add(errorInfo);
            processMismatchErrors.put(process, list);
        }
        List<ErrorInfo> errorInfos = processMismatchErrors.get(process);
        errorInfos
                .add(new ErrorInfo(newErrorDetail, shouldTriggerDynamicDiscovery));
    }

    public String getProcessMismatchErrorDetails() {
         return processMismatchErrors.values().stream().map(
                errorInfos -> errorInfos.stream()
                        .map(ErrorInfo::getErrorDetail)
                        .reduce((a, b) -> a + ", " + b)
                        .orElse(""))
                 .collect(Collectors.joining("\n"));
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

    public boolean shouldTriggerDynamicDiscovery() {
        return processMismatchErrors.values().stream()
                .flatMap(List::stream)
                .anyMatch(ErrorInfo::shouldTriggerDynamicDiscovery);
    }

    private static class ErrorInfo {
        private final String errorDetail;

        private final boolean shouldTriggerDynamicDiscovery;

        public ErrorInfo(String errorDetail, boolean shouldTriggerDynamicDiscovery) {
            this.errorDetail = errorDetail;
            this.shouldTriggerDynamicDiscovery = shouldTriggerDynamicDiscovery;
        }

        public ErrorInfo(String errorDetail) {
            this(errorDetail, false);
        }

        public String getErrorDetail() {
            return errorDetail;
        }

        public boolean shouldTriggerDynamicDiscovery() {
            return shouldTriggerDynamicDiscovery;
        }
    }
}

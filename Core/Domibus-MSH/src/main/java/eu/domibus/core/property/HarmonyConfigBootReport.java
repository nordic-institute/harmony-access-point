package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DATABASE_SCHEMA;

/**
 * Reports three diagnostics from the configuration already established at boot. The application
 * context listener calls it once, after the cluster-synchronized initialization and before the
 * non-synchronized phase, so everything in that phase reads a confirmed configuration store. In
 * order:
 *
 * <ol>
 *   <li>Store report: the root context loaded the store inside its refresh, and this names at INFO,
 *       from that installed snapshot and without another read, the stored rows the deployment owns
 *       and leaves out, and the admitted rows a standing declaration of this node masks. Those
 *       rows are retained, never rewritten or archived: a declaration is local policy while it is
 *       present, the console's accepted configuration stays the shared baseline underneath it, and
 *       withdrawing the declaration reveals the row again.</li>
 *   <li>The operator config census: one INFO line whose comparison across nodes is the
 *       configuration divergence check.</li>
 *   <li>The notice about per-domain marker keys that no longer take effect.</li>
 * </ol>
 *
 * Nothing here decides whether the node starts. The store itself is read by the root context's
 * refresh, which already fails the boot when the store cannot be read and settles the
 * property-encryption key before anything here runs, so nothing here serves defaults in its
 * place. This class owns the ordering and the diagnostics only.
 */
@Service
public class HarmonyConfigBootReport {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyConfigBootReport.class);

    // operator variables that legitimately differ per node: excluded from the census line and its
    // digest so identically configured cluster nodes render identical lines
    private static final Set<String> PER_NODE_VARIABLES = Set.of("HARMONY_NODE_ID");

    private final HarmonyProvenance harmonyProvenance;
    private final HarmonyPropertyStore harmonyPropertyStore;
    private final PropertyProviderHelper propertyProviderHelper;
    private final DomainService domainService;
    private final DomibusConfigurationService domibusConfigurationService;

    public HarmonyConfigBootReport(
        HarmonyProvenance harmonyProvenance,
        HarmonyPropertyStore harmonyPropertyStore,
        PropertyProviderHelper propertyProviderHelper,
        @Lazy DomainService domainService,
        DomibusConfigurationService domibusConfigurationService
    ) {
        this.harmonyProvenance = harmonyProvenance;
        this.harmonyPropertyStore = harmonyPropertyStore;
        this.propertyProviderHelper = propertyProviderHelper;
        this.domainService = domainService;
        this.domibusConfigurationService = domibusConfigurationService;
    }

    public void report() {
        harmonyPropertyStore.reportCurrentSnapshot();
        LOG.info(operatorConfigLine(harmonyProvenance.operatorVariables()));
        warnOnIgnoredMarkerKeys();
    }

    /**
     * Denounces per-domain configuration that no longer takes effect. A domain marker file has two
     * jobs, existing so the domain is discovered and naming the domain's database schema. Every
     * other key it carries is inert from the next boot on, so a value an operator put there is
     * announced instead of silently ignored. Per-domain configuration belongs to the console.
     */
    private void warnOnIgnoredMarkerKeys() {
        if (!propertyProviderHelper.isMultiTenantAware()) {
            return;
        }
        for (Domain domain : domainService.getDomains()) {
            warnOnIgnoredMarkerKeys(domain);
        }
    }

    private void warnOnIgnoredMarkerKeys(Domain domain) {
        List<String> ignoredKeys = ignoredMarkerKeys(domain);
        if (ignoredKeys.isEmpty()) {
            return;
        }
        LOG.warn("Domain [{}] marker file carries [{}] configuration keys that are not applied at boot: [{}]."
                        + " Per-domain configuration is managed through the administration console.",
                domain.getCode(), ignoredKeys.size(), String.join(", ", ignoredKeys));
    }

    /** The marker file's keys beyond its two jobs, sorted. Empty when the file carries nothing else. */
    List<String> ignoredMarkerKeys(Domain domain) {
        String markerFile = domibusConfigurationService.getConfigurationFileName(domain);
        Properties markerKeys = new Properties();
        try (InputStream marker = domibusConfigurationService.getResource(markerFile)) {
            markerKeys.load(marker);
        } catch (Exception unreadable) {
            // the domain booted through discovery, so the notice reports and never stops a boot
            LOG.debug("Could not read the marker file [{}] of domain [{}] for the configuration notice",
                    markerFile, domain.getCode(), unreadable);
            return List.of();
        }
        markerKeys.remove(domain.getCode() + "." + DOMIBUS_DATABASE_SCHEMA);
        return markerKeys.stringPropertyNames().stream().sorted().toList();
    }

    /**
     * Renders the census line: {@code operator config: <n> vars [NAMES...] digest <12-hex>}. The
     * digest is the truncated SHA-256 of the name-sorted {@code NAME=value\n} concatenation.
     * Variables in {@link #PER_NODE_VARIABLES} enter neither the names nor the digest. Values feed
     * the digest but are never logged.
     */
    static String operatorConfigLine(Map<String, String> operatorVariables) {
        // names are ASCII by construction, so natural order is byte order
        Map<String, String> included = new TreeMap<>(operatorVariables);
        included.keySet().removeAll(PER_NODE_VARIABLES);
        StringBuilder names = new StringBuilder();
        StringBuilder canonical = new StringBuilder();
        for (Map.Entry<String, String> variable : included.entrySet()) {
            if (names.length() > 0) {
                names.append(' ');
            }
            names.append(variable.getKey());
            canonical.append(variable.getKey()).append('=').append(variable.getValue()).append('\n');
        }
        return "operator config: " + included.size() + " vars [" + names + "] digest "
                + sha256Hex12(canonical.toString());
    }

    private static String sha256Hex12(String canonical) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 12);
        } catch (NoSuchAlgorithmException algorithmMissing) {
            // SHA-256 is mandated by every JVM. Absence is a broken runtime, not a recoverable state.
            throw new IllegalStateException("SHA-256 is not available", algorithmMissing);
        }
    }
}

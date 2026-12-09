package eu.domibus.core.property;

import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.property.DomibusPropertyChangeListener;
import eu.domibus.api.property.DomibusPropertyChangeNotifier;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.property.PluginPropertyChangeListener;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Handles the change of a configuration property, being it a core or external module property that is handled globally(JMS< WS)
 * Notifies all listeners ( core and adapted external module listeners ) and broadcasts to all nodes in the cluster
 *
 * @author Ion Perpegel
 * @since 4.1.1
 */
@Service
public class PropertyChangeNotifierImpl implements DomibusPropertyChangeNotifier {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PropertyChangeNotifierImpl.class);

    protected List<DomibusPropertyChangeListener> allPropertyChangeListeners;

    private final SignalService signalService;

    public PropertyChangeNotifierImpl(
            List<DomibusPropertyChangeListener> propertyChangeListeners,
            List<PluginPropertyChangeListener> pluginPropertyChangeListeners,
            SignalService signalService) {

        this.signalService = signalService;

        allPropertyChangeListeners = new ArrayList<>();
        allPropertyChangeListeners.addAll(propertyChangeListeners);

        //adapt plugin prop change listeners to treat them all with polymorphism
        List<DomibusPropertyChangeListener> pluginPropertyChangeListenerAdapters = getPluginPropertyChangeListenerAdapters(pluginPropertyChangeListeners);
        allPropertyChangeListeners.addAll(pluginPropertyChangeListenerAdapters);
    }

    @Override
    public void signalPropertyValueChanged(String domainCode, String propertyName, String propertyValue, boolean broadcast)
            throws DomibusPropertyException {

        //notify all interested listeners(core or external) that the property changed
        List<DomibusPropertyChangeListener> listenersToNotify = allPropertyChangeListeners.stream()
                .filter(listener -> listener.handlesProperty(propertyName))
                .collect(Collectors.toList());
        LOG.trace("Notifying [{}] property change listeners of the change of [{}] property", listenersToNotify.size(), propertyName);
        listenersToNotify.forEach(listener -> notifyListener(listener, domainCode, propertyName, propertyValue));

        if (!broadcast) {
            LOG.trace("No broadcasting of property [{}] changed event", propertyName);
            return;
        }

        //signal for other nodes in the cluster
        LOG.debug("Broadcasting property [{}] changed event", propertyName);
        try {
            // the receive path re-reads the shared store and ignores the payload, so the signal
            // never carries the value: encrypted properties travel here in cleartext otherwise
            signalService.signalDomibusPropertyChange(domainCode, propertyName, StringUtils.EMPTY);
        } catch (Exception ex) {
            // the change is stored and applied on this node, so a failed notice must not reach the
            // caller as a rejection, which would undo it
            LOG.warn("Property [{}] changed on domain [{}] and was applied on this node, but notifying the other nodes failed",
                    propertyName, domainCode, ex);
        }
    }

    @Override
    public void addListener(DomibusPropertyChangeListener domibusPropertyChangeListener) {
        allPropertyChangeListeners.add(domibusPropertyChangeListener);
    }

    protected void notifyListener(DomibusPropertyChangeListener listener, String domainCode, String propertyName, String propertyValue) {
        try {
            listener.propertyValueChanged(domainCode, propertyName, propertyValue);
        } catch (DomibusPropertyException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new DomibusPropertyException("Exception executing listener " + listener.getClass().getName() + " for property " + propertyName, ex);
        }
    }

    protected List<DomibusPropertyChangeListener> getPluginPropertyChangeListenerAdapters(List<PluginPropertyChangeListener> pluginPropertyChangeListeners) {
        List<DomibusPropertyChangeListener> result = new ArrayList<>();
        pluginPropertyChangeListeners.forEach(listener -> result.add(new PluginPropertyChangeListenerAdapter(listener)));
        return result;
    }
}

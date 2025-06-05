package eu.domibus.core.metrics;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

import io.dropwizard.metrics.servlets.AdminServlet;
import io.dropwizard.metrics.servlets.MetricsServlet;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * @author Catalin Enache
 * @since 4.2
 */
public class DomibusAdminServlet extends AdminServlet {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusAdminServlet.class);

    @SuppressWarnings("squid:S2226") // Following the pattern of AdminServlet
    private transient MetricsServlet domibusMetricsServlet;
    @SuppressWarnings("squid:S2226") // Following the pattern of AdminServlet
    private transient String metricsUri;

    @Override
    public void init(ServletConfig config) throws ServletException {
        super.init(config);

        this.domibusMetricsServlet = new DomibusMetricsServlet();
        this.domibusMetricsServlet.init(config);

        this.metricsUri = config.getInitParameter(METRICS_URI_PARAM_KEY) != null ? config.getInitParameter(METRICS_URI_PARAM_KEY) : DEFAULT_METRICS_URI;
        LOG.debug("metricsUri=[{}]", this.metricsUri);
    }


    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        final String uri = req.getPathInfo();
        if (uri != null && uri.startsWith(metricsUri)) {
            LOG.debug("calling domibusMetricsServlet service");
            domibusMetricsServlet.service(req, resp);
        } else {
            LOG.debug("calling super service");
            super.service(req, resp);
        }
    }
}

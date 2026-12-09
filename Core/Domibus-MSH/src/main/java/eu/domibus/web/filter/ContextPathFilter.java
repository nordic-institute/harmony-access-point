package eu.domibus.web.filter;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.util.StringUtils;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Filter that appends the {@value "/console"} path immediately after the context path when missing.
 *
 * @author Sebastian-Ion TINCU
 * @since 5.2
 */
public class ContextPathFilter implements Filter {

    private static final DomibusLogger LOG =  DomibusLoggerFactory.getLogger(ContextPathFilter.class);

    @Override
    public void doFilter(ServletRequest request, ServletResponse response,
                         FilterChain chain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        String context = req.getContextPath();
        String uri = req.getRequestURI();
        String query = req.getQueryString();

        LOG.trace("Checking missing \"/console\" path inside request [{}] having query string [{}]", uri, query);

        if (!uri.matches("^" + context + "$") // handled by the RedirectView controllers
                && !uri.matches("^" + context + "/$") // handled by the RedirectView controllers
                && !uri.matches("^" + context + "/(rest|services|metrics|ext|api|sso|console)(/.*)?$")) { // ignore "rest", ..., or if "console" is already present
            String target = StringUtils.replace(uri, context,  context + "/console");
            target += (query != null) ? "?" + query: "";
            LOG.debug("Appended missing \"/console\" to the context path inside request [{}]", target);
            resp.sendRedirect(target);
            return;
        }

        chain.doFilter(request, response);
    }
}
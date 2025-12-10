package eu.domibus.web.filter;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

import javax.servlet.*;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;
import java.io.CharArrayWriter;
import java.io.IOException;
import java.io.PrintWriter;

/**
 * Filter that overwrites the context path present as the value of the {@code base@href} attribute inside the
 * application welcome file.
 *
 * @author Sebastian-Ion TINCU
 * @since 5.2
 */
public class ContextPathFilter implements Filter {

    private static final DomibusLogger LOG =  DomibusLoggerFactory.getLogger(ContextPathFilter.class);

    private static final String PLACEHOLDER = "%BASE_PATH%";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response,
                         FilterChain chain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        // Capture the original response body so we can modify it
        CharResponseWrapper wrapper = new CharResponseWrapper(resp);
        chain.doFilter(request, wrapper); // let the static resource be rendered

        String ctxPath = req.getContextPath();
        String original = wrapper.toString();
        String updated = original.replace(PLACEHOLDER, ctxPath);

        LOG.debug("Updating context path: [{}] inside HTTP response for [{}]", ctxPath, req.getServletPath());

        byte[] bytes = updated.getBytes(response.getCharacterEncoding());
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
    }

    /* --------------------------------------------------------------
     * Helper class – wraps the HttpServletResponse so we can capture
     * the output as a String instead of sending it straight to the client.
     * -------------------------------------------------------------- */
    private static class CharResponseWrapper extends HttpServletResponseWrapper {
        private final CharArrayWriter charWriter = new CharArrayWriter();

        CharResponseWrapper(HttpServletResponse response) {
            super(response);
        }

        @Override
        public PrintWriter getWriter() {
            return new PrintWriter(charWriter);
        }

        @Override
        public ServletOutputStream getOutputStream() {
            // We don’t expect binary output for HTML, but just in case:
            return new ServletOutputStream() {
                @Override
                public boolean isReady() { return true; }

                @Override
                public void setWriteListener(WriteListener wl) { /* no‑op */ }

                @Override
                public void write(int b) {
                    charWriter.write(b);
                }
            };
        }

        @Override
        public String toString() {
            return charWriter.toString();
        }
    }
}
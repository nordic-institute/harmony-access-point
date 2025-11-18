package eu.domibus.api.datasource;

import org.apache.commons.io.input.AutoCloseInputStream;

import jakarta.activation.FileDataSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.BiFunction;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
public class AutoCloseFileDataSource extends FileDataSource {

    protected String absoluteFilepath;
    private final String domainCode;
    private final String contentType;
    private final BiFunction<String, String, InputStream> inputStreamFactory;


    public AutoCloseFileDataSource(String domainCode, String absoluteFilepath, String contentType, BiFunction<String, String, InputStream> inputStreamFactory) {
        super(absoluteFilepath);
        this.absoluteFilepath = absoluteFilepath;
        this.contentType = contentType;
        this.domainCode = domainCode;
        this.inputStreamFactory = inputStreamFactory;
    }

    @Override
    public String getContentType() {
        return contentType;
    }

    /**
     *
     * @return {@link AutoCloseInputStream} which closes automatically when reading EOF; otherwise the caller has to close the stream
     * @throws IOException
     */
    @Override
    public InputStream getInputStream() throws IOException {
        return AutoCloseInputStream.builder()
                .setInputStream(inputStreamFactory.apply(domainCode, absoluteFilepath))
                .get();
    }

    @Override
    public OutputStream getOutputStream() throws IOException {
        throw new UnsupportedOperationException("AutoCloseFileDataSource does not support getOutputStream method");
    }
}

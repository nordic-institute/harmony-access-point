package eu.domibus.api.util;

import org.apache.http.Header;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.List;


/**
 * Created by Cosmin Baciu on 13-Jul-16.
 */
public interface HttpUtil {
    ByteArrayInputStream postBytes(String url, List<Header> headers, byte[] bytesToSend) throws IOException, NoSuchAlgorithmException, KeyManagementException;

    ByteArrayInputStream downloadURL(String url) throws IOException, NoSuchAlgorithmException, KeyManagementException;
}

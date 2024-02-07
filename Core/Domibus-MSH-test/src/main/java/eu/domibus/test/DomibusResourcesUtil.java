package eu.domibus.test;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public class DomibusResourcesUtil {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusResourcesUtil.class);

    public static void copyResourceToDisk(File domibusConfigLocation, String resourceFolder, String destFolder) throws IOException {
        final File destDirectory = new File(domibusConfigLocation, destFolder);
        FileUtils.forceMkdir(destDirectory);

        final PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();

        final Resource[] resourceList = resolver.getResources("classpath*:" + resourceFolder + "/*");
        for (Resource resource : resourceList) {
            final String fileName = resource.getFilename();
            final String url = resource.getURL().toString();

            //we only take into account resources from the target/classes and thus excluding target/test-classes; this is needed to avoid endless recursion when copying resources
            if (!StringUtils.containsIgnoreCase(url, "target/classes")) {
                LOG.debug("Skip copying file [{}]", url);
                continue;
            }

            if (resource.isReadable() && fileName != null) {
                LOG.info("Copying resource [{}] to [{}]", resource, destDirectory);
                final File destinationPath = new File(destDirectory, fileName);
                Files.copy(resource.getInputStream(), destinationPath.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } else {
                LOG.info("Copying directory [{}] to [{}]", resource, destDirectory);
                final String directoryPath = resource.getURL().toString();
                String directoryClasspath = StringUtils.substringAfter(directoryPath, "target/classes");
                if (StringUtils.startsWith(directoryClasspath, "/")) {
                    directoryClasspath = StringUtils.substringAfter(directoryClasspath, "/");
                }

                copyResourceToDisk(domibusConfigLocation, directoryClasspath, directoryClasspath);
            }
        }
    }
}

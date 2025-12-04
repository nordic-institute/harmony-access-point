package eu.domibus.core.util;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class FileServiceUtilTestIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(FileServiceUtilTestIT.class);

    final File parentDir = new File("target/test");

    @Test
    public void testCopyFile() throws IOException {
        Path path = Path.of(parentDir.getAbsolutePath(), "myfile" + System.nanoTime() + ".txt");
        copyContentToFile(path);
        Files.delete(path);
    }

    private void copyContentToFile(Path path) throws IOException {
        String content = "hello";
        new File(path.toAbsolutePath().toString()).getParentFile().mkdirs();
        new File(path.toAbsolutePath().toString()).createNewFile();
        OutputStream os = Files.newOutputStream(path);

        final ByteArrayInputStream inputStream = new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
        new FileServiceUtilImpl().copyToFile(inputStream, os);
    }

    @Disabled//comment to test the performance
    @Test
    public void stressTestCopyFile() throws IOException, InterruptedException {
        Runnable copyToFileRunnable = () -> {
            try {
                copyContentToFile(Path.of(parentDir.getAbsolutePath(), "myfile" + System.nanoTime() + ".txt"));
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        };
        List<Thread> threads = new ArrayList<>();
        final long start = System.currentTimeMillis();
        for (int i = 0; i < 500; i++) {
            final Thread thread = new Thread(copyToFileRunnable);
            threads.add(thread);
            thread.start();
        }
        for (int i = 0; i < 500; i++) {
            threads.get(i).join();
        }

        final long duration = System.currentTimeMillis() - start;
        LOG.info("-------------Duration in ms [{}]", duration);

        FileUtils.deleteDirectory(parentDir);
    }
}

package eu.domibus.api.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import java.util.*;
import java.util.concurrent.*;

public class DatePrefixedGenericSequenceIdGeneratorTest {

    private DatePrefixedGenericSequenceIdGenerator idGenerator;

    @BeforeEach
    public void setUp() {
        idGenerator = new DatePrefixedGenericSequenceIdGenerator();
    }

    @Test
    public void testGenerateUniqueIdsInSingleThread() throws InterruptedException, ExecutionException {
        int numberOfThreads = 1;
        int idsPerThread = 10000;
        testGenerateUniqueIds(numberOfThreads, idsPerThread);
    }

    @Test
    public void testGenerateUniqueIdsAcrossMultipleThreads() throws InterruptedException, ExecutionException { 
        int numberOfThreads = 10;
        int idsPerThread = 1000;
        testGenerateUniqueIds(numberOfThreads, idsPerThread);
    }

    @Test
    public void testGenerateUniqueIdsAcrossLotsOfThreads() throws InterruptedException, ExecutionException { 
        int numberOfThreads = 200;
        int idsPerThread = 50;
        testGenerateUniqueIds(numberOfThreads, idsPerThread);
    }

    private void testGenerateUniqueIds(int numberOfThreads, int idsPerThread) throws InterruptedException, ExecutionException {
        ExecutorService executorService = Executors.newFixedThreadPool(numberOfThreads);
        Set<Long> uniqueIds = Collections.synchronizedSet(new HashSet<>());

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < numberOfThreads; i++) {
            tasks.add(() -> {
                for (int j = 0; j < idsPerThread; j++) {
                    Long id = (Long) idGenerator.generate(null, null);
                    uniqueIds.add(id);
                }
                return null;
            });
        }
        List<Future<Void>> futures = executorService.invokeAll(tasks);
        for (Future<Void> future : futures) {
            future.get();
        }
        executorService.shutdown();

        int expectedCount = numberOfThreads * idsPerThread;
        Assertions.assertEquals(expectedCount, uniqueIds.size());
    }
}
package net.microfalx.lang;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class IdGeneratorTest {

    private final Set<Long> ids = new ConcurrentSkipListSet<>();

    @Test
    void next() {
        for (int i = 0; i < 1000000; i++) {
            long next = IdGenerator.get().next();
            assertTrue(ids.add(next), "Failed after " + i + " iterations, duplicate id: " + next);
        }
    }

    @Test
    void rangeStart() {
        long rangeStart = IdGenerator.rangeStart(Instant.now());
        for (int i = 0; i < 1000000; i++) {
            long next = IdGenerator.get().next();
            assertTrue(next >= rangeStart);
        }
    }

    @Test
    void nextWithMultipleThreads() {
        IdGenerator generator = IdGenerator.get("threads");
        long count = IntStream.range(0, 1000000).parallel().mapToLong(i -> generator.next()).distinct().count();
        assertEquals(1000000, count);
    }

    @Test
    void nextWithSequenceExhausted() {
        IdGenerator generator = new IdGenerator("test", 5);
        long timestamp = IdGenerator.EPOCH + 1000;
        Set<Long> ids = new HashSet<>();
        long previous = 0;
        for (int i = 0; i < 20000; i++) {
            long next = generator.getNextId(previous, timestamp);
            assertTrue(next > previous);
            assertEquals(5, (next >> 13) & 1023);
            assertTrue(ids.add(next));
            previous = next;
        }
    }

    @Test
    void nextWithClockMovedBack() {
        IdGenerator generator = new IdGenerator("test", 5);
        long previous = generator.getNextId(0, IdGenerator.EPOCH + 1000);
        assertEquals(previous + 1, generator.getNextId(previous, IdGenerator.EPOCH + 500));
    }

    @Test
    void nextUsesCurrentTime() throws InterruptedException {
        IdGenerator generator = IdGenerator.get("time");
        generator.next();
        Thread.sleep(20);
        long rangeStart = IdGenerator.rangeStart(Instant.now());
        assertTrue(generator.next() >= rangeStart);
    }

    @Test
    void getReturnsSameInstance() {
        assertSame(IdGenerator.get(), IdGenerator.get(""));
        assertSame(IdGenerator.get(), IdGenerator.get("default"));
        assertSame(IdGenerator.get("test"), IdGenerator.get("test"));
    }

}

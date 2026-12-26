package net.microfalx.lang;

import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static java.lang.System.currentTimeMillis;
import static net.microfalx.lang.ArgumentUtils.requireNonNull;
import static net.microfalx.lang.ExceptionUtils.getRootCauseDescription;
import static net.microfalx.lang.StringUtils.isEmpty;
import static net.microfalx.lang.StringUtils.toIdentifier;

/**
 * A UUID generator based on Twitter <a href="https://blog.twitter.com/engineering/en_us/a/2010/announcing-snowflake">snowflake</a>.
 * <p>
 * An id contains the time when it was generated (milliseconds), the server which generated it and a sequence. The ids
 * returned by a generator are unique and always increase. Generators with different identifiers are independent, which
 * means they can return the same id.
 */
public class IdGenerator implements Identifiable<String> {

    private static final String DEFAULT_ID = "default";

    private static final int SERVER_BITS = 10;
    private static final int SEQUENCE_BITS = 13;
    private static final int TIMESTAMP_SHIFT = SERVER_BITS + SEQUENCE_BITS;
    private static final long SEQUENCE_MASK = (1L << SEQUENCE_BITS) - 1;

    static final long EPOCH = ZonedDateTime.parse("2024-01-01T00:00:00Z").toInstant().toEpochMilli();

    static volatile int SERVER_ID = -1;

    private final String id;
    private final int serverId;
    private final AtomicLong lastId = new AtomicLong();

    private static final Map<String, IdGenerator> GENERATORS = new ConcurrentHashMap<>();

    /**
     * Returns the default generator.
     *
     * @return a non-null instance
     */
    public static IdGenerator get() {
        return getOrCreate(DEFAULT_ID);
    }

    /**
     * Returns the generator with a given identifier.
     *
     * @param id the identifier, the default generator is returned if empty
     * @return a non-null instance
     */
    public static IdGenerator get(String id) {
        return isEmpty(id) ? get() : getOrCreate(toIdentifier(id));
    }

    @Override
    public String getId() {
        return id;
    }


    /**
     * Returns the start of the id range for a given instance.
     * <p>
     * All keys generated after this time stamp start at this range.
     *
     * @param instant the instance
     * @return the start of the range
     */
    public static long rangeStart(Instant instant) {
        requireNonNull(instant);
        long value = instant.toEpochMilli() - EPOCH;
        value <<= TIMESTAMP_SHIFT;
        value &= 0x7fff_ffff_ffff_ffffL;
        return value;
    }

    IdGenerator(String id, int serverId) {
        this.id = isEmpty(id) ? DEFAULT_ID : id;
        this.serverId = serverId;
    }

    /**
     * Returns the next (sortable) UUID.
     *
     * @return a positive integer
     */
    public long next() {
        return lastId.updateAndGet(previous -> getNextId(previous, currentTimeMillis()));
    }

    /**
     * Returns the next (sortable) UUID as a string.
     *
     * @return a non-null String
     */
    public String nextAsString() {
        long id = next();
        return Long.toString(id, Character.MAX_RADIX);
    }

    /**
     * Returns the id which follows the previous one.
     * <p>
     * If the sequence is exhausted for the current millisecond (or the clock was moved back), the generator continues
     * with the millisecond after the one used by the previous id, so an id is never repeated.
     */
    long getNextId(long previous, long timestamp) {
        long first = getFirstId(timestamp - EPOCH);
        if (first > previous) return first;
        boolean sequenceExhausted = (previous & SEQUENCE_MASK) == SEQUENCE_MASK;
        return sequenceExhausted ? getFirstId((previous >> TIMESTAMP_SHIFT) + 1) : previous + 1;
    }

    private long getFirstId(long elapsed) {
        return ((elapsed << TIMESTAMP_SHIFT) | ((long) serverId << SEQUENCE_BITS)) & Long.MAX_VALUE;
    }

    private static IdGenerator getOrCreate(String id) {
        return GENERATORS.computeIfAbsent(id, key -> new IdGenerator(key, getServerId()));
    }

    private static int getServerId() {
        if (SERVER_ID > 0) return SERVER_ID;
        try {
            byte[] address = InetAddress.getLocalHost().getAddress();
            int addressLength = address.length;
            int serverId = (int) address[addressLength - 1] & 0xFF | (int) address[addressLength - 2] & 0xFF << 8
                    | (int) address[addressLength - 3] & 0xFF << 16;
            SERVER_ID = serverId % 1024;
        } catch (UnknownHostException e) {
            LoggerFactory.getLogger(IdGenerator.class).warn("Failed to extract server id: {}", getRootCauseDescription(e));
            SERVER_ID = 0;
        }
        return SERVER_ID;
    }
}

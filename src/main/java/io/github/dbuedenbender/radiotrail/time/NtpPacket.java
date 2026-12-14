package io.github.dbuedenbender.radiotrail.time;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** Layout of the 48-byte NTP/SNTP packets (RFC 5905): validates requests and builds the server's reply. */
final class NtpPacket {

    static final int SIZE = 48;
    private static final int MODE_CLIENT = 3;
    private static final int MODE_SERVER = 4;
    private static final int LEAP_UNSYNCHRONIZED = 3;
    private static final int STRATUM_PRIMARY = 1;
    private static final int STRATUM_UNSYNCHRONIZED = 16;
    /** Seconds between 1900-01-01 (NTP) and 1970-01-01 (Unix). */
    private static final long EPOCH_OFFSET = 2_208_988_800L;
    /** Clock resolution as a power of two in seconds: 2^-10, about 1 ms. */
    private static final byte PRECISION = -10;
    /** Assumed maximum error relative to GNSS time: 0.25 s as a 16.16 fixed-point number. */
    private static final int ROOT_DISPERSION = 0x4000;
    private static final byte[] REFERENCE_ID = "GNSS".getBytes(StandardCharsets.US_ASCII);

    private NtpPacket() {
    }

    /**
     * Reply to a client request.
     *
     * @param receive   time the request arrived, null = clock not synchronized
     * @param transmit  time the reply is sent
     * @param reference time at which the clock was last set
     * @return null if the packet is not a valid client request
     */
    static byte[] reply(byte[] request, int length, Instant receive, Instant transmit, Instant reference) {
        if (length < SIZE) {
            return null;
        }
        int mode = request[0] & 0x7;
        int version = (request[0] >> 3) & 0x7;
        if (mode != MODE_CLIENT || version < 1 || version > 4) {
            return null;
        }
        boolean synced = receive != null && transmit != null;
        ByteBuffer b = ByteBuffer.allocate(SIZE);
        b.put((byte) ((synced ? 0 : LEAP_UNSYNCHRONIZED) << 6 | version << 3 | MODE_SERVER));
        b.put((byte) (synced ? STRATUM_PRIMARY : STRATUM_UNSYNCHRONIZED));
        b.put(request[2]);                       // client's poll interval
        b.put(PRECISION);
        b.putInt(0);                             // root delay: directly at the source
        b.putInt(ROOT_DISPERSION);
        b.put(REFERENCE_ID);
        b.putLong(synced && reference != null ? timestamp(reference) : 0);
        b.put(request, 40, 8);                   // originate = client's transmit time
        b.putLong(synced ? timestamp(receive) : 0);
        b.putLong(synced ? timestamp(transmit) : 0);
        return b.array();
    }

    /** NTP timestamp: 32 bits of seconds since 1900 (overflow in 2036, era 1) and 32 bits of fractional seconds. */
    static long timestamp(Instant t) {
        long seconds = t.getEpochSecond() + EPOCH_OFFSET;
        long fraction = ((long) t.getNano() << 32) / 1_000_000_000L;
        return seconds << 32 | fraction;
    }

    /** Inverse of {@link #timestamp} for times between 1968 and 2104. */
    static Instant instant(long timestamp) {
        long seconds = timestamp >>> 32;
        if (seconds < 0x8000_0000L) {
            seconds += 1L << 32;                 // era 1: from 2036
        }
        long nanos = ((timestamp & 0xFFFF_FFFFL) * 1_000_000_000L) >>> 32;
        return Instant.ofEpochSecond(seconds - EPOCH_OFFSET, nanos);
    }
}

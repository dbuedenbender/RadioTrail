package io.github.dbuedenbender.radiotrail.time;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TimeServiceTest {

    private static final Instant T = Instant.parse("2026-11-11T09:00:00Z");
    private static final long SECOND = 1_000_000_000L;

    private static byte[] request(int version, int mode, long transmit) {
        ByteBuffer b = ByteBuffer.allocate(48);
        b.put((byte) (version << 3 | mode));
        b.put(2, (byte) 6);
        b.putLong(40, transmit);
        return b.array();
    }

    @Test
    void clockFollowsTheFixWithTheSmallestDelay() {
        GnssClock clock = new GnssClock();
        assertNull(clock.now(0));
        clock.update(T, 1_000 + 300_000_000L);                       // 300 ms late
        clock.update(T.plusSeconds(1), 1_000 + SECOND + 50_000_000L); // 50 ms late
        clock.update(T.plusSeconds(2), 1_000 + 2 * SECOND + 200_000_000L);
        assertEquals(T.plusSeconds(3), clock.now(1_000 + 3 * SECOND + 50_000_000L));
        assertEquals(T.plusSeconds(2), clock.lastFix());
    }

    @Test
    void timestampAheadOfTheOthersIsIgnored() {
        GnssClock clock = new GnssClock();
        clock.update(T, 100_000_000L);
        clock.update(T.plusSeconds(1 + 18), SECOND + 100_000_000L);  // 18 s ahead (leap seconds not corrected)
        clock.update(T.plusSeconds(2), 2 * SECOND + 100_000_000L);
        assertEquals(T.plusSeconds(3), clock.now(3 * SECOND + 100_000_000L));
    }

    @Test
    void clockForgetsOldFixesAndExpires() {
        GnssClock clock = new GnssClock();
        clock.update(T, 0);                                           // no delay, drops out of the window later
        for (int i = 1; i <= GnssClock.WINDOW; i++) {
            clock.update(T.plusSeconds(i), i * SECOND + 100_000_000L);
        }
        long now = GnssClock.WINDOW * SECOND + 100_000_000L;
        assertEquals(T.plusSeconds(GnssClock.WINDOW), clock.now(now));
        assertNotNull(clock.now(now + GnssClock.HOLDOVER.toNanos()));
        assertNull(clock.now(now + GnssClock.HOLDOVER.toNanos() + 1), "no longer synchronized after five minutes without a fix");
    }

    @Test
    void timestampsRoundTripAcrossThe2036Rollover() {
        Instant t = Instant.parse("2026-11-11T09:00:00.250Z");
        // 1970 seconds + 70 years offset in the upper 32 bits, 0.25 s as the fraction below
        assertEquals((1_794_387_600L + 2_208_988_800L) << 32 | 0x4000_0000L, NtpPacket.timestamp(t));
        assertEquals(t, NtpPacket.instant(NtpPacket.timestamp(t)));
        Instant later = Instant.parse("2040-01-01T00:00:00Z");
        assertEquals(later, NtpPacket.instant(NtpPacket.timestamp(later)));
    }

    @Test
    void replyCarriesServerTimesAndEchoesTheClient() {
        byte[] reply = NtpPacket.reply(request(3, 3, 0x1122_3344_5566_7788L), 48, T, T.plusMillis(1), T.minusSeconds(1));
        ByteBuffer b = ByteBuffer.wrap(reply);
        assertEquals(48, reply.length);
        assertEquals(3 << 3 | 4, b.get(0), "no leap indicator, client version, server mode");
        assertEquals(1, b.get(1), "Stratum 1");
        assertEquals(6, b.get(2), "client poll interval");
        assertEquals("GNSS", new String(reply, 12, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(T.minusSeconds(1), NtpPacket.instant(b.getLong(16)));
        assertEquals(0x1122_3344_5566_7788L, b.getLong(24), "originate = client transmit time");
        assertEquals(T, NtpPacket.instant(b.getLong(32)));
        long transmitNanos = Duration.between(T, NtpPacket.instant(b.getLong(40))).toNanos();
        assertEquals(1_000_000, transmitNanos, 1, "1 ms later, up to rounding of the fraction");
    }

    @Test
    void replyWithoutTimeSaysUnsynchronized() {
        ByteBuffer b = ByteBuffer.wrap(NtpPacket.reply(request(4, 3, 7), 48, null, null, null));
        assertEquals((byte) (3 << 6 | 4 << 3 | 4), b.get(0));
        assertEquals(16, b.get(1));
        assertEquals(7, b.getLong(24));
        assertEquals(0, b.getLong(40));
    }

    @Test
    void onlyClientRequestsAreAnswered() {
        assertNull(NtpPacket.reply(request(4, 4, 0), 48, T, T, T), "reply from a server");
        assertNull(NtpPacket.reply(request(4, 3, 0), 47, T, T, T), "too short");
        assertNull(NtpPacket.reply(request(0, 3, 0), 48, T, T, T), "Version 0");
    }

    @Test
    void serverAnswersOverUdp() throws IOException {
        GnssClock clock = new GnssClock();
        clock.update(T, System.nanoTime());
        try (SntpServer server = new SntpServer(clock); DatagramSocket client = new DatagramSocket()) {
            assertFalse(server.status().running());
            server.start(0);
            SntpServer.Status status = server.status();
            assertTrue(status.running());

            byte[] request = request(4, 3, 42);
            client.setSoTimeout(5_000);
            client.send(new DatagramPacket(request, request.length, InetAddress.getLoopbackAddress(), status.port()));
            DatagramPacket reply = new DatagramPacket(new byte[64], 64);
            client.receive(reply);

            ByteBuffer b = ByteBuffer.wrap(reply.getData());
            assertEquals(48, reply.getLength());
            assertEquals(1, b.get(1));
            assertEquals(42, b.getLong(24));
            Duration sinceFix = Duration.between(T, NtpPacket.instant(b.getLong(40)));
            assertTrue(!sinceFix.isNegative() && sinceFix.compareTo(Duration.ofSeconds(5)) < 0, sinceFix.toString());
            assertEquals(1, server.status().requests());

            server.stop();
            assertFalse(server.status().running());
        }
    }
}

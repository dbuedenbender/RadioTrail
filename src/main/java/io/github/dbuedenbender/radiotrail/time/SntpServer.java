package io.github.dbuedenbender.radiotrail.time;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Small SNTP server (RFC 5905, UDP): answers time requests from the network using the {@link GnssClock}.
 * Without current GNSS time it reports itself as unsynchronized instead of passing on the system time.
 */
public final class SntpServer implements AutoCloseable {

    public static final int DEFAULT_PORT = 123;

    /**
     * @param running    the server is listening
     * @param port       UDP port, 0 if it is not running
     * @param requests   requests answered since the start
     * @param lastClient address of the last client, null before the first request
     */
    public record Status(boolean running, int port, long requests, String lastClient) {
    }

    private final GnssClock clock;
    private DatagramSocket socket;
    /** Atomic because the status is read from the UI thread while the server thread counts. */
    private final AtomicLong requests = new AtomicLong();
    private volatile String lastClient;

    public SntpServer(GnssClock clock) {
        this.clock = clock;
    }

    /**
     * Opens the port and answers requests in a separate thread.
     *
     * @param port UDP port, 0 = any free port
     * @throws IOException if the port is in use or blocked
     */
    public synchronized void start(int port) throws IOException {
        if (socket != null) {
            return;
        }
        DatagramSocket s = new DatagramSocket(port);
        socket = s;
        requests.set(0);
        lastClient = null;
        Thread worker = new Thread(() -> serve(s), "sntp-server");
        worker.setDaemon(true);
        worker.start();
    }

    public synchronized void stop() {
        if (socket != null) {
            socket.close();
            socket = null;
        }
    }

    public synchronized Status status() {
        return new Status(socket != null, socket == null ? 0 : socket.getLocalPort(), requests.get(), lastClient);
    }

    private void serve(DatagramSocket s) {
        byte[] buffer = new byte[512];
        while (!s.isClosed()) {
            try {
                DatagramPacket request = new DatagramPacket(buffer, buffer.length);
                s.receive(request);
                Instant receive = clock.now(System.nanoTime());
                byte[] reply = NtpPacket.reply(buffer, request.getLength(), receive, clock.now(System.nanoTime()),
                        clock.lastFix());
                if (reply == null) {
                    continue;
                }
                // Count before sending so a client that has the reply also sees the updated status.
                lastClient = request.getAddress().getHostAddress();
                requests.incrementAndGet();
                s.send(new DatagramPacket(reply, reply.length, request.getSocketAddress()));
            } catch (IOException e) {
                // closed: the loop ends; otherwise only this one packet was affected
            }
        }
    }

    @Override
    public void close() {
        stop();
    }
}

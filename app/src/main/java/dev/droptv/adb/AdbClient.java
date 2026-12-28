package dev.droptv.adb;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.CharsetDecoder;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.function.LongConsumer;
import java.util.function.Consumer;

/**
 * Single-connection classic TCP ADB client. Operations are blocking and serialized.
 * Call close() from another thread to cancel a pending network operation.
 */
public final class AdbClient implements Closeable {
    private static final int CNXN = tag("CNXN"), AUTH = tag("AUTH"), STLS = tag("STLS");
    private static final int OPEN = tag("OPEN"), CLSE = tag("CLSE"), WRTE = tag("WRTE"), OKAY = tag("OKAY");
    private static final int SEND = tag("SEND"), DATA = tag("DATA"), DONE = tag("DONE"), FAIL = tag("FAIL");
    private static final int TOKEN = 1, SIGNATURE = 2, PUBLIC_KEY = 3;
    private static final int VERSION = 0x01000001; // Skip checksums if supported by both peers.
    private static final int MAX_PACKET = 256 * 1024;
    private static final int MAX_DATA = 64 * 1024;
    private static final byte[] EMPTY = new byte[0];

    private final KeyPair keys;
    private final Socket socket = new Socket();
    private final ByteBuffer sendHeader = buffer(24), receiveHeader = buffer(24);
    private final Object writeLock = new Object();
    private boolean shellV2;
    private DataInputStream in;
    private OutputStream out;
    private boolean checksums = true;
    private int payloadLimit;
    private int streamId;

    public AdbClient(KeyPair keys) {
        this.keys = keys;
    }

    public synchronized void connect(String ipv4, int port, Runnable awaitingApproval) throws IOException {
        connect(ipv4, port, awaitingApproval, true);
    }

    /** A reconnect may use an existing trusted key but must never raise an unsolicited TV prompt. */
    public synchronized void connect(String ipv4, int port, Runnable awaitingApproval,
                                     boolean allowNewApproval) throws IOException {
        boolean approved = false;
        boolean prompted = false;
        try {
            socket.connect(new InetSocketAddress(ipv4, port), 8_000);
            socket.setTcpNoDelay(true);
            socket.setKeepAlive(true);
            socket.setSoTimeout(12_000);
            in = new DataInputStream(socket.getInputStream());
            out = socket.getOutputStream();
            send(CNXN, VERSION, MAX_PACKET, terminated("host::features=shell_v2"));

            boolean signed = false;
            while (true) {
                Packet packet = receive();
                if (packet.type == STLS) {
                    throw new IOException("This port requires wireless pairing. Use the TV's classic TCP ADB port.");
                }
                if (packet.type == CNXN) {
                    if (packet.first < 0x01000000 || packet.second < 4096) {
                        throw new IOException("Unsupported ADB protocol on this port.");
                    }
                    checksums = packet.first < VERSION;
                    payloadLimit = Math.min(packet.second, MAX_PACKET);
                    String banner = new String(packet.data, StandardCharsets.UTF_8).replace("\0", "");
                    for (String property : banner.split(";")) {
                        int start = property.indexOf("features=");
                        if (start < 0 || (start != 0 && !property.substring(0, start).endsWith("::"))) continue;
                        for (String feature : property.substring(start + 9).split(","))
                            if (feature.equals("shell_v2")) shellV2 = true;
                    }
                    approved = true;
                    return;
                }
                if (packet.type != AUTH || packet.first != TOKEN || packet.data.length != 20) {
                    throw new IOException("Unexpected ADB handshake. Check the TV's debugging port.");
                }
                if (!signed) {
                    send(AUTH, SIGNATURE, 0, AdbAuth.sign(keys, packet.data));
                    signed = true;
                } else if (!prompted) {
                    if (!allowNewApproval)
                        throw new IOException("TV needs debugging approval. Disconnect and connect again.");
                    send(AUTH, PUBLIC_KEY, 0, AdbAuth.publicKey(keys));
                    socket.setSoTimeout(90_000);
                    prompted = true;
                    awaitingApproval.run();
                } else {
                    throw new IOException("The TV did not authorize this phone.");
                }
            }
        } catch (GeneralSecurityException e) {
            throw new IOException("Could not use the phone's ADB key.", e);
        } catch (SocketTimeoutException e) {
            throw new IOException(prompted ? "Approval timed out. Accept the debugging prompt on the TV."
                    : "TV did not respond. Check Wi-Fi, IP address and ADB port.", e);
        } finally {
            if (!approved) close();
        }
    }

    /** Returns the merged output of the TV's shell. Callers check Package Manager's result. */
    public synchronized String shell(String command) throws IOException {
        return shell(command, 120_000);
    }

    /** A short read-only shell request detects half-open TCP sockets. */
    public synchronized boolean ping() throws IOException {
        if (socket.isClosed()) return false;
        return "TV_RELAY_OK".equals(shell("echo TV_RELAY_OK", 4_000).trim());
    }

    public synchronized String shell(String command, int timeoutMs) throws IOException {
        socket.setSoTimeout(timeoutMs);
        try (Stream stream = new Stream("shell:" + command)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            while (true) {
                Packet packet = stream.next();
                if (packet.type == CLSE) return new String(output.toByteArray(), StandardCharsets.UTF_8);
                if (packet.type != WRTE || output.size() + packet.data.length > MAX_PACKET) {
                    throw new IOException("Unexpected or oversized ADB shell response.");
                }
                output.write(packet.data);
            }
        }
    }

    /** Legacy shell streaming, for devices without shell_v2. */
    public synchronized void shellStreaming(String command, Consumer<String> onOutput) throws IOException {
        socket.setSoTimeout(120_000);
        try (Stream stream = new Stream("shell:" + command)) {
            readText(streamInput(stream, null), onOutput);
        } catch (IOException | RuntimeException failure) {
            close(); // never replay a partially executed command
            throw failure;
        }
    }

    /** Modern devices return the actual process exit byte. Legacy devices return null. */
    public synchronized Integer shellCommand(String command, Consumer<String> onOutput) throws IOException {
        if (!shellV2) {
            shellStreaming(command, onOutput);
            return null;
        }
        socket.setSoTimeout(120_000);
        try (Stream stream = new Stream("shell,v2,raw:" + command)) {
            // A one-shot command has no stdin. ADB shell protocol packet 4 closes stdin.
            send(WRTE, stream.local, stream.remote, new byte[]{4, 0, 0, 0, 0});
            DataInputStream data = new DataInputStream(streamInput(stream, () -> {}));
            Utf8Chunks stdout = new Utf8Chunks(onOutput), stderr = new Utf8Chunks(onOutput);
            Integer exit = null;
            int id;
            while ((id = data.read()) != -1) {
                int size = Integer.reverseBytes(data.readInt());
                if (size < 0 || size > MAX_PACKET) throw new IOException("Invalid shell protocol frame.");
                byte[] payload = new byte[size];
                data.readFully(payload);
                if (exit != null) throw new IOException("Unexpected data after shell exit.");
                if (id == 1) stdout.accept(payload, false);
                else if (id == 2) stderr.accept(payload, false);
                else if (id == 3 && size == 1) exit = payload[0] & 255;
                else throw new IOException("Invalid shell protocol channel.");
            }
            stdout.accept(EMPTY, true);
            stderr.accept(EMPTY, true);
            if (exit == null) throw new IOException("TV closed command before reporting its exit status.");
            return exit;
        } catch (IOException | RuntimeException failure) {
            close();
            throw failure;
        }
    }

    /** Bounded queue owned by exactly one interactive session. The UI never writes sockets. */
    public static final class ShellInput {
        private final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(12);
        private final AtomicBoolean open = new AtomicBoolean();
        public boolean ready() { return open.get(); }
        public boolean offer(String value) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            return bytes.length > 0 && bytes.length <= 3501 && open.get() && queue.offer(bytes);
        }
    }

    /**
     * Legacy shell: with no command, adbd starts a persistent PTY shell. One
     * reader owns packet receipt, while the writer waits for each ADB OKAY.
     */
    public synchronized void interactiveShell(ShellInput input, Consumer<String> output,
                                               Runnable ready) throws IOException {
        socket.setSoTimeout(0); // idle at a prompt is normal, socket close cancels
        try (Stream stream = new Stream("shell:")) {
            Semaphore ack = new Semaphore(1);
            AtomicBoolean waiting = new AtomicBoolean(false);
            input.open.set(true);
            Thread writer = new Thread(() -> {
                try {
                    while (!Thread.currentThread().isInterrupted()) {
                        byte[] bytes = input.queue.take();
                        if (!ack.tryAcquire(15, TimeUnit.SECONDS))
                            throw new IOException("TV did not acknowledge shell input.");
                        if (!input.open.get()) return;
                        waiting.set(true);
                        send(WRTE, stream.local, stream.remote, bytes);
                    }
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                } catch (IOException failure) {
                    close(); // unblock the reader; the session is not replayed
                }
            }, "TV shell input");
            writer.start();
            try {
                ready.run();
                readText(streamInput(stream, () -> {
                    if (waiting.compareAndSet(true, false)) ack.release();
                }), output);
            } finally {
                input.open.set(false);
                input.queue.clear();
                writer.interrupt();
                try {
                    writer.join(1000);
                    if (writer.isAlive()) {
                        close(); // don't reuse a transport with a blocked writer
                        writer.join(1000);
                    }
                } catch (InterruptedException failure) {
                    close();
                    Thread.currentThread().interrupt();
                    throw new IOException("Shell interrupted.", failure);
                }
            }
        } catch (IOException | RuntimeException failure) {
            close();
            throw failure;
        }
    }

    private void readText(InputStream source, Consumer<String> output) throws IOException {
        try (Reader reader = new InputStreamReader(source, StandardCharsets.UTF_8)) {
            char[] chars = new char[4096];
            int count;
            while ((count = reader.read(chars)) != -1) output.accept(new String(chars, 0, count));
        }
    }

    private InputStream streamInput(Stream stream, Runnable onAck) {
        return new InputStream() {
            private byte[] data = EMPTY;
            private int offset;
            private boolean ended;

            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) == -1 ? -1 : one[0] & 255;
            }

            @Override public int read(byte[] bytes, int start, int length) throws IOException {
                if (length == 0) return 0;
                while (!ended && offset == data.length) {
                    Packet packet = stream.next();
                    if (packet.type == CLSE) ended = true;
                    else if (packet.type == WRTE) {
                        data = packet.data;
                        offset = 0;
                    } else if (packet.type == OKAY && onAck != null) onAck.run();
                    else throw new IOException("Unexpected ADB shell response.");
                }
                if (ended) return -1;
                int count = Math.min(length, data.length - offset);
                System.arraycopy(data, offset, bytes, start, count);
                offset += count;
                return count;
            }
            @Override public int available() { return data.length - offset; }
        };
    }

    /** Preserve incomplete UTF-8 sequences across shell-v2 frames on each channel. */
    private static final class Utf8Chunks {
        final CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE);
        final Consumer<String> output;
        byte[] tail = EMPTY;
        Utf8Chunks(Consumer<String> output) { this.output = output; }
        void accept(byte[] bytes, boolean end) {
            ByteBuffer input = ByteBuffer.allocate(tail.length + bytes.length);
            input.put(tail).put(bytes).flip();
            CharBuffer chars = CharBuffer.allocate(input.remaining() + 4);
            decoder.decode(input, chars, end);
            if (end) decoder.flush(chars);
            tail = new byte[input.remaining()];
            input.get(tail);
            chars.flip();
            if (chars.hasRemaining()) output.accept(chars.toString());
        }
    }

    /** Streams SYNC v1 data with backpressure. The caller retains ownership of source. */
    public synchronized void push(InputStream source, String remotePath, LongConsumer onTotalBytesSent)
            throws IOException {
        byte[] name = (remotePath + ",33188").getBytes(StandardCharsets.UTF_8); // regular file, 0644
        if (remotePath.indexOf('\0') >= 0 || name.length > 1024) {
            throw new IOException("Invalid or too long TV file path.");
        }
        socket.setSoTimeout(45_000);
        try (Stream stream = new Stream("sync:")) {
            byte[] request = buffer(8 + name.length).putInt(SEND).putInt(name.length).put(name).array();
            stream.writeSync(request, request.length);

            ByteBuffer chunk = buffer(Math.min(MAX_DATA + 8, payloadLimit));
            chunk.putInt(DATA);
            long total = 0;
            int count;
            while ((count = source.read(chunk.array(), 8, chunk.capacity() - 8)) != -1) {
                if (count == 0) throw new IOException("File provider stopped supplying data.");
                chunk.putInt(4, count);
                stream.writeSync(chunk.array(), count + 8);
                onTotalBytesSent.accept(total += count);
            }
            byte[] done = buffer(8).putInt(DONE).putInt((int) (System.currentTimeMillis() / 1000)).array();
            send(WRTE, stream.local, stream.remote, done);
            stream.checkSyncResult(stream.next());
        }
    }

    /** The legacy protocol uses separate local/remote IDs and one outstanding write per stream. */
    private final class Stream implements Closeable {
        final int local;
        final int remote;

        Stream(String service) throws IOException {
            byte[] request = terminated(service);
            if (payloadLimit == 0 || socket.isClosed()) throw new IOException("TV is disconnected.");
            if (request.length > payloadLimit) throw new IOException("ADB request is too long.");
            local = ++streamId;
            send(OPEN, local, 0, request);
            Packet result = receiveFor(local);
            if (result.type != OKAY || result.first == 0) throw new IOException("TV refused the ADB service.");
            remote = result.first;
        }

        Packet next() throws IOException {
            Packet packet = receiveFor(local);
            if (packet.first != remote && !(packet.type == CLSE && packet.first == 0)) {
                throw new IOException("Unexpected TV stream ID.");
            }
            if (packet.type == WRTE) send(OKAY, local, remote, EMPTY);
            return packet;
        }

        void writeSync(byte[] bytes, int count) throws IOException {
            send(WRTE, local, remote, bytes, count);
            Packet ack = next();
            if (ack.type == OKAY) return;
            // adbd can report a destination or disk error before the final DONE.
            checkSyncResult(ack);
            throw new IOException("TV finished the transfer early.");
        }

        void checkSyncResult(Packet packet) throws IOException {
            // The ADB write acknowledgement and the inner SYNC result may arrive in either order.
            // SYNC status header and message can also span multiple ADB packets.
            ByteBuffer status = buffer(MAX_DATA + 8);
            while (true) {
                if (packet.type == WRTE && packet.data.length <= status.remaining()) {
                    status.put(packet.data);
                    if (status.position() >= 8) {
                        int code = status.getInt(0);
                        int size = status.getInt(4);
                        if (code == OKAY && size == 0) return;
                        if (code != FAIL || size < 0 || size > MAX_DATA) {
                            throw new IOException("Malformed TV file transfer result.");
                        }
                        if (status.position() >= 8 + size) {
                            throw new IOException("TV file transfer failed: "
                                    + new String(status.array(), 8, size, StandardCharsets.UTF_8));
                        }
                    }
                } else if (packet.type != OKAY) {
                    throw new IOException("TV closed the transfer before confirming the file.");
                }
                packet = next();
            }
        }

        @Override public void close() throws IOException {
            if (!socket.isClosed()) send(CLSE, local, remote, EMPTY);
        }
    }

    private Packet receiveFor(int local) throws IOException {
        while (true) {
            Packet packet = receive();
            if (packet.second == local) return packet;
            // A final ACK or close for a recently closed stream can race with the next OPEN.
            if (packet.second <= 0 || packet.second >= local ||
                    (packet.type != CLSE && packet.type != OKAY && packet.type != WRTE)) {
                throw new IOException("Unexpected ADB stream response.");
            }
        }
    }

    private void send(int type, int first, int second, byte[] data) throws IOException {
        send(type, first, second, data, data.length);
    }

    private void send(int type, int first, int second, byte[] data, int count) throws IOException {
        synchronized (writeLock) {
            sendHeader.clear();
            sendHeader.putInt(type).putInt(first).putInt(second).putInt(count);
            sendHeader.putInt(checksums ? checksum(data, count) : 0).putInt(~type);
            try {
                out.write(sendHeader.array());
                if (count > 0) out.write(data, 0, count);
            } catch (IOException e) {
                close();
                throw e;
            }
        }
    }

    private Packet receive() throws IOException {
        try {
            in.readFully(receiveHeader.array());
            receiveHeader.rewind();
            int type = receiveHeader.getInt();
            int first = receiveHeader.getInt();
            int second = receiveHeader.getInt();
            int size = receiveHeader.getInt();
            int sum = receiveHeader.getInt();
            if (receiveHeader.getInt() != ~type || size < 0 || size > MAX_PACKET) {
                throw new IOException("Invalid ADB packet. Check the TV's debugging port.");
            }
            byte[] data = size == 0 ? EMPTY : new byte[size];
            in.readFully(data);
            // Before CNXN a modern daemon may already be sending checksum-free packets.
            if (checksums && (payloadLimit != 0 || sum != 0) && sum != checksum(data, size)) {
                throw new IOException("ADB packet checksum mismatch.");
            }
            return new Packet(type, first, second, data);
        } catch (EOFException e) {
            close();
            throw new IOException("TV disconnected.", e);
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    private static final class Packet {
        final int type, first, second;
        final byte[] data;

        Packet(int type, int first, int second, byte[] data) {
            this.type = type;
            this.first = first;
            this.second = second;
            this.data = data;
        }
    }

    private static ByteBuffer buffer(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static byte[] terminated(String value) throws IOException {
        if (value.indexOf('\0') >= 0) throw new IOException("Unexpected NUL in ADB request.");
        return (value + '\0').getBytes(StandardCharsets.UTF_8);
    }

    private static int checksum(byte[] bytes, int count) {
        int sum = 0;
        for (int i = 0; i < count; i++) sum += bytes[i] & 0xff;
        return sum;
    }

    private static int tag(String name) {
        return ByteBuffer.wrap(name.getBytes(StandardCharsets.US_ASCII)).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    public boolean isClosed() {
        return socket.isClosed();
    }

    @Override public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Best effort when the connection has already been lost.
        }
    }
}

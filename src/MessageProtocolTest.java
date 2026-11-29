//Tests message exchanges and concurrent sending between two peers.
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class MessageProtocolTest {

    private static final int MAX_PAYLOAD_LENGTH = 16388;
    private static final int TIMEOUT = 10;

    public static void main(String[] args) throws Exception {

        PeerLogger logger1 = new PeerLogger(9001);
        PeerLogger logger2 = new PeerLogger(9002);

        ExecutorService executor = Executors.newFixedThreadPool(4);

        try (ServerSocket server = new ServerSocket(0);
             Socket socket1 = new Socket("localhost", server.getLocalPort());
             Socket socket2 = server.accept()) {

            PeerConnection peer1 =
                    new PeerConnection(socket1, 9001, logger1);

            PeerConnection peer2 =
                    new PeerConnection(socket2, 9002, logger2);

            peer1.sendHandshake();
            peer2.sendHandshake();

            peer1.receiveHandshake();
            peer2.receiveHandshake();

            check(peer1.isHandshakeComplete(), "Peer 1 handshake");
            check(peer2.isHandshakeComplete(), "Peer 2 handshake");

            check(peer1.getRemotePeerId() == 9002, "Peer 1 remote ID");
            check(peer2.getRemotePeerId() == 9001, "Peer 2 remote ID");

            BlockingQueue<Message> receivedByPeer1 =
                    new LinkedBlockingQueue<>();

            BlockingQueue<Message> receivedByPeer2 =
                    new LinkedBlockingQueue<>();

            CountDownLatch disconnected = new CountDownLatch(2);

            peer1.startReceiving(
                    MAX_PAYLOAD_LENGTH,
                    receivedByPeer1::add,
                    disconnected::countDown);

            peer2.startReceiving(
                    MAX_PAYLOAD_LENGTH,
                    receivedByPeer2::add,
                    disconnected::countDown);

            Message[] messages = {
                    new Message(Message.Type.CHOKE, new byte[0]),
                    new Message(Message.Type.UNCHOKE, new byte[0]),
                    new Message(Message.Type.INTERESTED, new byte[0]),
                    new Message(Message.Type.NOT_INTERESTED, new byte[0]),
                    new Message(Message.Type.HAVE, intPayload(5)),
                    new Message(Message.Type.BITFIELD,
                            new byte[]{(byte) 0xA0}),
                    new Message(Message.Type.REQUEST, intPayload(5)),
                    new Message(Message.Type.PIECE,
                            ByteBuffer.allocate(8)
                                    .putInt(5)
                                    .put(new byte[]{10, 20, 30, 40})
                                    .array())
            };

            for (Message message : messages) {
                peer1.sendMessage(message);

                Message received = receivedByPeer2.poll(
                        TIMEOUT, TimeUnit.SECONDS);

                verifyMessage(message, received);

                System.out.println("PASS: " + message.getType());
            }

            for (Message message : messages) {
                peer2.sendMessage(message);

                Message received = receivedByPeer1.poll(
                        TIMEOUT, TimeUnit.SECONDS);

                verifyMessage(message, received);
            }

            System.out.println("PASS: Bidirectional communication");

            int messagesPerThread = 100;
            AtomicInteger nextIndex = new AtomicInteger(0);

            Future<?>[] tasks = new Future<?>[4];

            for (int i = 0; i < tasks.length; i++) {
                tasks[i] = executor.submit(() -> {
                    for (int j = 0; j < messagesPerThread; j++) {
                        int index = nextIndex.getAndIncrement();

                        peer1.sendMessage(new Message(
                                Message.Type.HAVE,
                                intPayload(index)));
                    }
                    return null;
                });
            }

            for (Future<?> task : tasks) {
                task.get(TIMEOUT, TimeUnit.SECONDS);
            }

            int totalMessages = tasks.length * messagesPerThread;
            boolean[] receivedIndexes = new boolean[totalMessages];

            for (int i = 0; i < totalMessages; i++) {

                Message received = receivedByPeer2.poll(
                        TIMEOUT, TimeUnit.SECONDS);

                check(received != null, "Concurrent message received");

                check(received.getType() == Message.Type.HAVE,
                        "Concurrent message type");

                byte[] payload = received.getPayload();

                check(payload.length == 4, "Concurrent payload length");

                int index = ByteBuffer.wrap(payload).getInt();

                check(index >= 0 && index < totalMessages,
                        "Valid concurrent message index");

                check(!receivedIndexes[index],
                        "No duplicate concurrent messages");

                receivedIndexes[index] = true;
            }

            check(receivedByPeer2.isEmpty(), "No extra messages");

            System.out.println("PASS: Concurrent sending of "
                    + totalMessages + " messages");

            peer1.close();

            check(disconnected.await(TIMEOUT, TimeUnit.SECONDS),
                    "Disconnect handlers completed");

            check(peer1.isClosed() && peer2.isClosed(),
                    "Connections closed");

            System.out.println("PASS: Connection shutdown");
            System.out.println();
            System.out.println("ALL MESSAGE PROTOCOL TESTS PASSED");

        } finally {
            executor.shutdownNow();
            logger1.close();
            logger2.close();
        }
    }

    private static byte[] intPayload(int value) {
        return ByteBuffer.allocate(4).putInt(value).array();
    }

    private static void verifyMessage(Message expected, Message actual) {
        check(actual != null, "Message received");

        check(expected.getType() == actual.getType(),
                "Matching message type");

        check(Arrays.equals(expected.getPayload(), actual.getPayload()),
                "Matching message payload");
    }

    private static void check(boolean condition, String description) {
        if (!condition) {
            throw new AssertionError("FAILED: " + description);
        }
    }
}
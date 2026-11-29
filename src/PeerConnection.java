//Handles communication with another peer through a TCP connection.
import java.io.*;
import java.net.*;
import java.util.function.Consumer;

public class PeerConnection {
    private final Socket socket;
    private final DataInputStream input;
    private final DataOutputStream output;
    private final int currentPeerId;
    private final PeerLogger logger;
    private volatile int remotePeerId;

    private final Object sendLock = new Object();
    private volatile boolean handshakeSent;
    private volatile boolean handshakeReceived;
    private boolean receiverStarted;

    public PeerConnection(Socket socket, int currentPeerId, PeerLogger logger) throws IOException {
        this.socket = socket;
        this.currentPeerId = currentPeerId;
        this.remotePeerId = -1;
        this.input = new DataInputStream(socket.getInputStream());
        this.output = new DataOutputStream(socket.getOutputStream());
        this.logger = logger;
    }

    public void sendHandshake() throws IOException {
        synchronized (sendLock) {
            if (handshakeSent) {
                throw new IOException("Handshake already sent");
            }

            output.writeBytes("P2PFILESHARINGPROJ");

            for (int i = 0; i < 10; i++) {
                output.writeByte(0);
            }

            output.writeInt(currentPeerId);
            output.flush();
            handshakeSent = true;
            logger.logHandshakeSent();
        }
    }

    public void receiveHandshake() throws IOException {
        if (handshakeReceived) {
            throw new IOException("Handshake already received");
        }

        byte[] header = new byte[18];
        input.readFully(header);

        String receivedHeader = new String(
                header, java.nio.charset.StandardCharsets.US_ASCII);

        if (!receivedHeader.equals("P2PFILESHARINGPROJ")) {
            throw new IOException("Invalid handshake header");
        }

        for (int i = 0; i < 10; i++) {
            if (input.readUnsignedByte() != 0) {
                throw new IOException("Invalid handshake zero bits");
            }
        }

        remotePeerId = input.readInt();
        handshakeReceived = true;
        logger.logHandshakeReceived(remotePeerId);
    }

    public boolean isHandshakeComplete() {
        return handshakeSent && handshakeReceived;
    }

    public int getRemotePeerId() {
        return remotePeerId;
    }

    public boolean isClosed() {
        return socket.isClosed();
    }

    public void sendMessage(Message message) throws IOException {
        if (message == null) {
            throw new IllegalArgumentException("Message cannot be null");
        }

        synchronized (sendLock) {
            if (!isHandshakeComplete() || isClosed()) {
                throw new IOException("Connection is not ready");
            }

            try {
                message.writeTo(output);
            } catch (IOException e) {
                close();
                throw e;
            }
        }
    }

    public synchronized void startReceiving(
            int maxPayloadLength,
            Consumer<Message> messageHandler,
            Runnable disconnectHandler) throws IOException {

        if (maxPayloadLength < 0 || messageHandler == null
                || disconnectHandler == null) {
            throw new IllegalArgumentException("Invalid receiver settings");
        }

        if (!isHandshakeComplete() || isClosed()) {
            throw new IOException("Connection is not ready");
        }

        if (receiverStarted) {
            throw new IOException("Message receiver already started");
        }

        receiverStarted = true;

        Thread receiverThread = new Thread(() -> {
            try {
                while (!isClosed()) {
                    Message message = Message.readFrom(
                            input, maxPayloadLength);

                    messageHandler.accept(message);
                }
            } catch (EOFException e) {
                System.out.println("Peer " + remotePeerId
                        + " disconnected");
            } catch (IOException | RuntimeException e) {
                if (!isClosed()) {
                    System.err.println("Message receiving error from peer "
                            + remotePeerId + ": " + e.getMessage());
                }
            } finally {
                close();
                disconnectHandler.run();
            }
        }, "MessageReceiver-" + currentPeerId + "-" + remotePeerId);

        receiverThread.start();
    }

    public void close() {
        try {
            socket.close();
        } catch (IOException e) {
            System.err.println("Error closing connection: " + e.getMessage());
        }
    }
}
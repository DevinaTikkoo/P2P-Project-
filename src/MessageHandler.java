//Handles incoming protocol messages and coordinates file piece transfers.
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

public class MessageHandler {

    private final PieceManager pieceManager;
    private final ConnectionManager connectionManager;
    private final PeerLogger logger;
    private final int currentPeerId;

    private final Set<Integer> connectedPeers = new HashSet<>();
    private final Set<Integer> interestedPeers = new HashSet<>();
    private final Set<Integer> unchokedByPeers = new HashSet<>();
    private final Set<Integer> unchokedPeers = new HashSet<>();
    private final Set<Integer> locallyInterestedPeers = new HashSet<>();
    private final Map<Integer, Long> downloadedBytes = new HashMap<>();
    private final Set<Integer> completedPeers = new HashSet<>();

    public MessageHandler(int currentPeerId,
                          PieceManager pieceManager,
                          ConnectionManager connectionManager,
                          PeerLogger logger) {

        this.currentPeerId = currentPeerId;
        this.pieceManager = pieceManager;
        this.connectionManager = connectionManager;
        this.logger = logger;
    }

    public synchronized void onPeerConnected(int peerId)
            throws IOException {

        connectedPeers.add(peerId);

        if (pieceManager.getDownloadedPieceCount() > 0) {
            connectionManager.sendMessage(
                    peerId,
                    new Message(Message.Type.BITFIELD,
                            pieceManager.getLocalBitfield())
            );
        }
    }

    public synchronized void handleMessage(int peerId, Message message)
            throws IOException {

        byte[] payload = message.getPayload();

        switch (message.getType()) {

            case CHOKE:
                unchokedByPeers.remove(peerId);
                pieceManager.cancelPeerRequests(peerId);

                logger.log("Peer " + currentPeerId
                        + " is choked by " + peerId + ".");

                requestAvailablePieces();
                break;

            case UNCHOKE:
                unchokedByPeers.add(peerId);

                logger.log("Peer " + currentPeerId
                        + " is unchoked by " + peerId + ".");

                requestNextPiece(peerId);
                break;

            case INTERESTED:
                interestedPeers.add(peerId);

                logger.log("Peer " + currentPeerId
                        + " received the 'interested' message from "
                        + peerId + ".");
                break;

            case NOT_INTERESTED:
                interestedPeers.remove(peerId);

                logger.log("Peer " + currentPeerId
                        + " received the 'not interested' message from "
                        + peerId + ".");
                break;

            case HAVE:
                int pieceIndex = ByteBuffer.wrap(payload).getInt();

                pieceManager.updatePeerPiece(peerId, pieceIndex);
                if (pieceManager.peerHasCompleteFile(peerId)) {
                    completedPeers.add(peerId);
                }
                logger.log("Peer " + currentPeerId
                        + " received the 'have' message from "
                        + peerId + " for the piece "
                        + pieceIndex + ".");

                updateInterest(peerId);
                requestNextPiece(peerId);
                break;

            case BITFIELD:
                pieceManager.updatePeerBitfield(peerId, payload);
                if (pieceManager.peerHasCompleteFile(peerId)) {
                    completedPeers.add(peerId);
                }
                updateInterest(peerId);
                requestNextPiece(peerId);
                break;

            case REQUEST:
                handleRequest(peerId, payload);
                break;

            case PIECE:
                handlePiece(peerId, payload);
                break;
        }
    }

    private void updateInterest(int peerId) throws IOException {

        boolean interested = pieceManager.isInterested(peerId);
        boolean previouslyInterested =
                locallyInterestedPeers.contains(peerId);

        if (interested && !previouslyInterested) {

            connectionManager.sendMessage(
                    peerId,
                    new Message(Message.Type.INTERESTED, new byte[0])
            );

            locallyInterestedPeers.add(peerId);

        } else if (!interested && previouslyInterested) {

            connectionManager.sendMessage(
                    peerId,
                    new Message(Message.Type.NOT_INTERESTED, new byte[0])
            );

            locallyInterestedPeers.remove(peerId);
        }
    }

    private void requestNextPiece(int peerId) throws IOException {

        if (!unchokedByPeers.contains(peerId)
                || !pieceManager.isInterested(peerId)) {
            return;
        }

        int pieceIndex = pieceManager.selectPiece(peerId);

        if (pieceIndex == -1) {
            return;
        }

        byte[] payload = ByteBuffer.allocate(4)
                .putInt(pieceIndex)
                .array();

        try {
            connectionManager.sendMessage(
                    peerId,
                    new Message(Message.Type.REQUEST, payload)
            );
        } catch (IOException e) {
            pieceManager.cancelRequest(pieceIndex, peerId);
            throw e;
        }
    }

    private void requestAvailablePieces() {

        for (int peerId : new HashSet<>(unchokedByPeers)) {
            try {
                requestNextPiece(peerId);
            } catch (IOException e) {
                logger.log("Request error for peer "
                        + peerId + ": " + e.getMessage());
            }
        }
    }

    private void handleRequest(int peerId, byte[] payload)
            throws IOException {

        int pieceIndex = ByteBuffer.wrap(payload).getInt();

        if (!unchokedPeers.contains(peerId)) {
            return;
        }

        if (!pieceManager.hasPiece(pieceIndex)) {
            return;
        }

        byte[] pieceData = pieceManager.getPiece(pieceIndex);

        byte[] response = ByteBuffer.allocate(4 + pieceData.length)
                .putInt(pieceIndex)
                .put(pieceData)
                .array();

        connectionManager.sendMessage(
                peerId,
                new Message(Message.Type.PIECE, response)
        );
    }

    private void handlePiece(int peerId, byte[] payload)
            throws IOException {

        int pieceIndex = ByteBuffer.wrap(payload).getInt();

        byte[] pieceData = Arrays.copyOfRange(
                payload, 4, payload.length);

        boolean received = pieceManager.receivePiece(
                peerId, pieceIndex, pieceData);

        if (!received) {
            requestNextPiece(peerId);
            return;
        }
        downloadedBytes.merge(peerId, (long) pieceData.length, Long::sum);
        logger.log("Peer " + currentPeerId
                + " has downloaded the piece " + pieceIndex
                + " from " + peerId
                + ". Now the number of pieces it has is "
                + pieceManager.getDownloadedPieceCount() + ".");

        broadcastHave(pieceIndex);

        for (int connectedPeerId : new HashSet<>(connectedPeers)) {
            try {
                updateInterest(connectedPeerId);
            } catch (IOException e) {
                logger.log("Interest update error for peer "
                        + connectedPeerId + ": " + e.getMessage());
            }
        }

        if (pieceManager.hasCompleteFile()) {

            logger.log("Peer " + currentPeerId
                    + " has downloaded the complete file.");

        } else {
            requestAvailablePieces();
        }
    }

    private void broadcastHave(int pieceIndex) {

        byte[] payload = ByteBuffer.allocate(4)
                .putInt(pieceIndex)
                .array();

        Message message = new Message(Message.Type.HAVE, payload);

        for (int peerId : new HashSet<>(connectedPeers)) {
            try {
                connectionManager.sendMessage(peerId, message);
            } catch (IOException e) {
                logger.log("HAVE message error for peer "
                        + peerId + ": " + e.getMessage());
            }
        }
    }

    public synchronized void chokePeer(int peerId)
            throws IOException {

        if (unchokedPeers.contains(peerId)) {

            connectionManager.sendMessage(
                    peerId,
                    new Message(Message.Type.CHOKE, new byte[0])
            );

            unchokedPeers.remove(peerId);
        }
    }

    public synchronized void unchokePeer(int peerId)
            throws IOException {

        if (connectedPeers.contains(peerId)
                && !unchokedPeers.contains(peerId)) {

            connectionManager.sendMessage(
                    peerId,
                    new Message(Message.Type.UNCHOKE, new byte[0])
            );

            unchokedPeers.add(peerId);
        }
    }

    public synchronized Set<Integer> getInterestedPeers() {
        return new HashSet<>(interestedPeers);
    }

    public synchronized Set<Integer> getUnchokedPeers() {
        return new HashSet<>(unchokedPeers);
    }

    public synchronized Set<Integer> getConnectedPeers() {
        return new HashSet<>(connectedPeers);
    }

    public synchronized void onPeerDisconnected(int peerId) {

        connectedPeers.remove(peerId);
        interestedPeers.remove(peerId);
        unchokedByPeers.remove(peerId);
        unchokedPeers.remove(peerId);
        locallyInterestedPeers.remove(peerId);

        pieceManager.removePeer(peerId);

        requestAvailablePieces();
    }
    public synchronized Map<Integer, Long> getAndResetDownloadBytes() {
        Map<Integer, Long> snapshot = new HashMap<>(downloadedBytes);
        downloadedBytes.clear();
        return snapshot;
    }
    public synchronized boolean allPeersHaveCompleteFile(List<PeerInfo> allPeers) {
        if (!pieceManager.hasCompleteFile()) {
            return false;
        }

        for (PeerInfo peer : allPeers) {
            if (peer.getPeerId() != currentPeerId
                    && !peer.hasFile()
                    && !completedPeers.contains(peer.getPeerId())) {
                return false;
            }
        }

        return true;
    }
}
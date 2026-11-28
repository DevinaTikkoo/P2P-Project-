// Manages piece selection, requests, downloads, and ownership.

import java.io.IOException;
import java.util.*;

public class PieceManager {

    private final CommonConfig config;
    private final FileManager fileManager;
    private final Bitfield localBitfield;

    private final Map<Integer, Bitfield> peerBitfields;
    private final Map<Integer, Integer> pendingRequests;
    private final Random random;

    public PieceManager(CommonConfig config, int peerId, boolean hasFile)
            throws IOException {

        this.config = config;
        this.fileManager = new FileManager(config, peerId);
        this.localBitfield = new Bitfield(config.getNumberOfPieces(), hasFile);

        this.peerBitfields = new HashMap<>();
        this.pendingRequests = new HashMap<>();
        this.random = new Random();

        fileManager.initializeStorage(hasFile);
    }

    public synchronized void updatePeerBitfield(int peerId, byte[] data) {
        Bitfield bitfield = Bitfield.fromByteArray(
                data, config.getNumberOfPieces());

        peerBitfields.put(peerId, bitfield);
    }

    public synchronized void updatePeerPiece(int peerId, int pieceIndex) {
        Bitfield bitfield = peerBitfields.get(peerId);

        if (bitfield == null) {
            bitfield = new Bitfield(config.getNumberOfPieces(), false);
            peerBitfields.put(peerId, bitfield);
        }

        bitfield.setPiece(pieceIndex);
    }

    public synchronized boolean isInterested(int peerId) {
        Bitfield remoteBitfield = peerBitfields.get(peerId);

        if (remoteBitfield == null) {
            return false;
        }

        for (int i = 0; i < config.getNumberOfPieces(); i++) {
            if (!localBitfield.hasPiece(i) && remoteBitfield.hasPiece(i)) {
                return true;
            }
        }

        return false;
    }

    public synchronized int selectPiece(int peerId) {
        Bitfield remoteBitfield = peerBitfields.get(peerId);

        if (remoteBitfield == null || pendingRequests.containsValue(peerId)) {
            return -1;
        }

        List<Integer> availablePieces = new ArrayList<>();

        for (int i = 0; i < config.getNumberOfPieces(); i++) {
            if (!localBitfield.hasPiece(i)
                    && remoteBitfield.hasPiece(i)
                    && !pendingRequests.containsKey(i)) {

                availablePieces.add(i);
            }
        }

        if (availablePieces.isEmpty()) {
            return -1;
        }

        int selectedPiece = availablePieces.get(
                random.nextInt(availablePieces.size()));

        pendingRequests.put(selectedPiece, peerId);

        return selectedPiece;
    }

    public synchronized boolean receivePiece(
            int peerId, int pieceIndex, byte[] data) throws IOException {

        if (localBitfield.hasPiece(pieceIndex)) {
            return false;
        }

        Integer requestedPeer = pendingRequests.get(pieceIndex);

        if (requestedPeer == null || requestedPeer != peerId) {
            return false;
        }

        if (data == null || data.length != config.getPieceLength(pieceIndex)) {
            pendingRequests.remove(pieceIndex);
            throw new IOException("Invalid piece length.");
        }

        try {
            fileManager.writePiece(pieceIndex, data);
            localBitfield.setPiece(pieceIndex);
            return true;
        } finally {
            pendingRequests.remove(pieceIndex);
        }
    }

    public synchronized byte[] getPiece(int pieceIndex) throws IOException {
        if (!localBitfield.hasPiece(pieceIndex)) {
            throw new IOException("Requested piece is not available.");
        }

        return fileManager.readPiece(pieceIndex);
    }

    public synchronized void cancelRequest(int pieceIndex, int peerId) {
        pendingRequests.remove(pieceIndex, peerId);
    }

    public synchronized void cancelPeerRequests(int peerId) {
        pendingRequests.entrySet().removeIf(
                entry -> entry.getValue() == peerId);
    }

    public synchronized void removePeer(int peerId) {
        cancelPeerRequests(peerId);
        peerBitfields.remove(peerId);
    }

    public synchronized boolean hasPiece(int pieceIndex) {
        return localBitfield.hasPiece(pieceIndex);
    }

    public synchronized boolean peerHasCompleteFile(int peerId) {
        Bitfield bitfield = peerBitfields.get(peerId);

        if (bitfield == null) {
            return false;
        }

        for (int i = 0; i < config.getNumberOfPieces(); i++) {
            if (!bitfield.hasPiece(i)) {
                return false;
            }
        }

        return true;
    }

    public synchronized int getDownloadedPieceCount() {
        int count = 0;

        for (int i = 0; i < config.getNumberOfPieces(); i++) {
            if (localBitfield.hasPiece(i)) {
                count++;
            }
        }

        return count;
    }

    public synchronized boolean hasCompleteFile() {
        return getDownloadedPieceCount() == config.getNumberOfPieces();
    }

    public synchronized double getDownloadProgress() {
        return (100.0 * getDownloadedPieceCount())
                / config.getNumberOfPieces();
    }

    public synchronized byte[] getLocalBitfield() {
        return localBitfield.toByteArray();
    }

    public int getNumberOfPieces() {
        return config.getNumberOfPieces();
    }

    public synchronized int getPendingRequestCount() {
        return pendingRequests.size();
    }
}
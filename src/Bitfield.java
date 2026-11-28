// Tracks the file pieces owned by each peer.
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class Bitfield {

    private final boolean[] pieces;

    public Bitfield(int numberOfPieces, boolean hasFile) {
        if (numberOfPieces <= 0) {
            throw new IllegalArgumentException("Invalid number of pieces.");
        }

        pieces = new boolean[numberOfPieces];

        for (int i = 0; i < pieces.length; i++) {
            pieces[i] = hasFile;
        }
    }

    public synchronized boolean hasPiece(int pieceIndex) {
        validateIndex(pieceIndex);
        return pieces[pieceIndex];
    }

    public synchronized void setPiece(int pieceIndex) {
        validateIndex(pieceIndex);
        pieces[pieceIndex] = true;
    }

    public synchronized int getPieceCount() {
        int count = 0;

        for (boolean piece : pieces) {
            if (piece) {
                count++;
            }
        }

        return count;
    }

    public int getNumberOfPieces() {
        return pieces.length;
    }

    public synchronized boolean isComplete() {
        for (boolean piece : pieces) {
            if (!piece) {
                return false;
            }
        }

        return true;
    }

    private void validateIndex(int pieceIndex) {
        if (pieceIndex < 0 || pieceIndex >= pieces.length) {
            throw new IllegalArgumentException("Invalid piece index.");
        }
    }

    public synchronized byte[] toByteArray() {
        byte[] bitfield = new byte[(pieces.length + 7) / 8];

        for (int i = 0; i < pieces.length; i++) {
            if (pieces[i]) {
                int byteIndex = i / 8;
                int bitIndex = 7 - (i % 8);

                bitfield[byteIndex] |= (byte) (1 << bitIndex);
            }
        }

        return bitfield;
    }

    public static Bitfield fromByteArray(byte[] data, int numberOfPieces) {
        Bitfield bitfield = new Bitfield(numberOfPieces, false);

        int expectedLength = (numberOfPieces + 7) / 8;

        if (data == null || data.length != expectedLength) {
            throw new IllegalArgumentException("Invalid bitfield length.");
        }

        for (int i = 0; i < numberOfPieces; i++) {
            int byteIndex = i / 8;
            int bitIndex = 7 - (i % 8);

            if ((data[byteIndex] & (1 << bitIndex)) != 0) {
                bitfield.setPiece(i);
            }
        }

        int unusedBits = (8 - numberOfPieces % 8) % 8;

        if (unusedBits > 0) {
            int mask = (1 << unusedBits) - 1;

            if ((data[data.length - 1] & mask) != 0) {
                throw new IllegalArgumentException("Invalid bitfield padding.");
            }
        }

        return bitfield;
    }

    public List<Integer> getMissingPieces(Bitfield remoteBitfield) {
        if (remoteBitfield == null ||
                remoteBitfield.getNumberOfPieces() != pieces.length) {
            throw new IllegalArgumentException("Incompatible bitfield.");
        }

        byte[] remotePieces = remoteBitfield.toByteArray();
        List<Integer> missingPieces = new ArrayList<>();

        synchronized (this) {
            for (int i = 0; i < pieces.length; i++) {
                int byteIndex = i / 8;
                int bitIndex = 7 - (i % 8);

                boolean remoteHasPiece =
                        (remotePieces[byteIndex] & (1 << bitIndex)) != 0;

                if (!pieces[i] && remoteHasPiece) {
                    missingPieces.add(i);
                }
            }
        }

        return missingPieces;
    }

    public boolean isInterested(Bitfield remoteBitfield) {
        return !getMissingPieces(remoteBitfield).isEmpty();
    }

    public int selectRandomMissingPiece(Bitfield remoteBitfield) {
        List<Integer> missingPieces = getMissingPieces(remoteBitfield);

        if (missingPieces.isEmpty()) {
            return -1;
        }

        Random random = new Random();
        return missingPieces.get(random.nextInt(missingPieces.size()));
    }
}

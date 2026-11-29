// Manages file storage and individual file pieces for each peer.
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class FileManager {
    private final CommonConfig config;
    private final Path peerDirectory;
    private final Path filePath;
    public FileManager(CommonConfig config, int peerId) {
        this.config = config;
        this.peerDirectory = Paths.get(String.valueOf(peerId));
        this.filePath = peerDirectory.resolve(config.getFileName());
    }
    public void initializeStorage(boolean hasFile) throws IOException {
        Files.createDirectories(peerDirectory);
        if (hasFile) {
            if (!Files.isRegularFile(filePath)) {
                throw new IOException("Original file is missing: " + filePath);
            }

            if (Files.size(filePath) != config.getFileSize()) {
                throw new IOException("Incorrect original file size.");
            }
        } else {
            try (RandomAccessFile file = new RandomAccessFile(filePath.toFile(), "rw")) {
                file.setLength(config.getFileSize());
            }
        }
    }
    public synchronized byte[] readPiece(int pieceIndex) throws IOException {
        int pieceLength = config.getPieceLength(pieceIndex);
        long offset = (long) pieceIndex * config.getPieceSize();
        byte[] piece = new byte[pieceLength];
        try (RandomAccessFile file = new RandomAccessFile(filePath.toFile(), "r")) {
            file.seek(offset);
            file.readFully(piece);
        }
        return piece;
    }
    public synchronized void writePiece(int pieceIndex, byte[] piece) throws IOException {
        int expectedLength = config.getPieceLength(pieceIndex);
        if (piece == null || piece.length != expectedLength) {
            throw new IOException("Invalid piece length.");
        }
        long offset = (long) pieceIndex * config.getPieceSize();
        try (RandomAccessFile file = new RandomAccessFile(filePath.toFile(), "rw")) {
            file.seek(offset);
            file.write(piece);
        }
    }
    public Path getFilePath() {
        return filePath;
    }
    public Path getPeerDirectory() {
        return peerDirectory;
    }
    public boolean fileExists() {
        return Files.isRegularFile(filePath);
    }
    public long getFileSize() throws IOException {
        return Files.size(filePath);
    }
}
//Manages preferred neighbors and optimistic unchoking.
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

public class NeighborManager {

    private final CommonConfig config;
    private final PieceManager pieceManager;
    private final MessageHandler messageHandler;
    private final PeerLogger logger;
    private final int currentPeerId;

    private final Set<Integer> preferredNeighbors = new HashSet<>();
    private Integer optimisticNeighbor;

    private final Random random = new Random();

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor();

    private boolean running;

    public NeighborManager(int currentPeerId,
                           CommonConfig config,
                           PieceManager pieceManager,
                           MessageHandler messageHandler,
                           PeerLogger logger) {

        this.currentPeerId = currentPeerId;
        this.config = config;
        this.pieceManager = pieceManager;
        this.messageHandler = messageHandler;
        this.logger = logger;
    }

    public synchronized void start() {

        if (running || scheduler.isShutdown()) {
            return;
        }

        running = true;

        scheduler.scheduleAtFixedRate(
                this::runPreferredSelection,
                config.getUnchokingInterval(),
                config.getUnchokingInterval(),
                TimeUnit.SECONDS
        );

        scheduler.scheduleAtFixedRate(
                this::runOptimisticSelection,
                config.getOptimisticUnchokingInterval(),
                config.getOptimisticUnchokingInterval(),
                TimeUnit.SECONDS
        );
    }

    private void runPreferredSelection() {
        try {
            selectPreferredNeighbors();
        } catch (RuntimeException e) {
            logger.log("Preferred neighbor selection error: "
                    + e.getMessage());
        }
    }

    private void runOptimisticSelection() {
        try {
            selectOptimisticNeighbor();
        } catch (RuntimeException e) {
            logger.log("Optimistic neighbor selection error: "
                    + e.getMessage());
        }
    }

    private synchronized void selectPreferredNeighbors() {

        if (!running) {
            return;
        }

        synchronized (messageHandler) {

            Set<Integer> interestedPeers =
                    messageHandler.getInterestedPeers();

            interestedPeers.retainAll(
                    messageHandler.getConnectedPeers());

            Map<Integer, Long> downloadBytes =
                    messageHandler.getAndResetDownloadBytes();

            List<Integer> candidates =
                    new ArrayList<>(interestedPeers);

            Collections.shuffle(candidates, random);

            if (!pieceManager.hasCompleteFile()) {

                candidates.sort((first, second) ->
                        Long.compare(
                                downloadBytes.getOrDefault(second, 0L),
                                downloadBytes.getOrDefault(first, 0L)
                        ));
            }

            preferredNeighbors.clear();

            int count = Math.min(
                    config.getNumberOfPreferredNeighbors(),
                    candidates.size()
            );

            for (int i = 0; i < count; i++) {
                preferredNeighbors.add(candidates.get(i));
            }

            if (optimisticNeighbor != null
                    && (!interestedPeers.contains(optimisticNeighbor)
                    || preferredNeighbors.contains(optimisticNeighbor))) {

                optimisticNeighbor = null;
            }

            updateChokingStates();

            logPreferredNeighbors();
        }
    }

    private synchronized void selectOptimisticNeighbor() {

        if (!running) {
            return;
        }

        synchronized (messageHandler) {

            Set<Integer> candidates =
                    messageHandler.getInterestedPeers();

            candidates.retainAll(
                    messageHandler.getConnectedPeers());

            candidates.removeAll(
                    messageHandler.getUnchokedPeers());

            candidates.removeAll(preferredNeighbors);

            if (!candidates.isEmpty()) {

                List<Integer> availablePeers =
                        new ArrayList<>(candidates);

                optimisticNeighbor = availablePeers.get(
                        random.nextInt(availablePeers.size()));

            } else if (optimisticNeighbor != null
                    && (!messageHandler.getInterestedPeers()
                    .contains(optimisticNeighbor)
                    || !messageHandler.getConnectedPeers()
                    .contains(optimisticNeighbor)
                    || preferredNeighbors.contains(optimisticNeighbor))) {

                optimisticNeighbor = null;
            }

            updateChokingStates();

            if (optimisticNeighbor != null) {

                logger.log("Peer " + currentPeerId
                        + " has the optimistically unchoked neighbor "
                        + optimisticNeighbor + ".");
            }
        }
    }

    private void updateChokingStates() {

        Set<Integer> desiredNeighbors =
                new HashSet<>(preferredNeighbors);

        if (optimisticNeighbor != null) {
            desiredNeighbors.add(optimisticNeighbor);
        }

        Set<Integer> currentlyUnchoked =
                messageHandler.getUnchokedPeers();

        for (int peerId : currentlyUnchoked) {

            if (!desiredNeighbors.contains(peerId)) {

                try {
                    messageHandler.chokePeer(peerId);
                } catch (IOException e) {
                    logger.log("Choke error for peer "
                            + peerId + ": " + e.getMessage());
                }
            }
        }

        for (int peerId : desiredNeighbors) {

            if (!currentlyUnchoked.contains(peerId)) {

                try {
                    messageHandler.unchokePeer(peerId);
                } catch (IOException e) {
                    logger.log("Unchoke error for peer "
                            + peerId + ": " + e.getMessage());
                }
            }
        }
    }

    private void logPreferredNeighbors() {

        List<Integer> sortedNeighbors =
                new ArrayList<>(preferredNeighbors);

        Collections.sort(sortedNeighbors);

        StringJoiner neighbors = new StringJoiner(", ");

        for (int peerId : sortedNeighbors) {
            neighbors.add(String.valueOf(peerId));
        }

        logger.log("Peer " + currentPeerId
                + " has the preferred neighbors "
                + neighbors + ".");
    }

    public synchronized Set<Integer> getPreferredNeighbors() {
        return new HashSet<>(preferredNeighbors);
    }

    public synchronized Integer getOptimisticNeighbor() {
        return optimisticNeighbor;
    }

    public synchronized void stop() {

        running = false;
        scheduler.shutdownNow();

        preferredNeighbors.clear();
        optimisticNeighbor = null;
    }
}
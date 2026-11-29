// Starts a peer using the configuration files and command-line peer ID.
import java.io.IOException;
import java.util.List;

public class peerProcess {

    public static void main(String[] args) {

        if (args.length != 1) {
            System.err.println("Usage: java peerProcess <peerID>");
            return;
        }

        try {
            int peerId = Integer.parseInt(args[0]);

            CommonConfig commonConfig =
                    ConfigurationLoader.loadCommonConfig("Common.cfg");

            List<PeerInfo> allPeers =
                    ConfigurationLoader.loadPeers("PeerInfo.cfg");

            PeerInfo currentPeer =
                    ConfigurationLoader.findPeer(allPeers, peerId);

            PieceManager pieceManager =
                    new PieceManager(commonConfig, peerId, currentPeer.hasFile());

            PeerLogger logger = new PeerLogger(peerId);

            logger.logStartup(currentPeer.getPort());
            logger.logPeerCount(allPeers.size());
            logger.logPeerInfo(currentPeer);
            logger.logFileInfo(commonConfig);

            ConnectionManager connectionManager =
                    new ConnectionManager(currentPeer, allPeers, logger, commonConfig);

            MessageHandler messageHandler =
                    new MessageHandler(peerId, pieceManager, connectionManager, logger);

            connectionManager.setMessageHandler(messageHandler);

            NeighborManager neighborManager =
                    new NeighborManager(peerId, commonConfig, pieceManager,
                            messageHandler, logger);

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                neighborManager.stop();
                connectionManager.stop();
                logger.close();
            }));

            System.out.println("Starting peer " + peerId);

            try {
                connectionManager.start();
                neighborManager.start();

                while (!messageHandler.allPeersHaveCompleteFile(allPeers)) {
                    Thread.sleep(1000);
                }

                logger.log("All peers have downloaded the complete file.");

            } catch (IOException e) {
                System.err.println("Startup error: " + e.getMessage());

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();

            } finally {
                neighborManager.stop();
                connectionManager.stop();
                logger.close();
            }

        } catch (NumberFormatException e) {
            System.err.println("Peer ID must be an integer.");

        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());

        } catch (IOException e) {
            System.err.println("Initialization error: " + e.getMessage());
        }
    }
}

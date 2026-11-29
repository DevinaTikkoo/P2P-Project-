# P2P File Sharing Project

**Group 74**
**Group Members:** Devina Tikkoo, Priyanka Jain
**GitHub Repo:** [https://github.com/DevinaTikkoo/P2P-Project-](https://github.com/DevinaTikkoo/P2P-Project-)

## Overview

This is a peer-to-peer file-sharing program written in Java with a simplified BitTorrent-style protocol. Peers connect over TCP, exchange information about the pieces they have, and download missing pieces from one another. The program supports preferred-neighbor selection, optimistic unchoking, and separate activity logs for each peer.

## Implemented features

- Reads peer information from `PeerInfo.cfg` and file and timing settings from `Common.cfg`.
- Establishes TCP connections and validates 32-byte handshakes.
- Supports all eight protocol messages: choke, unchoke, interested, not interested, have, bitfield, request, and piece.
- Tracks piece availability, requests missing pieces, and writes the completed file.
- Periodically selects preferred neighbors and an optimistic unchoke neighbor.
- Logs connections, neighbor changes, messages, and piece downloads in `log_peer_<peerID>.log`.
- Checks whether all configured peers have the complete file before shutting down.

## Requirements

- Java JDK 17 or later (`java` and `javac` on PATH)
- A terminal for each peer process

All commands given should be from the **project root**, where `Common.cfg` and `PeerInfo.cfg` are located.

## Setup and running

### 1. Set up the configuration files

`Common.cfg` specifies the number of preferred neighbors, unchoking intervals, file name, file size, and piece size. `PeerInfo.cfg` lists each peer's ID, host, listening port, and initial file status (`1` for a peer that starts with the complete file, `0` otherwise).

For testing on one computer, use `localhost` with a different port for each peer. For multiple computers, update `PeerInfo.cfg` to use hostnames or IP addresses reachable from the other machines. Use the same configuration on every machine.

Place both `cfg` files into the project root.

### 2. Place the original file

Create a directory named for the peer that starts with the whole file, and put the file inside it. For example, if peer `1001` is the initial seed and `Common.cfg` specifies `FileName tree.jpg`:

```text
P2P-Project/
├── 1001/
│   └── tree.jpg
├── Common.cfg
├── PeerInfo.cfg
└── src/
```

In the case of the project config, extract the .cfg files and all peer directories (1001, 1002, etc.) into the project root. 

### 3. Compile

To compile, use the included script:

```sh
sh compile.sh
```

Or compile directly:

```sh
javac -d out src/*.java
```

### 4. Run the peers

Start the peers in the order given in `PeerInfo.cfg`, each in a separate terminal/on its assigned computer) with the below command

```sh
sh run.sh {peerID}
```

For example, in the terminal for peer 1, run

```sh
sh run.sh 1001
```

Replace `1001` with the ID of the peer being started in the later terminals. After completing the download, each peer writes the file to its own numbered directory. Logs are written to the project root as `log_peer_<peerID>.log`.

### 5. Verify the transfer

Check that each downloading peer has the file and compare the SHA-256 hashes with the seed's original file. On Windows PowerShell, for the six-peer `tree.jpg` test:

```powershell
1001..1006 | ForEach-Object {
    Get-FileHash "$_\tree.jpg" -Algorithm SHA256 |
        Select-Object @{Name='Peer';Expression={$_.Path -replace '.*\\(\d{4})\\.*','$1'}}, Hash
}
```

The hashes should match. For a clean repeat test, remove previously downloaded files from the non-seed peer directories before restarting the processes.

## Protocol test

After compilation, run:

```sh
java -cp out MessageProtocolTest
```

This checks the protocol messages, bidirectional communication, and concurrent messaging.

## Tests Performed

We tested six peers on one Windows computer, using one initial seed and five downloaders. Both of these transfers produced matching SHA-256 hashes for all six copies:

| Test file                                      |        File size |   Piece size | Peers |
| ---------------------------------------------- | ---------------: | -----------: | ----: |
| `transfer_test.bin` (generated test data)    | 20,971,717 bytes | 16,384 bytes |     6 |
| `tree.jpg` (course-provided large test file) | 24,301,474 bytes | 16,384 bytes |     6 |

To verify the hashes, we used the following command.

```powershell
1001..1006 | ForEach-Object {
    Get-FileHash "$_\tree.jpg" -Algorithm SHA256 |
        Select-Object @{Name='Peer';Expression={$_.Path -replace '.*\\(\d{4})\\.*','$1'}}, Hash
}
```

The logs also showed optimistic-neighbor selections and corresponding unchoke messages.

## Repository Structure

```text
P2P-Project/
├── src/
│   ├── Bitfield.java
│   ├── CommonConfig.java
│   ├── ConfigurationLoader.java
│   ├── ConnectionManager.java
│   ├── FileManager.java
│   ├── Listener.java
│   ├── Message.java
│   ├── MessageHandler.java
│   ├── MessageProtocolTest.java
│   ├── NeighborManager.java
│   ├── PeerConnection.java
│   ├── PeerInfo.java
│   ├── PeerLogger.java
│   ├── PieceManager.java
│   └── peerProcess.java
├── Common.cfg
├── PeerInfo.cfg
├── compile.sh
├── run.sh
├── README.md
└── .gitignore
```

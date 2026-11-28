//Handles the message format used after the handshake.
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

public class Message {
    public enum Type {
        CHOKE(0), UNCHOKE(1), INTERESTED(2), NOT_INTERESTED(3),
        HAVE(4), BITFIELD(5), REQUEST(6), PIECE(7);
        private final int value;
        Type(int value) {
            this.value = value;
        }
        public int getValue() {
            return value;
        }
        public static Type fromValue(int value) throws IOException {
            for (Type type : values()) {
                if (type.value == value) {
                    return type;
                }
            }
            throw new IOException("Invalid message type: " + value);
        }
    }
    private final Type type;
    private final byte[] payload;
    public Message(Type type, byte[] payload) {
        if (type == null || payload == null) {
            throw new IllegalArgumentException("Invalid message");
        }
        if (!validPayload(type, payload.length)) {
            throw new IllegalArgumentException("Invalid message payload");
        }
        this.type = type;
        this.payload = Arrays.copyOf(payload, payload.length);
    }
    public Type getType() {
        return type;
    }
    public byte[] getPayload() {
        return Arrays.copyOf(payload, payload.length);
    }
    private static boolean validPayload(Type type, int length) {
        switch (type) {
            case CHOKE:
            case UNCHOKE:
            case INTERESTED:
            case NOT_INTERESTED:
                return length == 0;
            case HAVE:
            case REQUEST:
                return length == 4;
            case PIECE:
                return length >= 4;
            case BITFIELD:
                return true;
            default:
                return false;
        }
    }
    public void writeTo(DataOutputStream output) throws IOException {
        output.writeInt(payload.length + 1);
        output.writeByte(type.getValue());
        output.write(payload);
        output.flush();
    }
    public static Message readFrom(DataInputStream input, int maxPayloadLength) throws IOException {
        int length = input.readInt();
        if (maxPayloadLength < 0 || length < 1 || (long) length > (long) maxPayloadLength + 1) {
            throw new IOException("Invalid message length: " + length);
        }
        Type type = Type.fromValue(input.readUnsignedByte());
        byte[] payload = new byte[length - 1];
        input.readFully(payload);
        if (!validPayload(type, payload.length)) {
            throw new IOException("Invalid message payload");
        }
        return new Message(type, payload);
    }
}
package io.github.cavenightingale.essentials.rcon;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

final class BetterRconProtocol {
	static final int SERVERDATA_RESPONSE_VALUE = 0;
	static final int SERVERDATA_EXECCOMMAND = 2;
	static final int SERVERDATA_AUTH_RESPONSE = 2;
	static final int SERVERDATA_AUTH = 3;
	static final int SERVERDATA_RETURN_VALUE = 3;
	static final int RETURN_VALUE_SIZE = Integer.BYTES + 1;
	static final int SERVERDATA_JSON_COMPONENT = 5;
	static final int AUTH_FAILURE_ID = -1;
	static final int MAX_PACKET_SIZE = 1 << 20;

	private static final int HEADER_SIZE = 2 * Integer.BYTES;
	private static final int TERMINATOR_SIZE = 2;

	record Packet(int id, int type, byte[] body) {
		String text() {
			return new String(this.body, StandardCharsets.UTF_8);
		}
	}

	static Packet read(DataInputStream input) throws IOException {
		int length = Integer.reverseBytes(input.readInt());
		if (length < HEADER_SIZE + TERMINATOR_SIZE || length > MAX_PACKET_SIZE) {
			throw new IOException("Invalid BetterRCON packet length: " + length);
		}
		int id = Integer.reverseBytes(input.readInt());
		int type = Integer.reverseBytes(input.readInt());
		byte[] body = new byte[length - HEADER_SIZE - TERMINATOR_SIZE];
		input.readFully(body);
		if (input.readUnsignedShort() != 0) {
			throw new IOException("Invalid BetterRCON packet terminator");
		}
		return new Packet(id, type, body);
	}

	static byte[] encode(int id, int type, String body) {
		return encode(id, type, body.getBytes(StandardCharsets.UTF_8));
	}

	static byte[] encode(int id, int type, byte[] body) {
		int length = HEADER_SIZE + body.length + TERMINATOR_SIZE;
		ByteBuffer buffer = ByteBuffer.allocate(Integer.BYTES + length).order(ByteOrder.LITTLE_ENDIAN);
		buffer.putInt(length);
		buffer.putInt(id);
		buffer.putInt(type);
		buffer.put(body);
		buffer.putShort((short) 0);
		return buffer.array();
	}

	private BetterRconProtocol() {
	}
}

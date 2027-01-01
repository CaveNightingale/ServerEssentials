package io.github.cavenightingale.essentials.rcon;

import java.util.List;
import java.util.regex.Pattern;

public record BetterRconPear(String host, int port, String password, List<Pattern> allow, InventoryRules inventory,
		String velocityName, String transferHost, int transferPort, String bedrockTransferHost, int bedrockTransferPort,
		boolean chat) {
	public BetterRconPear(String host, int port, String password, List<Pattern> allow, InventoryRules inventory) {
		this(host, port, password, allow, inventory, null);
	}

	public BetterRconPear(String host, int port, String password, List<Pattern> allow, InventoryRules inventory, String velocityName) {
		this(host, port, password, allow, inventory, velocityName, null, 0, null, 0);
	}

	public BetterRconPear(String host, int port, String password, List<Pattern> allow, InventoryRules inventory, String velocityName,
			String transferHost, int transferPort, String bedrockTransferHost, int bedrockTransferPort) {
		this(host, port, password, allow, inventory, velocityName, transferHost, transferPort, bedrockTransferHost,
				bedrockTransferPort, false);
	}

	public record InventoryRules(List<String> in, List<String> out, boolean recursive, String title,
			String left, String right, String middleLeft, String middleRight, String unknownItem) {}

	public boolean allows(String command) {
		return this.allow != null && this.allow.stream().anyMatch(pattern -> pattern != null && pattern.matcher(command).matches());
	}
}

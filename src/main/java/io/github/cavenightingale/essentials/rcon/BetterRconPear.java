package io.github.cavenightingale.essentials.rcon;

import java.util.List;
import java.util.regex.Pattern;

public record BetterRconPear(String host, int port, String password, List<Pattern> allow) {
	public boolean allows(String command) {
		return this.allow != null && this.allow.stream().anyMatch(pattern -> pattern != null && pattern.matcher(command).matches());
	}
}

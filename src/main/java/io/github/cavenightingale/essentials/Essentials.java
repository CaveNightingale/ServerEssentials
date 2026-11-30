package io.github.cavenightingale.essentials;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;

import io.github.cavenightingale.essentials.compat.FloodgateFix;
import io.github.cavenightingale.essentials.gui.QuickMenu;
import io.github.cavenightingale.essentials.commands.TpaCommand;
import io.github.cavenightingale.essentials.inventory.ServerInventories;
import io.github.cavenightingale.essentials.rcon.BetterRcon;
import io.github.cavenightingale.essentials.tasks.TaskBoard;
import io.github.cavenightingale.essentials.utils.BedrockProfileCache;
import io.github.cavenightingale.essentials.utils.Config;
import io.github.cavenightingale.essentials.utils.ServerTranslation;
import io.github.cavenightingale.essentials.utils.Warps;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;

public class Essentials implements ModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("ServerEssentials");
	public static final Gson GSON = new GsonBuilder().setPrettyPrinting()
			.registerTypeAdapter(Pattern.class, (JsonSerializer<Pattern>) (pattern, type, context) -> new JsonPrimitive(pattern.pattern()))
			.registerTypeAdapter(Pattern.class, (JsonDeserializer<Pattern>) (json, type, context) -> {
				if (!json.isJsonPrimitive() || !json.getAsJsonPrimitive().isString()) {
					throw new JsonParseException("Expected a regular expression string");
				}
				try {
					return Pattern.compile(json.getAsString());
				} catch (PatternSyntaxException e) {
					throw new JsonParseException("Invalid regular expression", e);
				}
			})
			.registerTypeAdapter(Warps.Warp.class, new Warps.Adapter())
			.registerTypeAdapter(ServerTranslation.Node.class, new ServerTranslation.Adapter()).create();
	public static GameRule<Boolean> gameruleCreeperGriefing;
	public static GameRule<Boolean> gameruleEndermanGriefing;
	public static GameRule<Boolean> gameruleGhastGriefing;

	@Override
	public void onInitialize() {
		BedrockProfileCache.register();
		FloodgateFix.register();
		if (Config.config.guiEnabled) {
			QuickMenu.register();
		}
		if (Config.config.taskEnabled) {
			TaskBoard.register();
		}
		boolean fwhitelistEnabled = Config.config.fwhitelistEnabled;
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) ->
				EssentialsCommands.onCommandRegister(dispatcher, context, selection, fwhitelistEnabled));
		ServerLifecycleEvents.SERVER_STARTED.register(EssentialsCommands::loadPermission);
		ServerTickEvents.END_SERVER_TICK.register(TpaCommand::tick);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, _ignored0, _ignored1) -> EssentialsCommands.loadPermission(server));
		ServerInventories.register();
		BetterRcon.register();

		gameruleCreeperGriefing = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MOBS)
				.buildAndRegister(Identifier.withDefaultNamespace("creeper_griefing"));
		gameruleEndermanGriefing = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MOBS)
				.buildAndRegister(Identifier.withDefaultNamespace("enderman_griefing"));
		gameruleGhastGriefing = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MOBS)
				.buildAndRegister(Identifier.withDefaultNamespace("ghast_griefing"));
	}
}

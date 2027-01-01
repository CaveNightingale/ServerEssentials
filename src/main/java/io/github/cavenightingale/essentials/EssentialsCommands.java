package io.github.cavenightingale.essentials;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;

import static io.github.cavenightingale.essentials.Essentials.LOGGER;
import io.github.cavenightingale.essentials.commands.FWhitelistCommand;
import io.github.cavenightingale.essentials.commands.HomeCommand;
import io.github.cavenightingale.essentials.commands.ManCommand;
import io.github.cavenightingale.essentials.commands.MiscCommand;
import io.github.cavenightingale.essentials.commands.ServerCommand;
import io.github.cavenightingale.essentials.commands.ServerEssentialsCommand;
import io.github.cavenightingale.essentials.commands.ServerInventoryCommand;
import io.github.cavenightingale.essentials.commands.TaskCommand;
import io.github.cavenightingale.essentials.commands.TpaCommand;
import io.github.cavenightingale.essentials.commands.WarpCommand;
import io.github.cavenightingale.essentials.utils.CommandNodeWithPermission;
import io.github.cavenightingale.essentials.utils.CommandsWithDispatcher;
import io.github.cavenightingale.essentials.utils.Config;
import io.github.cavenightingale.essentials.utils.PermissionNodes;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public class EssentialsCommands {
	public static void onCommandRegister(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context, Commands.CommandSelection selection, boolean fwhitelistEnabled) {
		WarpCommand.register(dispatcher);
		HomeCommand.register(dispatcher);
		TpaCommand.register(dispatcher);
		MiscCommand.register(dispatcher);
		if (fwhitelistEnabled) {
			FWhitelistCommand.register(dispatcher);
		}
		ServerEssentialsCommand.register(dispatcher);
		ServerCommand.register(dispatcher);
		ServerInventoryCommand.register(dispatcher);
		ManCommand.register(dispatcher);
		if (Config.config.taskEnabled) {
			TaskCommand.register(dispatcher);
		}
		registerAliases(dispatcher,new String[][]{
				{"tpask", "tpa"},
				{"tpyes", "tpaccept"},
				{"tpno", "tpdeny"},
		});
	}

	public static void registerAliases(CommandDispatcher<CommandSourceStack> dispatcher, String[][]args) {
		for(String[] alias: args) {
			dispatcher.register(Commands.literal(alias[0]).redirect(dispatcher.getRoot().getChild(alias[1])));
		}
	}

	public static CommandNode<CommandSourceStack> commandRoot(MinecraftServer server) {
		CommandDispatcher<CommandSourceStack> dispatcher = ((CommandsWithDispatcher) server.getCommands()).serveressentials_getDispatcher();
		if (dispatcher == null) {
			throw new IllegalStateException("Commands have not been registered yet");
		}
		return dispatcher.getRoot();
	}

	public static void loadPermission(MinecraftServer server) {
		// does not apply this in onInitialize to ensure commands are fully registered
		CommandNode<?> root = commandRoot(server);
		try (Reader reader = new BufferedReader(new FileReader("config/Essentials/permission.json", StandardCharsets.UTF_8))) {
			HashMap<String, String> perms = Essentials.GSON.fromJson(reader, new TypeToken<HashMap<String, String>>(){}.getType());
			if (perms == null) {
				return;
			}
			for(Map.Entry<String, String> permNode : perms.entrySet()) {
				String configured = permNode.getValue();
				Identifier permission = configured == null ? null : PermissionNodes.parse(configured);
				if (configured != null && permission == null) {
					LOGGER.warn("Ignoring invalid permission '{}' for '{}' in permission.json; expected namespace:path",
							configured, permNode.getKey());
					continue;
				}
				setPerms(root, permNode.getKey(), permission);
			}
		} catch (IOException ignored) {
		}
	}

	public static void setPerms(CommandNode<?> root, String path, Identifier perm) {
		String[] nodes = path.split("\\.");
		CommandNode<?> node = root;
		for(String s : nodes) {
			node = node.getChild(s);
			if (node == null)
				return;
		}
		((CommandNodeWithPermission) node).serveressential_setPermission(perm);
	}

	private static void saveCommandPermissions(CommandNode<?> node, String path, HashMap<String, String> map) {
		Identifier perm = ((CommandNodeWithPermission)node).serveressential_getPermission();
		if(perm != null) {
			map.put(path, perm.toString());
		}
		for(CommandNode<?>  child : node.getChildren()) {
			saveCommandPermissions(child, path + "." + child.getName(), map);
		}
	}

	public static void saveCommandPermissions(MinecraftServer server) {
		CommandNode<?> root = commandRoot(server);
		HashMap<String, String> map = new HashMap<>();
		for(CommandNode<?>  child : root.getChildren()) {
			saveCommandPermissions(child, child.getName(), map);
		}
		try (Writer writer = new BufferedWriter(new FileWriter("config/Essentials/permission.json", StandardCharsets.UTF_8))) {
			Essentials.GSON.toJson(map, writer);
		} catch (IOException ex) {
			LOGGER.error("Can't save command permissions");
		}
	}

	public static void resendCommandTree(MinecraftServer server) {
		for(ServerPlayer player : server.getPlayerList().getPlayers()) {
			server.getCommands().sendCommands(player);
		}
	}
}

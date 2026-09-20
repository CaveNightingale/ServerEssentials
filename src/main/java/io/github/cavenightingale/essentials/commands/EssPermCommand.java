package io.github.cavenightingale.essentials.commands;

import java.util.Collection;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;

import io.github.cavenightingale.essentials.EssentialsCommands;
import io.github.cavenightingale.essentials.utils.CommandNodeWithPermission;
import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.ServerOpList;
import net.minecraft.server.players.ServerOpListEntry;

public class EssPermCommand {
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("essperm").requires(opLevel(4))
				.then(Commands.literal("command")
						.then(Commands.literal("set")
								.then(Commands.argument("commandNode", StringArgumentType.string())
										.then(Commands.argument("permissionNode", StringArgumentType.string()).executes(ctx -> setCommandPermission(ctx, false))
												.then(Commands.literal("recursion").executes(ctx -> setCommandPermission(ctx, true))))))
						.then(Commands.literal("get")
								.then(Commands.argument("commandNode", StringArgumentType.string()).executes(ctx -> getCommandPermission(ctx, false))
										.then(Commands.literal("recursion").executes(ctx -> getCommandPermission(ctx, true))))))
				.then(Commands.literal("usermod")
						.then(Commands.literal("operator").executes(EssPermCommand::listOperators)
								.then(Commands.argument("player", GameProfileArgument.gameProfile())
										.then(Commands.argument("level", IntegerArgumentType.integer(0, 4))
												.then(Commands.argument("byPassPlayerLimit", BoolArgumentType.bool()).executes(EssPermCommand::usermodOperator)))))));
	}

	private static int setCommandPermission(CommandContext<CommandSourceStack> ctx, boolean recursion) {
		String commandPath = StringArgumentType.getString(ctx, "commandNode");
		String permissionNode = StringArgumentType.getString(ctx, "permissionNode");
		CommandNode<?> node = ctx.getSource().getServer().getCommands().getDispatcher().getRoot();
		for(String s : commandPath.split("\\.")) {
			node = node.getChild(s);
			if (node == null) {
				ctx.getSource().sendFailure(formats.esspermCommandNotFoundToSet.format());
				return 0;
			}
		}
		permissionNode = permissionNode.equals("-") ? null : permissionNode;
		updatePermission(node, permissionNode, recursion);
		EssentialsCommands.resendCommandTree(ctx.getSource().getServer());
		EssentialsCommands.saveCommandPermissions(ctx.getSource().getServer());
		String permissionDisplay = permissionNode == null ? "原版权限" : permissionNode;
		ctx.getSource().sendSuccess(() -> (recursion ? formats.esspermCommandPermissionSettedRecursion : formats.esspermCommandPermissionSetted).format(commandPath, permissionDisplay), true);
		return 1;
	}
	private static void updatePermission(CommandNode<?> node, String perm, boolean recursion) {
		((CommandNodeWithPermission) node).serveressential_setPermission(perm);
		if(recursion) {
			for(CommandNode<?> child : node.getChildren()) {
				updatePermission(child, perm, true);
			}
		}
	}

	private static int listOperators(CommandContext<CommandSourceStack> ctx) {
		String[] names = ctx.getSource().getServer().getPlayerList().getOps().getUserList();
		ctx.getSource().sendSuccess(() -> formats.esspermCommandOperatorList.format(String.join(",", names)), false);
		return names.length;
	}

	private static int getCommandPermission(CommandContext<CommandSourceStack> ctx, boolean recursion) {
		String commandPath = StringArgumentType.getString(ctx, "commandNode");
		CommandNode<?> node = ctx.getSource().getServer().getCommands().getDispatcher().getRoot();
		for(String s : commandPath.split("\\.")) {
			node = node.getChild(s);
			if (node == null) {
				ctx.getSource().sendFailure(formats.esspermCommandNotFoundToGet.format());
				return 0;
			}
		}
		sendPermission(node, commandPath, ctx.getSource(), recursion);
		return 1;
	}

	private static void sendPermission(CommandNode<?> node, String path, CommandSourceStack src, boolean recursion) {
		String permission = ((CommandNodeWithPermission)node).serveressential_getPermission();
		if(permission == null)
			src.sendSuccess(() -> formats.esspermCommandPermissionUseVanilla.format(path), false);
		else
			src.sendSuccess(() -> formats.esspermCommandPermissionUseModded.format(path, permission), false);
		if(recursion) {
			for(CommandNode<?> child : node.getChildren()) {
				sendPermission(child, path + "." + child.getName(), src, true);
			}
		}
	}

	private static int usermodOperator(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerOpList opList = ctx.getSource().getServer().getPlayerList().getOps();
		Collection<NameAndId> profiles = GameProfileArgument.getGameProfiles(ctx, "player");
		int level = IntegerArgumentType.getInteger(ctx, "level");
		boolean byPassPlayerLimit = BoolArgumentType.getBool(ctx, "byPassPlayerLimit");
		profiles.forEach(profile -> {
			opList.add(new ServerOpListEntry(profile, LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level)), byPassPlayerLimit));
			ServerPlayer entity = ctx.getSource().getServer().getPlayerList().getPlayer(profile.id());
			if(entity != null) {
				ctx.getSource().getServer().getCommands().sendCommands(entity);
			}
			ctx.getSource().sendSuccess(() -> formats.esspermUsermodOpChanged.format(profile.name()), true);
		});
		return 1;
	}
}

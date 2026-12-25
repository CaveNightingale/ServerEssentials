package io.github.cavenightingale.essentials.commands;

import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;

import java.util.Collection;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;

import io.github.cavenightingale.essentials.EssentialsCommands;
import io.github.cavenightingale.essentials.utils.CommandNodeWithPermission;
import io.github.cavenightingale.essentials.utils.PermissionNodes;
import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.ServerOpList;
import net.minecraft.server.players.ServerOpListEntry;

public class EssPermCommand {
	public static LiteralArgumentBuilder<CommandSourceStack> build() {
		return Commands.literal("essperm").requires(opLevel(4))
				.then(Commands.literal("command")
						.then(Commands.literal("set")
								.then(Commands.argument("commandNode", StringArgument.string())
										.then(Commands.argument("permissionNode", StringArgument.string()).executes(ctx -> setCommandPermission(ctx, false))
												.then(Commands.literal("recursion").executes(ctx -> setCommandPermission(ctx, true))))))
						.then(Commands.literal("get")
								.then(Commands.argument("commandNode", StringArgument.string()).executes(ctx -> getCommandPermission(ctx, false))
										.then(Commands.literal("recursion").executes(ctx -> getCommandPermission(ctx, true))))))
				.then(Commands.literal("usermod")
						.then(Commands.literal("operator").executes(EssPermCommand::listOperators)
								.then(Commands.argument("player", GameProfileArgument.gameProfile())
										.then(Commands.argument("level", IntegerArgument.integer(0, 4))
												.then(Commands.argument("byPassPlayerLimit", BooleanArgument.bool()).executes(EssPermCommand::usermodOperator))))));
	}

	private static int setCommandPermission(CommandContext<CommandSourceStack> ctx, boolean recursion) {
		String commandPath = StringArgumentType.getString(ctx, "commandNode");
		String permissionNode = StringArgumentType.getString(ctx, "permissionNode");
		CommandNode<?> node = EssentialsCommands.commandRoot(ctx.getSource().getServer());
		for(String s : commandPath.split("\\.")) {
			node = node.getChild(s);
			if (node == null) {
				ctx.getSource().sendFailure(formats.esspermCommandNotFoundToSet.format());
				return 0;
			}
		}
		boolean reset = permissionNode.equals("-");
		Identifier permission = reset ? null : PermissionNodes.parse(permissionNode);
		if (!reset && permission == null) {
			ctx.getSource().sendFailure(formats.esspermInvalidPermissionNode.format(permissionNode));
			return 0;
		}
		updatePermission(node, permission, recursion);
		EssentialsCommands.resendCommandTree(ctx.getSource().getServer());
		EssentialsCommands.saveCommandPermissions(ctx.getSource().getServer());
		String permissionDisplay = reset ? "原版权限" : permissionNode;
		ctx.getSource().sendSuccess(() -> (recursion ? formats.esspermCommandPermissionSettedRecursion : formats.esspermCommandPermissionSetted).format(commandPath, permissionDisplay), true);
		return 1;
	}
	private static void updatePermission(CommandNode<?> node, Identifier perm, boolean recursion) {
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
		CommandNode<?> node = EssentialsCommands.commandRoot(ctx.getSource().getServer());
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
		Identifier permission = ((CommandNodeWithPermission)node).serveressential_getPermission();
		if(permission == null)
			src.sendSuccess(() -> formats.esspermCommandPermissionUseVanilla.format(path), false);
		else
			src.sendSuccess(() -> formats.esspermCommandPermissionUseModded.format(path, permission.toString()), false);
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

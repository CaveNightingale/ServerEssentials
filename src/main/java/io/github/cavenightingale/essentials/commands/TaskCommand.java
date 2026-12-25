package io.github.cavenightingale.essentials.commands;

import net.minecraft.commands.arguments.BooleanArgument;
import io.github.cavenightingale.essentials.utils.CommandSources;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.cavenightingale.essentials.gui.MenuDialog;
import io.github.cavenightingale.essentials.tasks.Task;
import io.github.cavenightingale.essentials.tasks.TaskBoard;
import io.github.cavenightingale.essentials.tasks.TaskBoard.Action;
import io.github.cavenightingale.essentials.tasks.TaskBoard.Failure;
import io.github.cavenightingale.essentials.tasks.TaskBoard.Rejected;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static io.github.cavenightingale.essentials.tasks.TaskBoard.COMMAND;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class TaskCommand {
	@FunctionalInterface
	private interface TaskHandler {
		int run(TaskBoard board) throws CommandSyntaxException;
	}

	private enum Edit {
		DESCRIPTION, CRITERIA
	}

	private static final long DAY_MS = 86_400_000L;
	private static final long LAST_DEADLINE = Instant.parse("+10000-01-01T00:00:00Z").toEpochMilli();

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		var root = Commands.literal(COMMAND)
				.executes(ctx -> execute(ctx, board -> overview(ctx.getSource(), board)))
				.then(Commands.literal("help").executes(ctx -> help(ctx.getSource())))
				.then(Commands.literal("overview").executes(ctx -> execute(ctx, board -> overview(ctx.getSource(), board))))
				.then(Commands.literal("list")
						.executes(ctx -> execute(ctx, board -> listProjects(ctx.getSource(), board, 1)))
						.then(page().executes(ctx -> execute(ctx, board -> listProjects(ctx.getSource(), board, pageNumber(ctx))))))
				.then(listAll())
				.then(Commands.literal("detail").then(taskArgument()
						.executes(ctx -> execute(ctx, board -> detail(ctx.getSource(), board, task(ctx, board))))))
				.then(player())
				.then(Commands.literal("add").then(Commands.argument("path", StringArgument.string())
						.suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> suggestTasks(ctx, builder, true)))
						.executes(ctx -> execute(ctx, board -> add(ctx, board, "")))
						.then(Commands.argument("description", StringArgument.greedyString())
								.executes(ctx -> execute(ctx, board -> add(ctx, board, text(ctx, "description")))))))
				.then(Commands.literal("rename").then(taskArgument()
						.then(Commands.argument("new_title", StringArgument.string())
								.executes(ctx -> execute(ctx, board -> rename(ctx, board))))))
				.then(textEdit("change", "description", Edit.DESCRIPTION))
				.then(textEdit("criteria", "criteria", Edit.CRITERIA))
				.then(Commands.literal("deadline").then(taskArgument()
						.then(Commands.literal("clear").executes(ctx -> execute(ctx, board -> setDeadline(ctx, board, 0))))
						.then(Commands.argument("days", DoubleArgument.doubleArg())
								.suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(List.of("0.5", "1", "3", "7"), builder)))
								.executes(ctx -> execute(ctx, board -> setDeadline(ctx, board, deadline(DoubleArgumentType.getDouble(ctx, "days"))))))))
				.then(Commands.literal("priority").then(taskArgument()
						.then(Commands.literal("clear").executes(ctx -> execute(ctx, board -> setPriority(ctx, board, 0))))
						.then(Commands.argument("priority", IntegerArgument.integer(0, 9))
								.suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(List.of("0", "1", "2", "3", "4", "5", "6", "7", "8", "9"), builder)))
								.executes(ctx -> execute(ctx, board -> setPriority(ctx, board, IntegerArgumentType.getInteger(ctx, "priority")))))))
				.then(Commands.literal("claimable").then(taskArgument()
						.then(Commands.argument("claimable", BooleanArgument.bool())
								.executes(ctx -> execute(ctx, board -> setClaimable(ctx, board, BoolArgumentType.getBool(ctx, "claimable")))))))
				.then(action("claim", Action.CLAIM))
				.then(action("leave", Action.LEAVE))
				.then(action("submit", Action.SUBMIT))
				.then(action("approve", Action.APPROVE))
				.then(Commands.literal("return").then(taskArgument()
						.then(Commands.argument("reason", StringArgument.greedyString())
								.executes(ctx -> execute(ctx, board -> act(ctx, board, Action.RETURN, false, text(ctx, "reason")))))))
				.then(action("done", Action.SUBMIT))
				.then(action("undone", Action.REOPEN))
				.then(action("reopen", Action.REOPEN))
				.then(action("archive", Action.ARCHIVE))
				.then(action("restore", Action.RESTORE));
		for (String name : List.of("remove", "rm", "delete", "del")) {
			root.then(Commands.literal(name).then(taskArgument()
					.executes(ctx -> execute(ctx, board -> remove(ctx, board)))));
		}
		for (String name : List.of("responsible", "res")) {
			root.then(assignment(name, true));
		}
		for (String name : List.of("unresponsible", "unres")) {
			root.then(assignment(name, false));
		}
		dispatcher.register(root);
	}

	private static LiteralArgumentBuilder<CommandSourceStack> listAll() {
		return Commands.literal("list-all")
				.executes(ctx -> execute(ctx, board -> listAll(ctx.getSource(), board, null, 1)))
				.then(Commands.literal("-all")
						.executes(ctx -> execute(ctx, board -> listAll(ctx.getSource(), board, null, 1)))
						.then(page().executes(ctx -> execute(ctx, board -> listAll(ctx.getSource(), board, null, pageNumber(ctx))))))
				.then(taskArgument()
						.executes(ctx -> execute(ctx, board -> listAll(ctx.getSource(), board, task(ctx, board), 1)))
						.then(page().executes(ctx -> execute(ctx, board -> listAll(ctx.getSource(), board, task(ctx, board), pageNumber(ctx))))));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> player() {
		return Commands.literal("player")
				.executes(ctx -> execute(ctx, board -> player(ctx.getSource(), board, ctx.getSource().getPlayerOrException().getGameProfile().name(), 1)))
				.then(Commands.argument("player", StringArgument.string()).suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> suggestPlayerSearch(ctx, builder)))
						.executes(ctx -> execute(ctx, board -> player(ctx.getSource(), board, text(ctx, "player"), 1)))
						.then(page().executes(ctx -> execute(ctx, board -> player(ctx.getSource(), board, text(ctx, "player"), pageNumber(ctx))))));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> textEdit(String name, String argument, Edit edit) {
		return Commands.literal(name).then(taskArgument()
				.executes(ctx -> execute(ctx, board -> editText(ctx, board, edit, "")))
				.then(Commands.argument(argument, StringArgument.greedyString())
						.executes(ctx -> execute(ctx, board -> editText(ctx, board, edit, text(ctx, argument))))));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> action(String name, Action action) {
		return Commands.literal(name).then(taskArgument()
				.executes(ctx -> execute(ctx, board -> act(ctx, board, action, name.equals("done"), ""))));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> assignment(String name, boolean add) {
		var task = taskArgument().executes(ctx -> execute(ctx, board ->
				act(ctx, board, add ? Action.CLAIM : Action.LEAVE, false, "")));
		if (!add) {
			task.then(Commands.literal("-all").executes(ctx -> execute(ctx, board -> assign(ctx, board, false, List.of()))));
		}
		RequiredArgumentBuilder<CommandSourceStack, String> next = null;
		for (int count = TaskBoard.MAX_ASSIGNEES; count >= 1; count--) {
			int players = count;
			var argument = Commands.argument(playerArgument(players), StringArgument.string())
					.suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> suggestAssignment(ctx, builder, add, players - 1)))
					.executes(ctx -> execute(ctx, board -> assign(ctx, board, add, playerArguments(ctx, players))));
			if (next != null) {
				argument.then(next);
			}
			next = argument;
		}
		return Commands.literal(name).then(task.then(next));
	}

	private static RequiredArgumentBuilder<CommandSourceStack, String> taskArgument() {
		return Commands.argument("task", StringArgument.string())
				.suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> suggestTasks(ctx, builder, false)));
	}

	private static RequiredArgumentBuilder<CommandSourceStack, Integer> page() {
		return Commands.argument("page", IntegerArgument.integer(1));
	}

	private static int pageNumber(CommandContext<CommandSourceStack> ctx) {
		return IntegerArgumentType.getInteger(ctx, "page");
	}

	private static String text(CommandContext<?> ctx, String name) {
		return StringArgumentType.getString(ctx, name);
	}

	private static String playerArgument(int index) {
		return index == 1 ? "player" : "player" + index;
	}

	private static List<String> playerArguments(CommandContext<?> ctx, int count) {
		List<String> names = new ArrayList<>(count);
		for (int index = 1; index <= count; index++) {
			names.add(text(ctx, playerArgument(index)));
		}
		return names;
	}

	private static CompletableFuture<Suggestions> suggestTasks(CommandContext<?> ctx,
			SuggestionsBuilder builder, boolean parentPath) {
		try {
			var source = CommandSources.of(ctx.getSource());
			if (source == null) {
				return builder.buildFuture();
			}
			TaskBoard board = board(source);
			List<Task> visible = board.tasks().stream().filter(task -> visible(source, board, task)).toList();
			var paths = new LinkedHashMap<UUID, String>();
			for (Task task : visible) {
				paths.put(task.id(), board.path(task, "."));
			}
			Map<String, Long> counts = paths.values().stream().collect(Collectors.groupingBy(path -> path, Collectors.counting()));
			int added = 0;
			for (Task task : visible) {
				String path = paths.get(task.id());
				boolean byPath = isUniquePath(board, task, paths, counts);
				String value = path;
				if (parentPath) {
					if (!byPath || !(source.getEntity() instanceof ServerPlayer player) || !board.canEdit(player, task)) {
						continue;
					}
					value += ".";
				} else {
					String id = task.id().toString();
					if (!byPath || (!builder.getRemaining().isEmpty() && matchesSuggestion(id, builder))) {
						value = id;
					}
				}
				if (matchesSuggestion(path, builder) || matchesSuggestion(value, builder)) {
					builder.suggest(suggestionText(value, builder), formats.taskRow.format(path, status(task).getString()));
					if (++added == 50) {
						break;
					}
				}
			}
		} catch (Rejected ignored) {
			// No task names are exposed to clients without access to the board.
		}
		return builder.buildFuture();
	}

	private static boolean isUniquePath(TaskBoard board, Task task, Map<UUID, String> paths, Map<String, Long> counts) {
		for (Task part = task; part != null; part = board.get(part.parent())) {
			String title = part.details().title();
			if (title.contains(".") || counts.getOrDefault(paths.get(part.id()), 0L) != 1) {
				return false;
			}
		}
		return true;
	}

	private static CompletableFuture<Suggestions> suggestPlayerSearch(CommandContext<?> ctx,
			SuggestionsBuilder builder) {
		try {
			var source = CommandSources.of(ctx.getSource());
			if (source == null) {
				return builder.buildFuture();
			}
			TaskBoard board = board(source);
			Stream<String> assigned = board.tasks().stream().filter(task -> !board.root(task).archived())
					.flatMap(task -> task.assignees().entrySet().stream())
					.map(entry -> playerName(source, entry.getKey(), entry.getValue()));
			return suggestNames(Stream.concat(List.of(source.getServer().getPlayerNames()).stream(), assigned), builder);
		} catch (Rejected ignored) {
			return builder.buildFuture();
		}
	}

	private static CompletableFuture<Suggestions> suggestAssignment(CommandContext<?> ctx,
			SuggestionsBuilder builder, boolean add, int selected) {
		try {
			var source = CommandSources.of(ctx.getSource());
			if (source == null) {
				return builder.buildFuture();
			}
			TaskBoard board = board(source);
			Task task = resolve(source, board, text(ctx, "task"));
			if (source.getEntity() instanceof ServerPlayer player && board.canEdit(player, task)) {
				Stream<String> names = add
						? source.getServer().getPlayerList().getPlayers().stream()
								.filter(target -> !task.assignees().containsKey(target.getUUID())).map(target -> target.getGameProfile().name())
						: task.assignees().entrySet().stream().map(entry -> playerName(source, entry.getKey(), entry.getValue()));
				List<String> used = playerArguments(ctx, selected);
				return suggestNames(names.filter(name -> used.stream().noneMatch(name::equalsIgnoreCase)), builder);
			}
		} catch (Rejected ignored) {
			// Invalid and hidden task references have no player suggestions.
		}
		return builder.buildFuture();
	}

	private static CompletableFuture<Suggestions> suggestNames(Stream<String> names, SuggestionsBuilder builder) {
		names.distinct().filter(name -> matchesSuggestion(name, builder)).limit(50)
				.forEach(name -> builder.suggest(suggestionText(name, builder)));
		return builder.buildFuture();
	}

	private static boolean matchesSuggestion(String value, SuggestionsBuilder builder) {
		String prefix = builder.getRemainingLowerCase();
		return value.toLowerCase(Locale.ROOT).startsWith(prefix)
				|| suggestionText(value, builder).toLowerCase(Locale.ROOT).startsWith(prefix);
	}

	private static String suggestionText(String value, SuggestionsBuilder builder) {
		String input = builder.getRemaining();
		if (input.startsWith("\"")) {
			return quote(value, '"');
		}
		if (input.startsWith("'") || value.equals("-all") || !StringArgumentType.escapeIfRequired(value).equals(value)) {
			return quote(value, '\'');
		}
		return value;
	}

	private static String quote(String value, char delimiter) {
		String mark = Character.toString(delimiter);
		return mark + value.replace("\\", "\\\\").replace(mark, "\\" + mark) + mark;
	}

	private static int execute(CommandContext<CommandSourceStack> ctx, TaskHandler handler) throws CommandSyntaxException {
		try {
			return handler.run(board(ctx.getSource()));
		} catch (Rejected error) {
			return report(ctx.getSource(), error);
		}
	}

	private static int help(CommandSourceStack source) {
		for (var line : List.of(formats.taskHelpRead, formats.taskHelpEdit, formats.taskHelpAssign,
				formats.taskHelpStatus, formats.taskHelpAdmin)) {
			source.sendSystemMessage(line.format());
		}
		return 1;
	}

	private static int overview(CommandSourceStack source, TaskBoard board) {
		long warningTime = System.currentTimeMillis() + DAY_MS;
		List<Task> tasks = board.tasks().stream().filter(task -> !board.root(task).archived() && task.status() != Task.Status.DONE)
				.filter(task -> task.isOverdue(warningTime) || task.details().priority() > 0)
				.sorted(Comparator.comparing((Task task) -> !task.isOverdue(warningTime))
						.thenComparingLong(task -> task.isOverdue(warningTime) ? task.details().deadline() : 0)
						.thenComparing(Comparator.comparingInt((Task task) -> task.details().priority()).reversed())
						.thenComparing(task -> board.path(task, ".")))
				.limit(10).toList();
		source.sendSystemMessage(formats.taskOverview.format());
		if (tasks.isEmpty()) {
			source.sendSystemMessage(formats.taskOverviewEmpty.format());
		}
		tasks.forEach(task -> source.sendSystemMessage(entry(board, task)));
		source.sendSystemMessage(formats.taskOverviewHint.format());
		return 1;
	}

	private static int listProjects(CommandSourceStack source, TaskBoard board, int page) {
		return list(source, board, page, task -> task.parent() == null && !task.archived());
	}

	private static int listAll(CommandSourceStack source, TaskBoard board, Task root, int page) {
		return list(source, board, page, root == null
				? task -> !board.root(task).archived() : task -> board.isInBranch(task, root.id()));
	}

	private static int player(CommandSourceStack source, TaskBoard board, String name, int page) {
		ServerPlayer online = source.getServer().getPlayerList().getPlayerByName(name);
		return list(source, board, page, task -> !board.root(task).archived() && (online == null
				? task.assignees().values().stream().anyMatch(name::equalsIgnoreCase)
				: task.assignees().containsKey(online.getUUID())));
	}

	private static int list(CommandSourceStack source, TaskBoard board, int requestedPage, Predicate<Task> filter) {
		List<Task> tasks = board.tasks().stream().filter(filter)
				.sorted(Comparator.comparing(task -> board.path(task, "."), String.CASE_INSENSITIVE_ORDER)).toList();
		if (tasks.isEmpty()) {
			source.sendSystemMessage(formats.taskEmpty.format());
			return 1;
		}
		int page = MenuDialog.pageIndex(requestedPage - 1, tasks.size());
		source.sendSystemMessage(formats.guiPageNumber.format(page + 1, MenuDialog.pageIndex(Integer.MAX_VALUE, tasks.size()) + 1));
		for (Task task : MenuDialog.pageEntries(tasks, page)) {
			source.sendSystemMessage(entry(board, task));
		}
		return 1;
	}

	private static int detail(CommandSourceStack source, TaskBoard board, Task task) {
		source.sendSystemMessage(entry(board, task));
		Task.Details details = task.details();
		if (!details.description().isEmpty()) {
			source.sendSystemMessage(formats.taskDescriptionLine.format(details.description()));
		}
		if (!details.criteria().isEmpty()) {
			source.sendSystemMessage(formats.taskCriteriaLine.format(details.criteria()));
		}
		if (details.deadline() > 0) {
			source.sendSystemMessage((task.isOverdue(System.currentTimeMillis()) ? formats.taskOverdueLine : formats.taskDeadlineLine)
					.format(Instant.ofEpochMilli(details.deadline())));
		}
		source.sendSystemMessage(formats.taskPriorityLine.format(details.priority()));
		Task root = board.root(task);
		source.sendSystemMessage(formats.taskManagerLine.format(playerName(source, root.creator(), root.creatorName())));
		if (!task.assignees().isEmpty()) {
			List<String> names = task.assignees().entrySet().stream()
					.map(entry -> playerName(source, entry.getKey(), entry.getValue())).sorted(String.CASE_INSENSITIVE_ORDER).toList();
			source.sendSystemMessage(formats.taskAssigneesLine.format(String.join("、", names)));
		}
		if (!task.reviewNote().isEmpty()) {
			source.sendSystemMessage(formats.taskReviewNote.format(task.reviewNote()));
		}
		List<Task> children = board.children(task.id());
		if (!children.isEmpty()) {
			long done = children.stream().filter(child -> child.status() == Task.Status.DONE).count();
			source.sendSystemMessage(formats.taskChildProgress.format(done, children.size()));
		}
		return 1;
	}

	private static int add(CommandContext<CommandSourceStack> ctx, TaskBoard board, String description) throws CommandSyntaxException {
		var source = ctx.getSource();
		Task task = board.createPath(source.getPlayerOrException(), splitPath(text(ctx, "path")), description.strip());
		return showChange(source, board, task);
	}

	private static int rename(CommandContext<CommandSourceStack> ctx, TaskBoard board) throws CommandSyntaxException {
		Task task = task(ctx, board);
		String name = text(ctx, "new_title");
		if (name.contains(".") || name.isBlank()) {
			throw new Rejected(Failure.INVALID);
		}
		Task.Details old = task.details();
		if (!name.equals(old.title()) && board.findChild(task.parent(), name, candidate -> !board.root(candidate).archived()) != null) {
			throw new Rejected(Failure.EXISTS);
		}
		return edit(ctx.getSource(), board, task, new Task.Details(name, old.description(), old.criteria(),
				old.deadline(), old.priority(), old.claimable()));
	}

	private static int editText(CommandContext<CommandSourceStack> ctx, TaskBoard board, Edit edit, String value) throws CommandSyntaxException {
		Task task = task(ctx, board);
		Task.Details old = task.details();
		String description = edit == Edit.DESCRIPTION ? value.strip() : old.description();
		String criteria = edit == Edit.CRITERIA ? value.strip() : old.criteria();
		return edit(ctx.getSource(), board, task, new Task.Details(old.title(), description, criteria,
				old.deadline(), old.priority(), old.claimable()));
	}

	private static int setDeadline(CommandContext<CommandSourceStack> ctx, TaskBoard board, long deadline) throws CommandSyntaxException {
		Task task = task(ctx, board);
		Task.Details old = task.details();
		return edit(ctx.getSource(), board, task, new Task.Details(old.title(), old.description(), old.criteria(),
				deadline, old.priority(), old.claimable()));
	}

	private static int setPriority(CommandContext<CommandSourceStack> ctx, TaskBoard board, int priority) throws CommandSyntaxException {
		Task task = task(ctx, board);
		Task.Details old = task.details();
		return edit(ctx.getSource(), board, task, new Task.Details(old.title(), old.description(), old.criteria(),
				old.deadline(), priority, old.claimable()));
	}

	private static int setClaimable(CommandContext<CommandSourceStack> ctx, TaskBoard board, boolean claimable) throws CommandSyntaxException {
		Task task = task(ctx, board);
		Task.Details old = task.details();
		return edit(ctx.getSource(), board, task, new Task.Details(old.title(), old.description(), old.criteria(),
				old.deadline(), old.priority(), claimable));
	}

	private static int edit(CommandSourceStack source, TaskBoard board, Task task, Task.Details details) throws CommandSyntaxException {
		return showChange(source, board, board.edit(source.getPlayerOrException(), task.id(), task.revision(), details));
	}

	private static int act(CommandContext<CommandSourceStack> ctx, TaskBoard board, Action action, boolean done, String note)
			throws CommandSyntaxException {
		var source = ctx.getSource();
		ServerPlayer player = source.getPlayerOrException();
		Task task = task(ctx, board);
		if (done && board.canAct(player, task, Action.APPROVE)) {
			action = Action.APPROVE;
		}
		return showChange(source, board, board.act(player, task.id(), task.revision(), action, note.strip()));
	}

	private static int remove(CommandContext<CommandSourceStack> ctx, TaskBoard board) throws CommandSyntaxException {
		var source = ctx.getSource();
		Task task = task(ctx, board);
		int count = board.remove(source.getPlayerOrException(), task.id(), task.revision());
		source.sendSystemMessage(formats.taskRemoved.format(task.details().title(), count));
		return count;
	}

	private static int assign(CommandContext<CommandSourceStack> ctx, TaskBoard board, boolean add, List<String> names)
			throws CommandSyntaxException {
		var source = ctx.getSource();
		ServerPlayer player = source.getPlayerOrException();
		Task task = task(ctx, board);
		if (!board.canEdit(player, task)) {
			throw new Rejected(Failure.FORBIDDEN);
		}
		if (!add) {
			Set<UUID> removals = names.isEmpty() ? task.assignees().keySet()
					: names.stream().map(name -> assignedPlayer(source, task, name)).collect(Collectors.toSet());
			return showChange(source, board, board.updateAssignees(player, task.id(), task.revision(), Map.of(), removals));
		}
		Map<UUID, String> additions = new LinkedHashMap<>();
		for (String name : names) {
			ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(name);
			if (target == null) {
				source.sendFailure(formats.taskPlayerNotFound.format());
				return 0;
			}
			additions.put(target.getUUID(), target.getGameProfile().name());
		}
		return showChange(source, board, board.updateAssignees(player, task.id(), task.revision(), additions, Set.of()));
	}

	private static UUID assignedPlayer(CommandSourceStack source, Task task, String name) {
		ServerPlayer online = source.getServer().getPlayerList().getPlayerByName(name);
		if (online != null && task.assignees().containsKey(online.getUUID())) {
			return online.getUUID();
		}
		List<UUID> matches = task.assignees().entrySet().stream().filter(entry -> entry.getValue().equalsIgnoreCase(name))
				.map(Map.Entry::getKey).limit(2).toList();
		if (matches.size() != 1) {
			throw new Rejected(matches.isEmpty() ? Failure.ASSIGNEE_NOT_FOUND : Failure.AMBIGUOUS_ASSIGNEE);
		}
		return matches.getFirst();
	}

	private static Task task(CommandContext<CommandSourceStack> ctx, TaskBoard board) {
		return resolve(ctx.getSource(), board, text(ctx, "task"));
	}

	private static boolean visible(CommandSourceStack source, TaskBoard board, Task task) {
		return !(source.getEntity() instanceof ServerPlayer player) || board.canSee(player, task);
	}

	private static Task resolve(CommandSourceStack source, TaskBoard board, String reference) {
		Predicate<Task> visible = task -> visible(source, board, task);
		if (reference.length() == 36) {
			try {
				Task task = board.get(UUID.fromString(reference));
				if (task != null && visible.test(task)) {
					return task;
				}
			} catch (IllegalArgumentException ignored) {
				// A title can contain 36 characters too.
			}
		}
		Task match = null;
		for (String title : splitPath(reference)) {
			match = board.findChild(match == null ? null : match.id(), title, visible);
			if (match == null) {
				throw new Rejected(Failure.NOT_FOUND);
			}
		}
		return match;
	}

	private static List<String> splitPath(String reference) {
		List<String> parts = List.of(reference.split("\\.", -1));
		if (parts.stream().anyMatch(title -> title.isBlank() || !TaskBoard.validText(title, TaskBoard.TITLE_LIMIT))) {
			throw new Rejected(Failure.INVALID);
		}
		return parts;
	}

	private static long deadline(double days) {
		double date = System.currentTimeMillis() + days * DAY_MS;
		if (!(date >= 1 && date <= LAST_DEADLINE)) {
			throw new Rejected(Failure.INVALID);
		}
		return (long) date;
	}

	private static String playerName(CommandSourceStack source, UUID id, String fallback) {
		ServerPlayer online = source.getServer().getPlayerList().getPlayer(id);
		return online == null ? fallback : online.getGameProfile().name();
	}

	private static int showChange(CommandSourceStack source, TaskBoard board, Task task) {
		source.sendSystemMessage(entry(board, task));
		return 1;
	}

	private static Component entry(TaskBoard board, Task task) {
		return formats.taskChatEntry.format(board.path(task, "."), status(board.root(task).archived() ? board.root(task) : task).getString(),
				task.id()).withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/" + COMMAND + " detail " + task.id())));
	}

	public static TaskBoard board(ServerPlayer player) {
		return board(player.createCommandSourceStack());
	}

	private static TaskBoard board(CommandSourceStack source) {
		if (source.getEntity() instanceof ServerPlayer player && !TaskBoard.canRead(player)) {
			throw new Rejected(Failure.FORBIDDEN);
		}
		TaskBoard board = TaskBoard.get(source.getServer());
		if (board == null || !board.available()) {
			throw new Rejected(Failure.UNAVAILABLE);
		}
		return board;
	}

	public static Task visibleTask(ServerPlayer player, TaskBoard board, UUID id) {
		Task task = board.get(id);
		if (task == null || !board.canSee(player, task)) {
			throw new Rejected(Failure.NOT_FOUND);
		}
		return task;
	}

	public static Component status(Task task) {
		if (task.archived()) {
			return formats.taskArchived.format();
		}
		return switch (task.status()) {
			case OPEN -> (task.details().claimable() ? formats.taskOpen : formats.taskUnassigned).format();
			case IN_PROGRESS -> formats.taskInProgress.format();
			case IN_REVIEW -> formats.taskInReview.format();
			case DONE -> formats.taskDone.format();
		};
	}

	public static int report(ServerPlayer player, Rejected error) {
		if (error.reason() == Failure.INVALID) {
			player.createCommandSourceStack().sendFailure(formats.taskInvalid.format());
			return 0;
		}
		return report(player.createCommandSourceStack(), error);
	}

	private static int report(CommandSourceStack source, Rejected error) {
		var text = switch (error.reason()) {
			case UNAVAILABLE -> formats.taskUnavailable;
			case FORBIDDEN -> formats.guiUnavailable;
			case NOT_FOUND -> formats.taskNotFound;
			case AMBIGUOUS -> formats.taskAmbiguous;
			case EXISTS -> formats.taskExists;
			case ASSIGNEE_NOT_FOUND -> formats.taskAssigneeNotFound;
			case AMBIGUOUS_ASSIGNEE -> formats.taskAmbiguousAssignee;
			case CONFLICT -> formats.taskConflict;
			case INVALID -> formats.taskCliInvalid;
			case LIMIT -> formats.taskLimit;
			case WAIT -> formats.taskWait;
		};
		source.sendFailure(text.format());
		return 0;
	}
}

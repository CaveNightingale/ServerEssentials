package io.github.cavenightingale.essentials.tasks;

import com.google.gson.JsonParseException;
import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.EssentialsCommands;
import io.github.cavenightingale.essentials.utils.PermissionNodes;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import static io.github.cavenightingale.essentials.tasks.Task.Status.*;
import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class TaskBoard {
	public static final String COMMAND = "task";
	public static final int TITLE_LIMIT = 64;
	public static final int DESCRIPTION_LIMIT = 500;
	public static final int CRITERIA_LIMIT = 240;
	public static final int NOTE_LIMIT = 160;
	private static final int MAX_TASKS = 2000;
	private static final int MAX_DEPTH = 8;
	public static final int MAX_ASSIGNEES = 16;
	private static final int MAX_AUDIT = 2000;
	private static final int VERSION = 1;
	private static final Path SAVE_PATH = Path.of("config", "Essentials", "tasks.json");
	private static final Map<MinecraftServer, TaskBoard> BOARDS = new IdentityHashMap<>();
	private static final PermissionNode<Boolean> PUBLISH = PermissionNodes.of(Identifier.fromNamespaceAndPath("serveressentials", "tasks.publish"));
	private static final PermissionNode<Boolean> MODERATE = PermissionNodes.of(Identifier.fromNamespaceAndPath("serveressentials", "tasks.moderate"));

	public enum Action {
		CLAIM, LEAVE, SUBMIT, APPROVE, RETURN, REOPEN, ARCHIVE, RESTORE
	}

	public enum Failure {
		UNAVAILABLE, FORBIDDEN, NOT_FOUND, AMBIGUOUS, EXISTS, ASSIGNEE_NOT_FOUND, AMBIGUOUS_ASSIGNEE, CONFLICT, INVALID, LIMIT, WAIT
	}

	public static final class Rejected extends RuntimeException {
		private final Failure reason;

		public Rejected(Failure reason) {
			this.reason = reason;
		}

		public Failure reason() {
			return reason;
		}
	}

	private record Audit(long time, UUID actor, String actorName, UUID task, String action, long revision) {}
	private record SaveData(int version, List<Task> tasks, List<Audit> audit) {}

	private final Map<UUID, Long> lastWrite = new HashMap<>();
	private Map<UUID, Task> tasks = new LinkedHashMap<>();
	private Deque<Audit> audit = new ArrayDeque<>();
	private final boolean available;

	private TaskBoard() {
		this.available = load();
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> BOARDS.put(server, new TaskBoard()));
		ServerLifecycleEvents.SERVER_STOPPED.register(BOARDS::remove);
		ServerPlayConnectionEvents.DISCONNECT.register((connection, server) -> {
			TaskBoard board = get(server);
			if (board != null) {
				board.lastWrite.remove(connection.player.getUUID());
			}
		});
		ServerPlayConnectionEvents.JOIN.register((connection, sender, server) -> {
			TaskBoard board = get(server);
			if (board != null && board.available() && canRead(connection.player)) {
				board.remind(connection.player);
			}
		});
	}

	public static TaskBoard get(MinecraftServer server) {
		return BOARDS.get(server);
	}

	public static boolean canRead(ServerPlayer player) {
		var source = player.createCommandSourceStack();
		var command = EssentialsCommands.commandRoot(source.getServer()).getChild(COMMAND);
		return command != null && command.canUse(source);
	}

	public static boolean canPublish(ServerPlayer player) {
		return isModerator(player) || hasPermission(player, PUBLISH);
	}

	public static boolean isModerator(ServerPlayer player) {
		return hasPermission(player, MODERATE);
	}

	private static boolean hasPermission(ServerPlayer player, PermissionNode<Boolean> permission) {
		var source = player.createCommandSourceStack();
		return source.checkPermission(permission, opLevel(2).test(source));
	}

	public boolean canManage(ServerPlayer player, Task task) {
		return root(task).creator().equals(player.getUUID()) || isModerator(player);
	}

	public boolean available() {
		return available;
	}

	public Collection<Task> tasks() {
		return List.copyOf(tasks.values());
	}

	public Task get(UUID id) {
		return tasks.get(id);
	}

	public List<Task> children(UUID id) {
		return tasks.values().stream().filter(task -> id.equals(task.parent())).toList();
	}

	public Task root(Task task) {
		while (task.parent() != null) {
			task = tasks.get(task.parent());
		}
		return task;
	}

	public String path(Task task, String separator) {
		Deque<String> titles = new ArrayDeque<>();
		for (Task part = task; part != null; part = get(part.parent())) {
			titles.addFirst(part.details().title());
		}
		return String.join(separator, titles);
	}

	public Task findChild(UUID parent, String title, Predicate<Task> visible) {
		Task match = null;
		for (Task task : tasks.values()) {
			if (Objects.equals(task.parent(), parent) && task.details().title().equals(title) && visible.test(task)) {
				if (match != null) {
					throw new Rejected(Failure.AMBIGUOUS);
				}
				match = task;
			}
		}
		return match;
	}

	public boolean canSee(ServerPlayer player, Task task) {
		if (!root(task).archived()) {
			return true;
		}
		return canManage(player, task);
	}

	public boolean isClaimable(Task task) {
		return task.status() == OPEN && task.details().claimable() && !locked(task);
	}

	public boolean canAct(ServerPlayer player, Task task, Action action) {
		boolean manager = canManage(player, task);
		if (action == Action.ARCHIVE || action == Action.RESTORE) {
			return task.parent() == null && isModerator(player) && task.archived() == (action == Action.RESTORE);
		}
		if (locked(task)) {
			return false;
		}
		boolean assigned = task.assignees().containsKey(player.getUUID());
		return switch (action) {
			case CLAIM -> isClaimable(task);
			case LEAVE -> assigned && task.status() == IN_PROGRESS;
			case SUBMIT -> (task.status() == IN_PROGRESS && assigned
					|| ((task.status() == IN_PROGRESS || task.status() == OPEN) && manager && !children(task.id()).isEmpty()))
					&& childrenDone(task);
			case APPROVE, RETURN -> manager && task.status() == IN_REVIEW;
			case REOPEN -> manager && task.status() == DONE;
			case ARCHIVE, RESTORE -> false;
		};
	}

	public boolean canEdit(ServerPlayer player, Task task) {
		return canManage(player, task) && !locked(task) && (task.status() == OPEN || task.status() == IN_PROGRESS);
	}

	private boolean locked(Task task) {
		if (task.archived()) {
			return true;
		}
		while (task.parent() != null) {
			task = tasks.get(task.parent());
			if (task.archived() || task.status() == DONE || task.status() == IN_REVIEW) {
				return true;
			}
		}
		return false;
	}

	private boolean childrenDone(Task task) {
		return tasks.values().stream().noneMatch(child -> task.id().equals(child.parent()) && child.status() != DONE);
	}

	public Task create(ServerPlayer player, UUID parentId, long parentRevision, Task.Details details) {
		ensureWritable(player);
		validate(details);
		if (tasks.size() >= MAX_TASKS) {
			throw new Rejected(Failure.LIMIT);
		}
		Task parent = parentId == null ? null : current(player, parentId, parentRevision);
		ensureCanCreate(player, parent);
		Task task = newTask(player, parentId, details);
		commit(player, task, parentId == null ? "publish" : "create");
		return task;
	}

	public Task createPath(ServerPlayer player, List<String> titles, String description) {
		ensureWritable(player);
		if (titles.isEmpty() || titles.size() > MAX_DEPTH) {
			throw new Rejected(Failure.LIMIT);
		}
		List<Task.Details> details = new ArrayList<>();
		for (int i = 0; i < titles.size(); i++) {
			Task.Details part = new Task.Details(titles.get(i), i == titles.size() - 1 ? description : "", "", 0, 0, false);
			validate(part);
			details.add(part);
		}
		Task parent = null;
		int index = 0;
		for (; index < details.size(); index++) {
			Task match = findChild(parent == null ? null : parent.id(), details.get(index).title(), task -> !root(task).archived());
			if (match == null) {
				break;
			}
			parent = match;
		}
		if (index == details.size()) {
			throw new Rejected(Failure.EXISTS);
		}
		ensureCanCreate(player, parent);
		if (tasks.size() + details.size() - index > MAX_TASKS) {
			throw new Rejected(Failure.LIMIT);
		}
		Map<UUID, Task> next = new LinkedHashMap<>(tasks);
		List<Audit> changes = new ArrayList<>();
		for (; index < details.size(); index++) {
			String action = parent == null ? "publish" : "create";
			parent = newTask(player, parent == null ? null : parent.id(), details.get(index));
			next.put(parent.id(), parent);
			changes.add(audit(player, parent, action));
		}
		commit(player, next, changes);
		return parent;
	}

	private void ensureCanCreate(ServerPlayer player, Task parent) {
		if (parent == null ? !canPublish(player) : !canEdit(player, parent)) {
			throw new Rejected(Failure.FORBIDDEN);
		}
		if (parent != null && depth(parent) >= MAX_DEPTH) {
			throw new Rejected(Failure.LIMIT);
		}
	}

	private static Task newTask(ServerPlayer player, UUID parent, Task.Details details) {
		return new Task(UUID.randomUUID(), parent, player.getUUID(), player.getGameProfile().name(),
				details, OPEN, Map.of(), "", false, 1);
	}

	public int remove(ServerPlayer player, UUID id, long revision) {
		ensureWritable(player);
		Task task = current(player, id, revision);
		if (!isModerator(player)) {
			throw new Rejected(Failure.FORBIDDEN);
		}
		// Deleting from a finalized branch would retroactively change its completion record.
		if (task.parent() != null && locked(task)) {
			throw new Rejected(Failure.FORBIDDEN);
		}
		Map<UUID, Task> next = new LinkedHashMap<>(tasks);
		next.values().removeIf(candidate -> isInBranch(candidate, id));
		int removed = tasks.size() - next.size();
		commit(player, next, List.of(audit(player, task, "remove")));
		return removed;
	}

	public boolean isInBranch(Task task, UUID ancestor) {
		for (Task part = task; part != null; part = get(part.parent())) {
			if (ancestor.equals(part.id())) {
				return true;
			}
		}
		return false;
	}

	public Task edit(ServerPlayer player, UUID id, long revision, Task.Details details) {
		ensureWritable(player);
		Task task = current(player, id, revision);
		if (!canEdit(player, task)) {
			throw new Rejected(Failure.FORBIDDEN);
		}
		validate(details);
		if (task.details().equals(details)) {
			return task;
		}
		Task changed = task.withDetails(details);
		commit(player, changed, "edit");
		return changed;
	}

	public Task act(ServerPlayer player, UUID id, long revision, Action action, String note) {
		ensureWritable(player);
		Task task = current(player, id, revision);
		if (!canAct(player, task, action)) {
			throw new Rejected(Failure.FORBIDDEN);
		}
		Map<UUID, String> assignees = new HashMap<>(task.assignees());
		Task changed = switch (action) {
			case CLAIM -> {
				assignees.put(player.getUUID(), player.getGameProfile().name());
				yield task.withWork(IN_PROGRESS, assignees, "");
			}
			case LEAVE -> {
				assignees.remove(player.getUUID());
				yield task.withWork(assignees.isEmpty() ? OPEN : IN_PROGRESS, assignees, task.reviewNote());
			}
			case SUBMIT -> task.withWork(IN_REVIEW, assignees, "");
			case APPROVE -> task.withWork(DONE, assignees, "");
			case RETURN -> {
				if (!validText(note, NOTE_LIMIT) || note.isBlank()) {
					throw new Rejected(Failure.INVALID);
				}
				yield task.withWork(IN_PROGRESS, assignees, note.strip());
			}
			case REOPEN -> task.withWork(assignees.isEmpty() ? OPEN : IN_PROGRESS, assignees, "");
			case ARCHIVE, RESTORE -> task.withArchived(action == Action.ARCHIVE);
		};
		commit(player, changed, action.name().toLowerCase(Locale.ROOT));
		return changed;
	}

	public Task assign(ServerPlayer player, UUID id, long revision, UUID target, String name, boolean add) {
		return updateAssignees(player, id, revision, add ? Map.of(target, name) : Map.of(), add ? Set.of() : Set.of(target));
	}

	public Task updateAssignees(ServerPlayer player, UUID id, long revision, Map<UUID, String> additions, Set<UUID> removals) {
		ensureWritable(player);
		Task task = current(player, id, revision);
		if (!canEdit(player, task)) {
			throw new Rejected(Failure.FORBIDDEN);
		}
		Map<UUID, String> assignees = new HashMap<>(task.assignees());
		removals.forEach(assignees::remove);
		additions.forEach(assignees::putIfAbsent);
		if (assignees.size() > MAX_ASSIGNEES) {
			throw new Rejected(Failure.LIMIT);
		}
		if (assignees.equals(task.assignees())) {
			return task;
		}
		Task changed = task.withWork(assignees.isEmpty() ? OPEN : IN_PROGRESS, assignees, task.reviewNote());
		String action = additions.isEmpty() ? "unassign " + removals : "assign " + additions.keySet();
		commit(player, changed, action);
		return changed;
	}

	private Task current(ServerPlayer player, UUID id, long revision) {
		Task task = get(id);
		if (task == null || !canSee(player, task)) {
			throw new Rejected(Failure.NOT_FOUND);
		}
		if (revision != task.revision()) {
			throw new Rejected(Failure.CONFLICT);
		}
		return task;
	}

	private int depth(Task task) {
		int depth = 1;
		while (task.parent() != null) {
			task = get(task.parent());
			depth++;
		}
		return depth;
	}

	private void ensureWritable(ServerPlayer player) {
		if (!available) {
			throw new Rejected(Failure.UNAVAILABLE);
		}
		if (!canRead(player)) {
			throw new Rejected(Failure.FORBIDDEN);
		}
		Long last = lastWrite.get(player.getUUID());
		if (last != null && System.nanoTime() - last < 500_000_000L) {
			throw new Rejected(Failure.WAIT);
		}
	}

	private static void validate(Task.Details details) {
		if (!validText(details.title(), TITLE_LIMIT) || details.title().isBlank()
				|| !validText(details.description(), DESCRIPTION_LIMIT) || !validText(details.criteria(), CRITERIA_LIMIT)
				|| details.deadline() < 0 || details.priority() < 0 || details.priority() > 9) {
			throw new Rejected(Failure.INVALID);
		}
	}

	public static boolean validText(String text, int length) {
		return text != null && text.length() <= length && text.codePoints()
				.noneMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT || c == '§');
	}

	private void remind(ServerPlayer player) {
		long now = System.currentTimeMillis();
		long overdue = tasks.values().stream().filter(task -> task.assignees().containsKey(player.getUUID())
				&& !root(task).archived() && task.isOverdue(now)).count();
		if (overdue > 0) {
			player.sendSystemMessage(formats.taskOverdueReminder.format(overdue));
		}
	}

	private boolean load() {
		if (Files.notExists(SAVE_PATH)) {
			return true;
		}
		try (var reader = Files.newBufferedReader(SAVE_PATH)) {
			SaveData data = Objects.requireNonNull(Essentials.GSON.fromJson(reader, SaveData.class));
			if (data.version() != VERSION || data.tasks().size() > MAX_TASKS || data.audit().size() > MAX_AUDIT) {
				throw new JsonParseException("Unsupported task board data");
			}
			Map<UUID, Task> loaded = new LinkedHashMap<>();
			for (Task task : data.tasks()) {
				validate(task.details());
				if (task.id() == null || task.status() == null || task.creator() == null || task.creatorName() == null
						|| task.reviewNote() == null || task.revision() < 1 || loaded.putIfAbsent(task.id(), task) != null) {
					throw new JsonParseException("Invalid task");
				}
			}
			for (Task task : loaded.values()) {
				for (int depth = 1; task.parent() != null; depth++) {
					task = loaded.get(task.parent());
					if (task == null || depth >= MAX_DEPTH) {
						throw new JsonParseException("Invalid task tree");
					}
				}
			}
			Deque<Audit> loadedAudit = new ArrayDeque<>(data.audit());
			tasks = loaded;
			audit = loadedAudit;
			return true;
		} catch (IOException | RuntimeException e) {
			Essentials.LOGGER.error("Could not load task board {}", SAVE_PATH, e);
			return false;
		}
	}

	private void commit(ServerPlayer player, Task task, String action) {
		Map<UUID, Task> nextTasks = new LinkedHashMap<>(tasks);
		nextTasks.put(task.id(), task);
		commit(player, nextTasks, List.of(audit(player, task, action)));
	}

	private static Audit audit(ServerPlayer player, Task task, String action) {
		return new Audit(System.currentTimeMillis(), player.getUUID(), player.getGameProfile().name(),
				task.id(), action, task.revision());
	}

	private void commit(ServerPlayer player, Map<UUID, Task> nextTasks, List<Audit> changes) {
		Deque<Audit> nextAudit = new ArrayDeque<>(audit);
		nextAudit.addAll(changes);
		while (nextAudit.size() > MAX_AUDIT) {
			nextAudit.removeFirst();
		}
		try {
			saveSnapshot(nextTasks, nextAudit);
		} catch (IOException | RuntimeException e) {
			Essentials.LOGGER.error("Could not save task board {}", SAVE_PATH, e);
			throw new Rejected(Failure.UNAVAILABLE);
		}
		tasks = nextTasks;
		audit = nextAudit;
		lastWrite.put(player.getUUID(), System.nanoTime());
	}

	private static void saveSnapshot(Map<UUID, Task> snapshot, Deque<Audit> history) throws IOException {
		Files.createDirectories(SAVE_PATH.getParent());
		Path temporary = Files.createTempFile(SAVE_PATH.getParent(), "tasks-", ".tmp");
		try {
			try (var writer = Files.newBufferedWriter(temporary)) {
				Essentials.GSON.toJson(new SaveData(VERSION, new ArrayList<>(snapshot.values()), List.copyOf(history)), writer);
			}
			Files.move(temporary, SAVE_PATH, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			try {
				Files.deleteIfExists(temporary);
			} catch (IOException e) {
				Essentials.LOGGER.warn("Could not remove temporary task board {}", temporary, e);
			}
		}
	}
}

package io.github.cavenightingale.essentials.gui;

import io.github.cavenightingale.essentials.commands.TaskCommand;
import io.github.cavenightingale.essentials.tasks.Task;
import io.github.cavenightingale.essentials.tasks.Task.Status;
import io.github.cavenightingale.essentials.tasks.TaskBoard;
import io.github.cavenightingale.essentials.tasks.TaskBoard.Action;
import io.github.cavenightingale.essentials.tasks.TaskBoard.Failure;
import io.github.cavenightingale.essentials.tasks.TaskBoard.Rejected;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class TaskMenu {
	private enum View {
		CLAIMABLE, MINE, PROJECTS, ARCHIVED
	}

	private record Filter(View view, String query, Status status) {}
	private record Fields(String title, String description, String criteria, String date, String priority, boolean claimable) {}

	private static final long ONE_DAY = 86_400_000L;
	private static final Comparator<Task> ORDER = Comparator
			.comparing((Task task) -> task.status() == Status.DONE)
			.thenComparingLong(task -> task.details().deadline() == 0 ? Long.MAX_VALUE : task.details().deadline())
			.thenComparing(Comparator.comparingInt((Task task) -> task.details().priority()).reversed())
			.thenComparing(task -> task.details().title(), String.CASE_INSENSITIVE_ORDER)
			.thenComparing(Task::id);

	private final PlayerMenu menu;
	private final ServerPlayer player;

	public TaskMenu(PlayerMenu menu, ServerPlayer player) {
		this.menu = menu;
		this.player = player;
	}

	public void open() {
		withBoard(board -> {
			MenuDialog page = new MenuDialog(MenuDialog.Screen.TASKS);
			long soon = System.currentTimeMillis() + ONE_DAY;
			List<Task> urgent = board.tasks().stream().filter(task -> task.assignees().containsKey(player.getUUID())
					&& !board.root(task).archived() && task.isOverdue(soon)).sorted(ORDER).toList();
			long claimable = board.tasks().stream().filter(board::isClaimable).count();
			if (!urgent.isEmpty()) {
				page.message(formats.taskUrgentCount.format(urgent.size()));
				for (Task task : urgent.stream().limit(3).toList()) {
					page.button(Component.literal(board.path(task, " › ")), () -> detail(task.id(), 0, this::open));
				}
			}
			page.button(formats.taskClaimableCount.format(claimable), () -> list(new Filter(View.CLAIMABLE, "", null), 0));
			page.button(formats.taskMine.format(), () -> list(new Filter(View.MINE, "", null), 0));
			page.button(formats.taskProjects.format(), () -> list(new Filter(View.PROJECTS, "", null), 0));
			if (TaskBoard.canPublish(player)) {
				page.button(formats.taskPublish.format(), () -> form(null, null, fields(null), this::open));
			}
			if (board.tasks().stream().anyMatch(task -> task.archived() && board.canSee(player, task))) {
				page.button(formats.taskArchived.format(), () -> list(new Filter(View.ARCHIVED, "", null), 0));
			}
			menu.show(page, formats.guiBackToMain.format(), menu::openMain);
		});
	}

	private void list(Filter filter, int pageIndex) {
		withBoard(board -> {
			MenuDialog page = new MenuDialog(viewTitle(filter.view()));
			String query = filter.query().toLowerCase(Locale.ROOT);
			List<Task> tasks = board.tasks().stream().filter(task -> board.canSee(player, task))
					.filter(task -> matchesView(board, task, filter.view(), !query.isEmpty() || filter.status() != null))
					.filter(task -> filter.status() == null || task.status() == filter.status())
					.filter(task -> board.path(task, " › ").toLowerCase(Locale.ROOT).contains(query))
					.sorted(ORDER).toList();
			int current = MenuDialog.pageIndex(pageIndex, tasks.size());
			Runnable back = () -> list(filter, current);
			boolean claimable = filter.view() == View.CLAIMABLE;
			if (claimable) {
				page.footerButton(formats.taskSearch.format(), () -> search(filter, back));
			}
			if (tasks.isEmpty()) {
				page.message(formats.taskEmpty.format());
			}
			if (!filter.query().isEmpty()) {
				page.message(formats.taskCurrentSearch.format(filter.query()));
			}
			if (filter.status() != null) {
				page.message(formats.taskCurrentStatus.format(filterStatus(filter.status()).getString()));
			}
			for (Task task : MenuDialog.pageEntries(tasks, current)) {
				Component label = formats.taskRow.format(task.details().title(), TaskCommand.status(task).getString());
				Component path = Component.literal(board.path(task, " › "));
				Runnable open = () -> detail(task.id(), 0, back);
				if (claimable) {
					page.link(label, path, open);
				} else {
					page.button(label, path, open);
				}
			}
			page.pagination(current, tasks.size(), index -> list(filter, index));
			if (!claimable) {
				page.button(formats.taskSearch.format(), () -> search(filter, back));
				if (filter.view() != View.ARCHIVED) {
					page.button(formats.taskFilter.format(), () -> filters(filter, back));
				}
			}
			menu.show(page, formats.taskBack.format(), this::open);
		});
	}

	private boolean matchesView(TaskBoard board, Task task, View view, boolean filtered) {
		boolean archived = board.root(task).archived();
		if (view == View.ARCHIVED) {
			return archived && (filtered || task.parent() == null);
		}
		return !archived && switch (view) {
			case CLAIMABLE -> board.isClaimable(task);
			case MINE -> task.assignees().containsKey(player.getUUID());
			case PROJECTS -> filtered || task.parent() == null;
			case ARCHIVED -> false;
		};
	}

	private void search(Filter filter, Runnable back) {
		MenuDialog page = new MenuDialog(formats.taskSearch.format());
		page.input("query", formats.taskSearchTitle.format(), TaskBoard.TITLE_LIMIT, filter.query());
		page.formButton(formats.taskApply.format(), "{query:\"$(query)\"}", data -> {
			String query = data.getStringOr("query", "");
			if (!TaskBoard.validText(query, TaskBoard.TITLE_LIMIT)) {
				TaskCommand.report(player, new Rejected(Failure.INVALID));
				return;
			}
			list(new Filter(filter.view(), query.strip(), filter.status()), 0);
		});
		menu.show(page, formats.taskBack.format(), back);
	}

	private void filters(Filter filter, Runnable back) {
		MenuDialog page = new MenuDialog(formats.taskFilter.format());
		page.footerButton(formats.taskClearStatusFilter.format(), () -> list(new Filter(filter.view(), filter.query(), null), 0));
		for (Status status : Status.values()) {
			page.link(filterStatus(status), () -> list(new Filter(filter.view(), filter.query(), status), 0));
		}
		menu.show(page, formats.taskBack.format(), back);
	}

	private void detail(UUID id, int childPage, Runnable back) {
		withTask(id, (board, task) -> {
			MenuDialog page = new MenuDialog(Component.literal(task.details().title()));
			Runnable refresh = () -> detail(id, childPage, back);
			page.message(formats.taskPath.format(board.path(task, " › ")));
			page.message(formats.taskStatusLine.format(TaskCommand.status(task).getString()));
			if (task.details().deadline() > 0) {
				var date = dateText(task.details().deadline());
				page.message((task.isOverdue(System.currentTimeMillis()) ? formats.taskOverdueLine : formats.taskDeadlineLine).format(date));
			}
			page.message(formats.taskPriorityLine.format(task.details().priority()));
			page.message(formats.taskManagerLine.format(playerName(board.root(task).creator(), board.root(task).creatorName())));
			if (!task.assignees().isEmpty()) {
				var names = task.assignees().entrySet().stream()
						.map(entry -> playerName(entry.getKey(), entry.getValue())).sorted(String.CASE_INSENSITIVE_ORDER).toList();
				page.message(formats.taskAssigneesLine.format(String.join("、", names)));
			}
			if (!task.details().description().isEmpty()) {
				page.message(formats.taskDescriptionLine.format(task.details().description()));
			}
			if (!task.details().criteria().isEmpty()) {
				page.message(formats.taskCriteriaLine.format(task.details().criteria()));
			}
			if (!task.reviewNote().isEmpty()) {
				page.message(formats.taskReviewNote.format(task.reviewNote()));
			}

			List<Task> children = board.children(id).stream().sorted(ORDER).toList();
			if (!children.isEmpty()) {
				int current = MenuDialog.pageIndex(childPage, children.size());
				page.message(formats.taskChildProgress.format(children.stream().filter(child -> child.status() == Status.DONE).count(), children.size()));
				for (Task child : MenuDialog.pageEntries(children, current)) {
					page.button(formats.taskRow.format(child.details().title(), TaskCommand.status(child).getString()),
							() -> detail(child.id(), 0, refresh));
				}
				page.pagination(current, children.size(), index -> detail(id, index, back));
			}
			if (board.canManage(player, task)) {
				page.button(formats.taskManage.format(), () -> manage(id, refresh));
			}
			for (Action action : List.of(Action.CLAIM, Action.LEAVE, Action.SUBMIT)) {
				addAction(page, board, task, action, refresh);
			}
			menu.show(page, formats.taskBack.format(), back);
		});
	}

	private void manage(UUID id, Runnable back) {
		withTask(id, (board, task) -> {
			if (!board.canManage(player, task)) {
				throw new Rejected(Failure.FORBIDDEN);
			}
			MenuDialog page = new MenuDialog(formats.taskManage.format());
			page.message(Component.literal(board.path(task, " › ")));
			if (board.canEdit(player, task)) {
				page.button(formats.taskEdit.format(), () -> form(task, null, fields(task), back));
				page.button(formats.taskAddChild.format(), () -> form(null, task, fields(null), back));
				page.button(formats.taskAssignments.format(), () -> assignments(id, 0, back));
			}
			for (Action action : List.of(Action.APPROVE, Action.RETURN, Action.REOPEN, Action.ARCHIVE, Action.RESTORE)) {
				addAction(page, board, task, action, back);
			}
			if (!page.hasButtons()) {
				page.message(formats.guiNoActions.format());
			}
			menu.show(page, formats.taskBack.format(), back);
		});
	}

	private void addAction(MenuDialog page, TaskBoard board, Task task, Action action, Runnable refresh) {
		if (!board.canAct(player, task, action)) {
			return;
		}
		if (action == Action.RETURN || action == Action.ARCHIVE) {
			page.button(actionLabel(action), () -> confirm(task, action, refresh));
		} else {
			page.button(actionLabel(action), () -> change(task, action, "", refresh));
		}
	}

	private void confirm(Task task, Action action, Runnable back) {
		MenuDialog page = new MenuDialog(actionLabel(action));
		page.message(Component.literal(task.details().title()));
		if (action == Action.RETURN) {
			page.input("note", formats.taskNoteInput.format(), TaskBoard.NOTE_LIMIT);
			page.formButton(actionLabel(action), "{note:\"$(note)\"}", data -> change(task, action, data.getStringOr("note", ""), back));
		} else {
			page.message(formats.taskArchivePrompt.format());
			page.button(actionLabel(action), () -> change(task, action, "", back));
		}
		menu.show(page, formats.taskBack.format(), back);
	}

	private void change(Task task, Action action, String note, Runnable refresh) {
		try {
			TaskCommand.board(player).act(player, task.id(), task.revision(), action, note);
			refresh.run();
		} catch (Rejected error) {
			TaskCommand.report(player, error);
			if (error.reason() != Failure.INVALID && error.reason() != Failure.WAIT) {
				refresh.run();
			}
		}
	}

	private void form(Task task, Task parent, Fields fields, Runnable back) {
		MenuDialog page = new MenuDialog((task == null && parent == null ? formats.taskPublish
				: task == null ? formats.taskAddChild : formats.taskEdit).format());
		if (task != null || parent != null) {
			page.message(Component.literal((task != null ? task : parent).details().title()));
		}
		page.input("title", formats.taskTitleInput.format(), TaskBoard.TITLE_LIMIT, fields.title());
		page.input("description", formats.taskDescriptionInput.format(), TaskBoard.DESCRIPTION_LIMIT, fields.description());
		page.input("criteria", formats.taskCriteriaInput.format(), TaskBoard.CRITERIA_LIMIT, fields.criteria());
		page.input("date", formats.taskDateInput.format(), 10, fields.date());
		page.input("priority", formats.taskPriorityInput.format(), 1, fields.priority());
		page.checkbox("claimable", formats.taskClaimableInput.format(), fields.claimable());
		page.footerButton(formats.taskSave.format(), "{title:\"$(title)\",description:\"$(description)\",criteria:\"$(criteria)\","
				+ "date:\"$(date)\",priority:\"$(priority)\",claimable:$(claimable)}", data -> saveForm(task, parent, data, back));
		menu.show(page, formats.taskBack.format(), back);
	}

	private void saveForm(Task task, Task parent, CompoundTag data, Runnable back) {
		Fields fields = new Fields(data.getStringOr("title", "").strip(), data.getStringOr("description", "").strip(),
				data.getStringOr("criteria", "").strip(), data.getStringOr("date", "").strip(),
				data.getStringOr("priority", "").strip(), data.getBooleanOr("claimable", false));
		try {
			TaskBoard board = TaskCommand.board(player);
			Task.Details details = parse(fields, task == null ? 0 : task.details().deadline());
			Task result = task == null ? board.create(player, parent == null ? null : parent.id(),
					parent == null ? 0 : parent.revision(), details) : board.edit(player, task.id(), task.revision(), details);
			if (task == null) {
				detail(result.id(), 0, back);
			} else {
				back.run();
			}
		} catch (Rejected error) {
			TaskCommand.report(player, error);
			if (error.reason() == Failure.CONFLICT) {
				reviewConflict(task, parent, fields, back);
			}
		}
	}

	private void reviewConflict(Task task, Task parent, Fields draft, Runnable back) {
		Task target = task == null ? parent : task;
		withTask(target.id(), (board, latest) -> {
			MenuDialog page = new MenuDialog(formats.taskConflict.format());
			page.button(formats.taskViewCurrent.format(), () -> detail(latest.id(), 0, () -> reviewConflict(task, parent, draft, back)));
			if (board.canEdit(player, latest)) {
				page.button(formats.taskKeepDraft.format(),
						() -> form(task == null ? null : latest, task == null ? latest : null, draft, back));
			}
			menu.show(page, formats.taskBack.format(), back);
		});
	}

	private static Task.Details parse(Fields fields, long currentDeadline) {
		try {
			if (fields.date().length() > 10 || fields.priority().length() > 1) {
				throw new Rejected(Failure.INVALID);
			}
			long date = currentDeadline;
			if (!fields.date().equals(dateText(currentDeadline))) {
				date = fields.date().isEmpty() ? 0 : LocalDate.parse(fields.date()).plusDays(1)
						.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
			}
			int priority = fields.priority().isEmpty() ? 0 : Integer.parseInt(fields.priority());
			return new Task.Details(fields.title(), fields.description(), fields.criteria(), date, priority, fields.claimable());
		} catch (DateTimeException | NumberFormatException error) {
			throw new Rejected(Failure.INVALID);
		}
	}

	private static Fields fields(Task task) {
		if (task == null) {
			return new Fields("", "", "", "", "0", false);
		}
		Task.Details details = task.details();
		return new Fields(details.title(), details.description(), details.criteria(), dateText(details.deadline()),
				Integer.toString(details.priority()), details.claimable());
	}

	private static String dateText(long deadline) {
		return deadline == 0 ? "" : Instant.ofEpochMilli(deadline - 1).atOffset(ZoneOffset.UTC).toLocalDate().toString();
	}

	private void assignments(UUID id, int pageIndex, Runnable back) {
		withTask(id, (board, task) -> {
			if (!board.canEdit(player, task)) {
				throw new Rejected(Failure.FORBIDDEN);
			}
			MenuDialog page = new MenuDialog(formats.taskAssignments.format());
			var assignees = task.assignees().entrySet().stream()
					.sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER)).toList();
			int current = MenuDialog.pageIndex(pageIndex, assignees.size());
			for (var entry : MenuDialog.pageEntries(assignees, current)) {
				String name = playerName(entry.getKey(), entry.getValue());
				page.button(formats.taskUnassign.format(name), () -> assign(task, entry.getKey(), name, false, current, back));
			}
			page.pagination(current, assignees.size(), index -> assignments(id, index, back));
			page.input("player", formats.taskPlayerInput.format(), 64);
			page.formButton(formats.taskAssign.format(), "{player:\"$(player)\"}", data -> {
				String name = data.getStringOr("player", "").strip();
				if (!TaskBoard.validText(name, 64)) {
					TaskCommand.report(player, new Rejected(Failure.INVALID));
					return;
				}
				var target = player.createCommandSourceStack().getServer().getPlayerList().getPlayerByName(name);
				if (target == null) {
					player.createCommandSourceStack().sendFailure(formats.taskPlayerNotFound.format());
					return;
				}
				assign(task, target.getUUID(), target.getGameProfile().name(), true, current, back);
			});
			menu.show(page, formats.taskBack.format(), back);
		});
	}

	private void assign(Task task, UUID target, String name, boolean add, int page, Runnable back) {
		try {
			TaskCommand.board(player).assign(player, task.id(), task.revision(), target, name, add);
			assignments(task.id(), page, back);
		} catch (Rejected error) {
			TaskCommand.report(player, error);
			if (error.reason() == Failure.CONFLICT) {
				assignments(task.id(), page, back);
			}
		}
	}

	private String playerName(UUID uuid, String savedName) {
		ServerPlayer online = player.createCommandSourceStack().getServer().getPlayerList().getPlayer(uuid);
		return online == null ? savedName : online.getGameProfile().name();
	}

	private void withBoard(Consumer<TaskBoard> action) {
		try {
			action.accept(TaskCommand.board(player));
		} catch (Rejected error) {
			TaskCommand.report(player, error);
			menu.openMain();
		}
	}

	private void withTask(UUID id, BiConsumer<TaskBoard, Task> action) {
		withBoard(board -> action.accept(board, TaskCommand.visibleTask(player, board, id)));
	}

	private static Component viewTitle(View view) {
		return switch (view) {
			case CLAIMABLE -> formats.taskClaimable.format();
			case MINE -> formats.taskMine.format();
			case PROJECTS -> formats.taskProjects.format();
			case ARCHIVED -> formats.taskArchived.format();
		};
	}

	private static Component filterStatus(Status status) {
		return switch (status) {
			case OPEN -> formats.taskWaiting.format();
			case IN_PROGRESS -> formats.taskInProgress.format();
			case IN_REVIEW -> formats.taskInReview.format();
			case DONE -> formats.taskDone.format();
		};
	}

	private static Component actionLabel(Action action) {
		return switch (action) {
			case CLAIM -> formats.taskClaim.format();
			case LEAVE -> formats.taskLeave.format();
			case SUBMIT -> formats.taskSubmit.format();
			case APPROVE -> formats.taskApprove.format();
			case RETURN -> formats.taskReturn.format();
			case REOPEN -> formats.taskReopen.format();
			case ARCHIVE -> formats.taskArchive.format();
			case RESTORE -> formats.taskRestore.format();
		};
	}
}

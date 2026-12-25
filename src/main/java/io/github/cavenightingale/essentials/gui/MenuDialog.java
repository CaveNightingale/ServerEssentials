package io.github.cavenightingale.essentials.gui;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import io.github.cavenightingale.essentials.EssentialsCommands;
import io.github.cavenightingale.essentials.utils.ServerTranslation;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.DialogListDialog;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.action.Action;
import net.minecraft.server.dialog.action.CommandTemplate;
import net.minecraft.server.dialog.action.ParsedTemplate;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.input.BooleanInput;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class MenuDialog {
	private static final int PAGE_SIZE = 8;
	private static final int BUTTON_WIDTH = 145;

	public enum Screen {
		MAIN("main", text -> text.guiMain),
		LOCATIONS("locations", text -> text.guiLocations),
		SET_HOME("set_home", text -> text.guiSetPrivateLocation),
		DELETE_HOME("delete_home", text -> text.guiDeletePrivateLocation),
		CONFIRM_DELETE_HOME("confirm_delete_home", text -> text.guiDeletePrivateLocation),
		TRANSFERS("transfers", text -> text.guiTransfers),
		TRANSFER_TARGET("transfer_target", text -> text.guiTransfers),
		INVENTORIES("inventories", text -> text.guiInventories),
		SERVERS("servers", text -> text.guiOtherServers),
		TASKS("tasks", text -> text.guiTasks),
		UTILITIES("utilities", text -> text.guiUtilities),
		MANUAL("manual", text -> text.guiManual);

		private final String commandName;
		private final Function<ServerTranslation, ServerTranslation.Node> title;

		private Screen(String commandName, Function<ServerTranslation, ServerTranslation.Node> title) {
			this.commandName = commandName;
			this.title = title;
		}

		public String commandName() {
			return commandName;
		}

		public Component title() {
			return title.apply(formats).format();
		}
	}

	private final String token = UUID.randomUUID().toString();
	private final Component title;
	private final List<Consumer<CompoundTag>> callbacks = new ArrayList<>();
	private final List<FormAction> buttons = new ArrayList<>();
	private final List<DialogBody> body = new ArrayList<>();
	private final List<Input> inputs = new ArrayList<>();
	private final List<FormAction> links = new ArrayList<>();
	private final List<Component> messages = new ArrayList<>();
	private FormAction footer;
	private FormAction back;

	public record FormAction(ActionButton button, BiConsumer<ServerPlayer, CompoundTag> handler) {
		public String label() {
			String label = button.button().label().getString();
			return button.button().tooltip().map(Component::getString)
					.filter(tooltip -> !tooltip.isBlank()).map(tooltip -> label + "\n" + tooltip).orElse(label);
		}
	}

	public MenuDialog(Screen screen) {
		this(screen.title());
	}

	public MenuDialog(Component title) {
		this.title = title;
	}

	public boolean hasButtons() {
		return !buttons.isEmpty();
	}

	public void message(Component contents) {
		body.add(new PlainMessage(contents, 290));
		messages.add(contents);
	}

	public void link(Component label, Runnable handler) {
		link(label, null, handler);
	}

	public void link(Component label, Component tooltip, Runnable handler) {
		ClickEvent click = callback(ignored -> handler.run());
		links.add(new FormAction(actionButton(label, tooltip, new StaticAction(click)), (player, form) -> handler.run()));
		var text = label.copy().withStyle(ChatFormatting.AQUA, ChatFormatting.UNDERLINE)
				.withStyle(style -> style.withClickEvent(click));
		if (tooltip != null) {
			text.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(tooltip)));
		}
		body.add(new PlainMessage(text, 290));
	}

	public void input(String key, Component label, int maxLength) {
		input(key, label, maxLength, "");
	}

	public void input(String key, Component label, int maxLength, String initial) {
		inputs.add(new Input(key, new TextInput(200, label, true, initial, maxLength, Optional.empty())));
	}

	public void checkbox(String key, Component label, boolean initial) {
		inputs.add(new Input(key, new BooleanInput(label, initial, "true", "false")));
	}

	public void button(Component label, Runnable action) {
		button(label, null, action);
	}

	public void button(Component label, Component tooltip, Runnable action) {
		buttons.add(action(label, tooltip, null, ignored -> action.run()));
	}

	public void commandButton(Component label, String command) {
		buttons.add(new FormAction(actionButton(label, null, runCommand(command)), (player, ignored) -> {
			PlayerMenu menu = PlayerMenu.active(player);
			if (menu == null) {
				return;
			}
			String root = Commands.trimOptionalPrefix(command).split(" ", 2)[0];
			if (EssentialsCommands.commandRoot(player.level().getServer()).getChild(root) == null) {
				menu.showCopyableText(label, formats.guiCopyCommand.format(), command, () -> PlayerMenu.openQuick(player));
				return;
			}
			menu.close();
			menu.execute(command);
		}));
	}

	public void formButton(Component label, String arguments, Consumer<CompoundTag> action) {
		buttons.add(action(label, null, arguments, action));
	}

	public void footerButton(Component label, Runnable handler) {
		footerButton(label, null, ignored -> handler.run());
	}

	public void footerButton(Component label, String arguments, Consumer<CompoundTag> handler) {
		footer = action(label, null, arguments, handler);
	}

	public void back(Component label, Runnable goBack) {
		back = action(label, null, null, ignored -> goBack.run());
	}

	public boolean click(String page, int button, CompoundTag form) {
		if (!token.equals(page) || button < 0 || button >= callbacks.size()) {
			return false;
		}
		callbacks.get(button).accept(form);
		return true;
	}

	private FormAction action(Component label, Component tooltip, String arguments, Consumer<CompoundTag> handler) {
		ClickEvent.RunCommand click = callback(handler);
		Action action = arguments == null ? new StaticAction(click)
				: new CommandTemplate(ParsedTemplate.CODEC.parse(JsonOps.INSTANCE, new JsonPrimitive(click.command() + " " + arguments)).getOrThrow());
		return new FormAction(actionButton(label, tooltip, action), (player, form) -> handler.accept(form));
	}

	private ClickEvent.RunCommand callback(Consumer<CompoundTag> handler) {
		String command = "/serveressentials gui action " + token + " " + callbacks.size();
		callbacks.add(handler);
		return new ClickEvent.RunCommand(command);
	}

	private static Action runCommand(String command) {
		return new StaticAction(new ClickEvent.RunCommand(command));
	}

	public static int pageIndex(int index, int size) {
		return Math.clamp(index, 0, (size - 1) / PAGE_SIZE);
	}

	public static <T> List<T> pageEntries(List<T> entries, int page) {
		int start = page * PAGE_SIZE;
		return entries.subList(start, Math.min(start + PAGE_SIZE, entries.size()));
	}

	public void pagination(int index, int size, IntConsumer show) {
		if (size > PAGE_SIZE) {
			message(formats.guiPageNumber.format(index + 1, (size - 1) / PAGE_SIZE + 1));
		}
		if (index > 0) {
			paginationButton(formats.guiPreviousPage.format(), () -> show.accept(index - 1));
		}
		if ((index + 1) * PAGE_SIZE < size) {
			paginationButton(formats.guiNextPage.format(), () -> show.accept(index + 1));
		}
	}

	private void paginationButton(Component label, Runnable handler) {
		if (footer == null) {
			button(label, handler);
		} else {
			link(label, handler);
		}
	}

	public Dialog build() {
		return build(DialogAction.NONE);
	}

	public Dialog build(DialogAction afterAction) {
		CommonDialogData common = common(title, afterAction, List.copyOf(body), List.copyOf(inputs));
		if (footer != null) {
			if (!buttons.isEmpty() || back == null) {
				throw new IllegalStateException("Two footer buttons require a back action and no body buttons");
			}
			// Vanilla invokes the right footer button on Escape.
			return new ConfirmationDialog(common, footer.button(), back.button());
		}
		if (buttons.isEmpty()) {
			return back == null ? new DialogListDialog(common, HolderSet.direct(List.of()), Optional.empty(), 1, BUTTON_WIDTH)
					: new NoticeDialog(common, back.button());
		}
		return new MultiActionDialog(common, buttons.stream().map(FormAction::button).toList(),
				Optional.ofNullable(back).map(FormAction::button), 2);
	}

	public boolean sendBedrock(ServerPlayer player, Consumer<Runnable> onResponse, Runnable onClose) {
		List<FormAction> actions = new ArrayList<>(links);
		actions.addAll(buttons);
		if (footer != null) {
			actions.add(footer);
		}
		if (back != null) {
			actions.add(back);
		}
		return BedrockForms.send(player, title, messages, List.copyOf(inputs), actions, back, onResponse, onClose);
	}

	private static CommonDialogData common(Component title, DialogAction afterAction, List<DialogBody> body, List<Input> inputs) {
		return new CommonDialogData(title, Optional.empty(), true, false, afterAction, body, inputs);
	}

	private static ActionButton actionButton(Component label, Component tooltip, Action action) {
		return new ActionButton(new CommonButtonData(label, Optional.ofNullable(tooltip), BUTTON_WIDTH), Optional.ofNullable(action));
	}
}

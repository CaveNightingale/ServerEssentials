package io.github.cavenightingale.essentials.commands;

import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;

import static io.github.cavenightingale.essentials.Essentials.LOGGER;
import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import io.github.cavenightingale.essentials.gui.ManualMenu;
import io.github.cavenightingale.essentials.gui.PlayerMenu;
import io.github.cavenightingale.essentials.text.TextCompiler;
import io.github.cavenightingale.essentials.text.TextLibrary;
import io.github.cavenightingale.essentials.text.TextLibrary.Link;
import io.github.cavenightingale.essentials.text.TextLike;
import io.github.cavenightingale.essentials.text.TextRuntime;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

public class ManCommand {
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("man")
				.executes(ctx -> execMan(null, ctx.getSource(), null))
				.then(entryArgument().executes(ctx -> execMan(StringArgumentType.getString(ctx, "entry"), ctx.getSource(), null))));
		dispatcher.register(Commands.literal("manview").requires(opLevel(2))
				.then(Commands.argument("text", StringArgument.greedyString()).executes(s -> execManView(StringArgumentType.getString(s, "text"), s.getSource()))));
	}

	public static RequiredArgumentBuilder<CommandSourceStack, String> entryArgument() {
		return Commands.argument("entry", StringArgument.string()).suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> suggestManPage(ctx, builder)));
	}

	private static final Path MANPAGES = Path.of("config/Essentials/manpages");
	private static final Pattern ENTRY_REGEX = Pattern.compile("[a-z0-9|.]*");

	private record ManualPage(String entry, List<Component> lines, List<Link> links) {}

	public static boolean hasHomePage() {
		return Files.isRegularFile(MANPAGES.resolve("_index.txt"));
	}

	public static int openInMenu(@Nullable String entry, CommandSourceStack source, PlayerMenu menu) {
		return execMan(entry, source, menu);
	}

	private static int execMan(@Nullable String entry, @NotNull CommandSourceStack src, @Nullable PlayerMenu menu) {
		String wantedEntry = entry == null ? "" : entry;
		if (!ENTRY_REGEX.matcher(wantedEntry).matches() || wantedEntry.startsWith(".")) {
			src.sendFailure(formats.manIllegalPath.format());
			if (menu != null) {
				menu.restoreBedrockManual();
			}
			return 1;
		}

		long request = menu == null ? 0 : menu.beginManualRequest();
		Entity sourceEntity = src.getEntity();
		TextLike reader = sourceEntity == null ? TextLike.string("anonymous") : TextLike.entity(sourceEntity);
		String pageCommand = menu == null ? "/man" : GuiCommand.MANUAL_COMMAND;
		boolean collectLinks = menu != null && menu.isBedrock();
		CompletableFuture.supplyAsync(() -> readPage(wantedEntry, reader, pageCommand, collectLinks)).whenComplete((page, error) ->
				src.getServer().execute(() -> {
					if (menu != null && !menu.canShowManual(request, entry != null)) {
						return;
					}
					if (error != null || page == null) {
						if (error != null) {
							pageFailed(src, wantedEntry, error);
						} else {
							src.sendFailure(formats.manNotFound.format());
						}
						if (menu != null) {
							menu.restoreBedrockManual();
						}
					} else if (menu != null) {
						ManualMenu.show(menu, page.entry(), page.lines(), page.links());
					} else {
						sendToChat(src, page.lines());
					}
				}));
		return 1;
	}

	private static @Nullable ManualPage readPage(String entry, TextLike reader, String pageCommand, boolean collectLinks) {
		Path directory = MANPAGES.resolve(entry.replace('.', '/'));
		String file = "_index.txt";
		while (directory.startsWith(MANPAGES)) {
			Path path = directory.resolve(file);
			if (Files.isRegularFile(path)) {
				try {
					String shown = MANPAGES.relativize(directory).toString().replace(directory.getFileSystem().getSeparator(), ".");
					List<Link> links = new ArrayList<>();
					Consumer<Link> collect = collectLinks ? links::add : null;
					TextRuntime env = new TextRuntime().applyModifier(child -> TextLibrary.openStyles(child, collect),
							TextLibrary::openPages, child -> {
						TextLibrary.openLinks(child, pageCommand, collect);
						child.putVar("wantedEntry", TextLike.string(entry));
						child.putVar("shownEntry", TextLike.string(shown));
						child.putVar("sourceEntity", reader);
					});
					String content = Files.readString(path, StandardCharsets.UTF_8);
					List<Component> lines = TextCompiler.compile(content).execute(env, null).toLines();
					return new ManualPage(shown, lines, List.copyOf(links));
				} catch (IOException | TextRuntime.TextRuntimeException | TextCompiler.TextSyntaxException e) {
					throw new CompletionException(e);
				}
			}
			directory = directory.getParent();
			file = "_notfound.txt";
		}
		return null;
	}

	private static void pageFailed(CommandSourceStack src, String entry, Throwable cause) {
		src.sendFailure(formats.manFailed.format());
		LOGGER.info("failed to load page " + entry, cause);
	}

	private static CompletableFuture<Suggestions> suggestManPage(final CommandContext<?> context, final SuggestionsBuilder builder) {
		return builder.buildFuture();
	}

	private static int execManView(String text, CommandSourceStack src) {
		try {
			TextRuntime env = new TextRuntime().applyModifier(TextLibrary::openStyles, TextLibrary::openPages, TextLibrary::openLinks);
			sendToChat(src, TextCompiler.compile(text).execute(env, null).toLines());
		} catch (TextRuntime.TextRuntimeException | TextCompiler.TextSyntaxException ex) {
			src.sendFailure(Component.literal(ex.getMessage()));
			LOGGER.info("failed to execute command", ex);
		}
		return 1;
	}

	private static void sendToChat(CommandSourceStack source, List<Component> lines) {
		for (Component line : lines) {
			source.sendSuccess(() -> line, false);
		}
	}
}

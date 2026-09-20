package io.github.cavenightingale.essentials.commands;

import static io.github.cavenightingale.essentials.Essentials.LOGGER;
import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import io.github.cavenightingale.essentials.utils.text.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

public class ManCommand {
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("man").executes(s -> execMan(null, s.getSource(), "_index"))
				.then(Commands.argument("entry", StringArgumentType.string()).suggests(ManCommand::suggestManPage).executes(s -> execMan(StringArgumentType.getString(s, "entry"), s.getSource(), "_index"))));
		dispatcher.register(Commands.literal("manview").requires(opLevel(2))
				.then(Commands.argument("text", StringArgumentType.greedyString()).executes(s -> execManView(StringArgumentType.getString(s, "text"), s.getSource()))));
	}

	final static Pattern ENTRY_REGEX = Pattern.compile("^[a-z|0-9|\\\\.]*$");

	static boolean hasManPage() {
		return false;
	}

	static int execMan(@Nullable String entry, @NotNull CommandSourceStack src, String index) {
		CompletableFuture.runAsync(() -> {
			String actualEntry = entry;
			String actualIndex = index;
			if(actualEntry == null) {
				actualEntry = "";
			}
			if(!ENTRY_REGEX.matcher(actualEntry).matches() || actualEntry.startsWith(".")) {
				src.sendFailure(formats.manIllegalPath.format());
			} else {
				actualEntry = "/" + actualEntry.replace('.', '/');
				while(true) {
					Path path = Path.of("config/Essentials/manpages", actualEntry, actualIndex + ".txt");
					if(path.toFile().isFile()) {
						try(InputStream stream = new BufferedInputStream(new FileInputStream(path.toFile()))) {
							String shownEntry = actualEntry.substring(1).replace('/', '.');
							Entity sourceEntity = src.getEntity();
							TextRuntime env = new TextRuntime().applyModifier(TextLibrary::openStyles, TextLibrary::openPages, child -> {
								child.putVar("wantedEntry", TextLike.string(entry));
								child.putVar("shownEntry", TextLike.string(shownEntry));
								child.putVar("sourceEntity", sourceEntity != null ? TextLike.entity(sourceEntity) : TextLike.string("anonymous"));
							});
							List<Component> lines = TextCompiler.compile(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).execute(env, null).toLines();
							for(Component line : lines) {
								src.sendSuccess(() -> line, false);
							}
						} catch(IOException | TextRuntime.TextRuntimeException | TextCompiler.TextSyntaxException ex) {
							src.sendFailure(formats.manFailed.format());
							LOGGER.info("failed to load page " + actualEntry, ex);
						}
						return;
					} else {
						Path parent = Path.of(actualEntry).getParent();
						if(parent == null) {
							src.sendFailure(formats.manNotFound.format());
							return;
						} else {
							actualEntry = parent.toString();
							actualIndex = "_notfound";
						}
					}
				}
			}
		});
		return 1;
	}

	static CompletableFuture<Suggestions> suggestManPage(final CommandContext<CommandSourceStack> context, final SuggestionsBuilder builder) {
		return builder.buildFuture();
	}

	static int execManView(String text, CommandSourceStack src) {
		try {
			TextRuntime env = new TextRuntime().applyModifier(TextLibrary::openStyles, TextLibrary::openPages);
			List<Component> lines = TextCompiler.compile(text).execute(env, null).toLines();
			for(Component line : lines) {
				src.sendSuccess(() -> line, false);
			}
		} catch(TextRuntime.TextRuntimeException | TextCompiler.TextSyntaxException ex) {
			src.sendFailure(Component.literal(ex.getMessage()));
			LOGGER.info("failed to execute command", ex);
		}
		return 1;
	}
}

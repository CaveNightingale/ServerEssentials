package io.github.cavenightingale.essentials.text;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.net.URI;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.ItemStackTemplate;
import org.jetbrains.annotations.Nullable;

public class TextLibrary {
	public record Link(Component label, ClickEvent action) {
		public @Nullable String value() {
			return switch (action) {
				case ClickEvent.OpenUrl url -> url.uri().toString();
				case ClickEvent.RunCommand command -> command.command();
				case ClickEvent.SuggestCommand command -> command.command();
				case ClickEvent.CopyToClipboard copy -> copy.value();
				default -> null;
			};
		}
	}

	public static void openStyles(TextRuntime runtime) {
		openStyles(runtime, null);
	}

	public static void openStyles(TextRuntime runtime, @Nullable Consumer<Link> links) {
		runtime.put("translate", (env, cb, args) -> TextLike.text(Component.translatable(env.invoke(cb).toString())));
		runtime.put("color", (env, cb, args) -> {
			if (args.length != 1) {
				throw new TextRuntime.TextRuntimeException("Too many or too few arguments for \\color(color){}");
			}
			TextColor color = TextColor.parseColor(env.invoke(args[0]).toString().trim()).result()
					.orElseThrow(() -> new TextRuntime.TextRuntimeException("Invalid color"));
			return env.invoke(cb).apply(t -> t.withStyle(s -> s.withColor(color)));
		});
		runtime.put("format", (env, cb, args) -> {
			TextLike result = env.invoke(cb);
			for (TextFunction arg : args) {
				switch (env.invoke(arg).toString().trim()) {
					case "obfuscated" -> result.apply(t -> t.withStyle(ChatFormatting.OBFUSCATED));
					case "bold" -> result.apply(t -> t.withStyle(ChatFormatting.BOLD));
					case "strikethrough" -> result.apply(t -> t.withStyle(ChatFormatting.STRIKETHROUGH));
					case "underline" -> result.apply(t -> t.withStyle(ChatFormatting.UNDERLINE));
					case "italic" -> result.apply(t -> t.withStyle(ChatFormatting.ITALIC));
					default -> throw new TextRuntime.TextRuntimeException("Unknown formatting");
				}
			}
			return result;
		});
		// put all the formatting characters
		for (char code : "0123456789abcdefklmnor".toCharArray()) {
			ChatFormatting formatting = ChatFormatting.getByCode(code);
			runtime.put(String.valueOf(code), (env, cb, args) -> env.invoke(cb).apply(t -> t.withStyle(formatting)));
		}
		// click events
		for (ClickEvent.Action clickAction : ClickEvent.Action.values()) {
			runtime.put(clickAction.getSerializedName(), (env, cb, args) -> {
				if (args.length != 1) {
					throw new TextRuntime.TextRuntimeException(
							"Too many or too few arguments for \\" + clickAction.getSerializedName() + "(value){}");
				}
				String value = env.invoke(args[0]).toString();
				ClickEvent event = switch (clickAction) {
					case OPEN_URL -> new ClickEvent.OpenUrl(URI.create(value));
					case OPEN_FILE -> new ClickEvent.OpenFile(value);
					case RUN_COMMAND -> new ClickEvent.RunCommand(value);
					case SUGGEST_COMMAND -> new ClickEvent.SuggestCommand(value);
					case CHANGE_PAGE -> new ClickEvent.ChangePage(Integer.parseInt(value));
					case COPY_TO_CLIPBOARD -> new ClickEvent.CopyToClipboard(value);
					default -> throw new TextRuntime.TextRuntimeException("Unsupported click action " + clickAction.getSerializedName());
				};
				return attachLink(env.invoke(cb), event, links);
			});
		}
		// hover events
		runtime.put("hover_text", (env, cb, args) -> {
			if (args.length != 1) {
				throw new TextRuntime.TextRuntimeException("Too many or too few arguments for \\hover_text(value){}");
			}
			Component text = env.invoke(args[0]).toText();
			return env.invoke(cb)
					.apply(t -> t.withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(text))));
		});
		runtime.put("hover_entity", (env, cb, args) -> {
			if (args.length != 1) {
				throw new TextRuntime.TextRuntimeException("Too many or too few arguments for \\hover_entity(value){}");
			}
			if (env.invoke(args[0]) instanceof TextLike.EntityTextLike entity) {
				return env.invoke(cb).apply(t -> t.withStyle(
						s -> s.withHoverEvent(new HoverEvent.ShowEntity(entity.content()))));
			} else {
				throw new TextRuntime.TextRuntimeException("The value of hover_entity must be entity");
			}
		});
		runtime.put("hover_item", (env, cb, args) -> {
			if (args.length != 1) {
				throw new TextRuntime.TextRuntimeException("Too many or too few arguments for \\hover_entity(value){}");
			}
			if (env.invoke(args[0]) instanceof TextLike.ItemStackTextLike item) {
				return env.invoke(cb).apply(t -> t.withStyle(
						s -> s.withHoverEvent(new HoverEvent.ShowItem(ItemStackTemplate.fromNonEmptyStack(item.stack())))));
			} else {
				throw new TextRuntime.TextRuntimeException("The value of hover_item must be entity");
			}
		});
	}

	public static void openPages(TextRuntime runtime) {
		runtime.putVar("line", TextLike.string("\n"));
		runtime.putVar("page", TextLike.string("\f"));
		runtime.putVar("i", TextLike.string("\n"));
		runtime.putVar("p", TextLike.string("\f"));
	}

	public static void openLinks(TextRuntime runtime) {
		openLinks(runtime, "/man");
	}

	public static void openLinks(TextRuntime runtime, String pageCommand) {
		openLinks(runtime, pageCommand, null);
	}

	public static void openLinks(TextRuntime runtime, String pageCommand, @Nullable Consumer<Link> links) {
		runtime.put("see", (env, cb, args) -> {
			if (args.length != 1) {
				throw new TextRuntime.TextRuntimeException("Expected one argument for \\see(entry){}");
			}
			String entry = env.invoke(args[0]).toString().trim();
			String command = entry.isEmpty() ? pageCommand : pageCommand + " " + StringArgumentType.escapeIfRequired(entry);
			return attachLink(env.invoke(cb), new ClickEvent.RunCommand(command), links);
		});
		runtime.put("url", (env, cb, args) -> openWebLink(env, cb, args, links));
	}

	private static TextLike openWebLink(TextRuntime env, TextFunction content, TextFunction[] args,
			@Nullable Consumer<Link> links) throws TextRuntime.TextRuntimeException {
		if (args.length != 1) {
			throw new TextRuntime.TextRuntimeException("Expected one argument for \\url(https://...){}");
		}
		URI uri;
		try {
			uri = URI.create(env.invoke(args[0]).toString().trim());
		} catch (IllegalArgumentException ex) {
			throw new TextRuntime.TextRuntimeException("Invalid URL for \\url");
		}
		if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())) || uri.getRawAuthority() == null) {
			throw new TextRuntime.TextRuntimeException("Expected an HTTP or HTTPS URL for \\url");
		}
		return attachLink(env.invoke(content), new ClickEvent.OpenUrl(uri), links);
	}

	private static TextLike attachLink(TextLike contents, ClickEvent action, @Nullable Consumer<Link> links) {
		if (links != null) {
			links.accept(new Link(contents.toText(), action));
		}
		return contents.apply(text -> text.withStyle(style -> style.withClickEvent(action)));
	}
}

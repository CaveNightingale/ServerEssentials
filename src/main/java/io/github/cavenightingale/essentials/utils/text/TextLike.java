package io.github.cavenightingale.essentials.utils.text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import net.minecraft.nbt.StringTagVisitor;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TextComponentTagVisitor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.HoverEvent.EntityTooltipInfo;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

public interface TextLike {
	MutableComponent toText();

	default TextLike apply(Function<MutableComponent, MutableComponent> func) {
		return text(func.apply(toText()));
	}

	/**
	 * This method returns a list of lines, each line is a Text
	 * TODO: testing required
	 */
	default List<Component> toLines() {
		List<Component> flatten = new ArrayList<>();
		flat(flatten, toText(), Style.EMPTY);
		List<List<Component>> lines = split(flatten, "[\n|\f]");
		List<Component> result = new ArrayList<>();
		for (List<Component> line : lines) {
			MutableComponent root = Component.literal("");
			for (Component t : line) {
				root.append(t);
			}
			result.add(root);
		}
		return result;
	}

	/**
	 * This method returns a list of pages
	 * TODO: testing required
	 */
	default List<List<Component>> toPages() {
		List<Component> flatten = new ArrayList<>();
		flat(flatten, toText(), Style.EMPTY);
		List<List<Component>> result = new ArrayList<>();
		for (List<Component> page : split(flatten, "\f")) {
			List<Component> roots = new ArrayList<>();
			for (List<Component> line : split(page, "\f")) {
				MutableComponent root = Component.literal("");
				for (Component t : line) {
					root.append(t);
				}
				roots.add(root);
			}
			result.add(roots);
		}
		return result;
	}

	/**
	 * This class represent a raw string
	 */
	record StringTextLike(String string) implements TextLike {
		@Override
		public MutableComponent toText() {
			return Component.literal(string);
		}

		@Override
		public String toString() {
			return string;
		}
	}

	/**
	 * This class represent entity information that can be used in hover event
	 */
	record EntityTextLike(EntityTooltipInfo content) implements TextLike {
		@Override
		public MutableComponent toText() {
			return content.name.map(Component::copy).orElseGet(() -> content.type.getDescription().copy());
		}

		@Override
		public String toString() {
			return content.name.map(Component::getString).orElseGet(() -> content.type.getDescription().getString());
		}

		@Nullable
		public Entity getEntity(MinecraftServer server) {
			for (ServerLevel world : server.getAllLevels()) {
				Entity entity = world.getEntity(content.uuid);
				if (entity != null) {
					return entity;
				}
			}
			return null;
		}

		public boolean isPresent(MinecraftServer server) {
			return getEntity(server) != null;
		}
	}
	/**
	 * This class represent itemstack information that can be used in hover event
	 */
	record ItemStackTextLike(ItemStack stack) implements TextLike {
		@Override
		public MutableComponent toText() {
			MutableComponent text = stack.getHoverName().copy();
			return stack.getCount() == 1 ? text
					: text.append("*" + stack.getCount())
							.withStyle(s -> s.withHoverEvent(new HoverEvent.ShowItem(ItemStackTemplate.fromNonEmptyStack(stack))));
		}

		@Override
		public String toString() {
			return toText().getString();
		}
	}

	/**
	 * This class represent an already-generated Text
	 */
	record TextTextLike(Component text) implements TextLike {
		@Override
		public MutableComponent toText() {
			return text.copy();
		}

		@Override
		public String toString() {
			return text.getString();
		}
	}

	/**
	 * Used to hold nbt
	 */
	record NbtTextLike(Tag nbt) implements TextLike {
		@Override
		public MutableComponent toText() {
			return new TextComponentTagVisitor("").visit(nbt).copy();
		}

		@Override
		public String toString() {
			StringTagVisitor visitor = new StringTagVisitor();
			nbt.accept(visitor);
			return visitor.build();
		}
	}

	/**
	 * This method return a TextLike to Text
	 * 
	 * @param text the text
	 * @return a view of the text
	 */
	static StringTextLike string(String text) {
		return new StringTextLike(text);
	}

	static EntityTextLike entity(EntityTooltipInfo content) {
		return new EntityTextLike(content);
	}

	static EntityTextLike entity(Entity entity) {
		return entity(new EntityTooltipInfo(entity.getType(), entity.getUUID(), entity.getDisplayName()));
	}

	static TextTextLike text(Component text) {
		return new TextTextLike(text);
	}

	static NbtTextLike nbt(Tag element) {
		return new NbtTextLike(element);
	}

	private static void flat(List<Component> list, Component text, Style parent) {
		MutableComponent self = text.plainCopy();
		Style thisStyle = text.getStyle().applyTo(parent);
		if (!(self.getContents() instanceof PlainTextContents literal && literal.text().isEmpty())) {
			self.setStyle(thisStyle);
			list.add(self);
		}
		for (Component sibling : text.getSiblings()) {
			flat(list, sibling, thisStyle);
		}
	}

	private static List<List<Component>> split(List<Component> texts, String seq) {
		ArrayList<List<Component>> result = new ArrayList<>();
		ArrayList<Component> buffer = new ArrayList<>();
		for (Component text : texts) {
			if (text.getContents() instanceof PlainTextContents literal && literal.text().matches(seq)) {
				String[] lines = literal.text().split(seq, Integer.MAX_VALUE);
				buffer.add(Component.literal(lines[0]).setStyle(text.getStyle()));
				for (int i = 1; i < lines.length; i++) {
					result.add(buffer);
					buffer = new ArrayList<>();
					buffer.add(Component.literal(lines[i]).setStyle(text.getStyle()));
				}
			} else {
				buffer.add(text);
			}
		}
		if (!buffer.isEmpty()) {
			result.add(buffer);
		}
		return result;
	}
}

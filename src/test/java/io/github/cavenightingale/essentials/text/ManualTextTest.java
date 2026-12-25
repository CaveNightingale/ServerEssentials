package io.github.cavenightingale.essentials.text;

import io.github.cavenightingale.essentials.text.TextLibrary.Link;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class ManualTextTest {
	public ManualTextTest() {}

	@BeforeAll
	public static void bootstrapMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	public void collectsEachRenderedLinkAndRetainsInlineClickEvents() throws Exception {
		List<Link> links = new ArrayList<>();
		TextRuntime runtime = new TextRuntime().applyModifier(TextLibrary::openStyles, TextLibrary::openPages,
				env -> TextLibrary.openLinks(env, "/serveressentials gui man", links::add));
		List<Component> lines = TextCompiler.compile("""
				Intro | help\\line{}
				\\see(locations){\\l{Locations}}\\line{}
				\\url(https://example.com/help){Website} / \\url(https://example.com/help){Website}\\line{}
				""").execute(runtime, null).toLines();

		assertEquals(List.of("Intro | help", "Locations", "Website / Website", ""),
				lines.stream().map(Component::getString).toList());
		assertEquals(List.of("Locations", "Website", "Website"), links.stream().map(link -> link.label().getString()).toList());
		assertEquals(List.of("/serveressentials gui man locations", "https://example.com/help", "https://example.com/help"),
				links.stream().map(Link::value).toList());
		assertInstanceOf(ClickEvent.RunCommand.class, links.getFirst().action());
		assertInstanceOf(ClickEvent.OpenUrl.class, links.get(1).action());
		assertTrue(lines.get(1).visitUnbounded((style, text) ->
				text.equals("Locations") ? Optional.of(style.isBold()) : Optional.empty(), Style.EMPTY).orElseThrow());
		assertEquals(links.getFirst().action(), lines.get(1).visitUnbounded((style, text) ->
				Optional.ofNullable(style.getClickEvent()), Style.EMPTY).orElseThrow());
	}

	@Test
	public void chatLinksKeepTheirOriginalInlineActions() throws Exception {
		TextRuntime runtime = new TextRuntime().applyModifier(TextLibrary::openStyles, TextLibrary::openPages, TextLibrary::openLinks);
		List<Component> lines = TextCompiler.compile("\\see(locations){Locations}").execute(runtime, null).toLines();
		assertEquals(List.of("Locations"), lines.stream().map(Component::getString).toList());
		assertEquals(new ClickEvent.RunCommand("/man locations"), lines.getFirst().visitUnbounded(
				(style, text) -> Optional.ofNullable(style.getClickEvent()), Style.EMPTY).orElseThrow());
	}

	@Test
	public void collectsCommandAndClipboardTextForCopyForms() throws Exception {
		List<Link> links = new ArrayList<>();
		TextRuntime runtime = new TextRuntime().applyModifier(env -> TextLibrary.openStyles(env, links::add));
		TextCompiler.compile("\\suggest_command(/spawn){Spawn} \\copy_to_clipboard(example){Copy}")
				.execute(runtime, null);
		assertEquals(List.of("/spawn", "example"), links.stream().map(Link::value).toList());
	}

	@Test
	public void rejectsNonHttpManualUrls() {
		List<Link> links = new ArrayList<>();
		TextRuntime runtime = new TextRuntime().applyModifier(env -> TextLibrary.openLinks(env, "/man", links::add));
		assertThrows(TextRuntime.TextRuntimeException.class,
				() -> TextCompiler.compile("\\url(file:///test){Unsafe}").execute(runtime, null));
		assertTrue(links.isEmpty());
	}
}

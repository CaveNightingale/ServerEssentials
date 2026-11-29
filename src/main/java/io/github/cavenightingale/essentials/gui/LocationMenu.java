package io.github.cavenightingale.essentials.gui;

import io.github.cavenightingale.essentials.commands.HomeCommand;
import io.github.cavenightingale.essentials.gui.MenuDialog.Screen;
import io.github.cavenightingale.essentials.utils.PlayerData;
import io.github.cavenightingale.essentials.utils.Warps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class LocationMenu {
	private static final int NAME_LIMIT = 64;
	private static final int DESCRIPTION_LIMIT = 256;

	private record Location(String name, Warps.Warp warp, boolean home) {}

	private final PlayerMenu menu;
	private final ServerPlayer player;

	public LocationMenu(PlayerMenu menu, ServerPlayer player) {
		this.menu = menu;
		this.player = player;
	}

	private Map<String, Warps.Warp> homes() {
		return PlayerData.get(player).getSavable().homes;
	}

	public void open(int index) {
		MenuDialog locations = new MenuDialog(Screen.LOCATIONS);
		List<Location> entries = new ArrayList<>();
		boolean canListHomes = menu.canUse("home", "name");
		boolean showDefaultHome = !canListHomes && menu.canUse("home") && homes().containsKey("spawn");
		if (canListHomes) {
			homes().forEach((name, warp) -> entries.add(new Location(name, warp, true)));
		}
		if (menu.canUse("warp", "name")) {
			Warps.warps.forEach((name, warp) -> entries.add(new Location(name, warp, false)));
		}
		entries.sort(Comparator.comparing(Location::home).reversed()
				.thenComparing(Location::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Location::name));
		int current = MenuDialog.pageIndex(index, entries.size());
		if (menu.canUse("sethome", "name")) {
			locations.button(formats.guiSetPrivateLocation.format(), () -> setHome(current));
		}
		if (menu.canUse("delhome", "name") && !homes().isEmpty()) {
			locations.button(formats.guiDeletePrivateLocation.format(), () -> deleteHomes(0, current));
		}
		if (showDefaultHome) {
			menu.commandButton(locations, formats.guiDefaultPrivateLocation.format(), "home");
		}
		for (Location entry : MenuDialog.pageEntries(entries, current)) {
			Warps.Warp warp = entry.warp();
			Component tooltip = warp.description() == null
					? formats.warpLocation.format(warp.world(), BlockPos.containing(warp.loc()).toShortString())
					: Component.literal(warp.description());
			locations.button((entry.home() ? formats.guiPrivateLocationEntry : formats.guiPublicLocationEntry).format(entry.name()), tooltip, () -> {
				String command = entry.home() ? "home" : "warp";
				if (!menu.canUse(command, "name")) {
					menu.unavailable();
					open(current);
					return;
				}
				menu.close();
				menu.execute(command + " " + quote(entry.name()));
			});
		}
		if (entries.isEmpty() && !showDefaultHome) {
			locations.message(formats.guiNoAvailableLocations.format());
		}
		locations.pagination(current, entries.size(), this::open);
		menu.show(locations, formats.guiBackToMain.format(), menu::openMain);
	}

	public void setHome(int locationPage) {
		if (!menu.canUse("sethome", "name")) {
			menu.unavailable();
			open(locationPage);
			return;
		}
		MenuDialog form = new MenuDialog(Screen.SET_HOME);
		form.input("name", formats.guiHomeName.format(), NAME_LIMIT);
		if (menu.canUse("sethome", "name", "description")) {
			form.input("description", formats.guiHomeDescription.format(), DESCRIPTION_LIMIT);
		}
		// Vanilla escapes text substitutions for SNBT strings before running the command.
		form.footerButton(formats.guiSaveHome.format(), "{name:\"$(name)\",description:\"$(description)\"}", payload -> {
			String name = payload.getStringOr("name", "");
			String description = payload.getStringOr("description", "");
			if (!validInput(name, NAME_LIMIT) || name.isBlank() || !validInput(description, DESCRIPTION_LIMIT)) {
				player.createCommandSourceStack().sendFailure(formats.guiInvalidPrivateLocation.format());
				return;
			}
			if (!menu.canUse("sethome", "name") || (!description.isEmpty() && !menu.canUse("sethome", "name", "description"))) {
				menu.unavailable();
				setHome(locationPage);
				return;
			}
			HomeCommand.setHome(player, name, null, description.isEmpty() ? null : description);
			player.createCommandSourceStack().sendSuccess(() -> formats.guiPrivateLocationSaved.format(name), false);
			open(locationPage);
		});
		menu.show(form, formats.guiBackToLocations.format(), () -> open(locationPage));
	}

	public void deleteHomes(int index, int locationPage) {
		if (!menu.canUse("delhome", "name")) {
			menu.unavailable();
			open(locationPage);
			return;
		}
		MenuDialog selection = new MenuDialog(Screen.DELETE_HOME);
		List<String> names = homes().keySet().stream()
				.sorted(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder())).toList();
		int current = MenuDialog.pageIndex(index, names.size());
		for (String name : MenuDialog.pageEntries(names, current)) {
			Warps.Warp selected = homes().get(name);
			selection.button(Component.literal(name), () -> {
				if (!menu.canUse("delhome", "name")) {
					menu.unavailable();
					open(locationPage);
					return;
				}
				MenuDialog confirm = new MenuDialog(Screen.CONFIRM_DELETE_HOME);
				confirm.message(formats.guiDeleteHomePrompt.format(name));
				confirm.button(formats.guiConfirmDelete.format(), () -> {
					if (menu.canUse("delhome", "name") && Objects.equals(homes().get(name), selected)) {
						HomeCommand.delHome(player, name, null);
						player.createCommandSourceStack().sendSuccess(() -> formats.guiPrivateLocationDeleted.format(name), false);
					} else {
						menu.unavailable();
					}
					deleteHomes(current, locationPage);
				});
				menu.show(confirm, formats.guiBackToPrivateLocations.format(), () -> deleteHomes(current, locationPage));
			});
		}
		if (names.isEmpty()) {
			selection.message(formats.guiNoPrivateLocationsToDelete.format());
		}
		selection.pagination(current, names.size(), page -> deleteHomes(page, locationPage));
		menu.show(selection, formats.guiBackToLocations.format(), () -> open(locationPage));
	}

	private static boolean validInput(String value, int maxLength) {
		return value.length() <= maxLength && value.chars().noneMatch(Character::isISOControl);
	}

	private static String quote(String value) {
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}
}

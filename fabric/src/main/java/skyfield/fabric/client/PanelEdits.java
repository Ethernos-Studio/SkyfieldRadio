package skyfield.fabric.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;

/** Keeps in-progress EditBox text, focus and caret intact when a server refresh rebuilds widgets. */
final class PanelEdits {
	private PanelEdits() { }

	private record Snap(String value, boolean focused, int cursor) { }

	static void reinitPreservingEdits(Screen screen, Runnable initAction) {
		List<Snap> before = new ArrayList<>();
		for (EditBox box : boxesOf(screen)) {
			before.add(new Snap(box.getValue(), box.isFocused(), box.getCursorPosition()));
		}
		initAction.run();
		List<EditBox> after = boxesOf(screen);
		for (int i = 0; i < Math.min(before.size(), after.size()); i++) {
			Snap snap = before.get(i);
			EditBox box = after.get(i);
			if (snap.focused()) {
				box.setValue(snap.value());
				box.setCursorPosition(Math.max(0, Math.min(snap.cursor(), box.getValue().length())));
				box.setFocused(true);
				screen.setFocused(box);
			}
		}
	}

	private static List<EditBox> boxesOf(Screen screen) {
		List<EditBox> out = new ArrayList<>();
		for (GuiEventListener child : screen.children()) {
			if (child instanceof EditBox box) out.add(box);
		}
		return out;
	}
}

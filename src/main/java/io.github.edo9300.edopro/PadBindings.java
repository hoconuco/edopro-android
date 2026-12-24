package io.github.edo9300.edopro;

import android.content.SharedPreferences;
import android.view.KeyEvent;

/**
 * Settings > Controls: which controller button does what, plus cursor and stick options.
 * The order of ACTIONS matches PadAction in porting_android.cpp; the whole table is sent to the
 * game, which looks each button press up in it.
 */
final class PadBindings {
	static final class Action {
		final String id, title, help;
		final boolean extra; // an action of its own (unbound by default), not one of the standard buttons

		Action(String id, String title, String help, boolean extra) {
			this.id = id;
			this.title = title;
			this.help = help;
			this.extra = extra;
		}
	}

	static final Action[] ACTIONS = {
			new Action("confirm", "Confirm / Yes", "Yes, OK, Attack, the first card action (Summon, Activate)", false),
			new Action("cancel", "Cancel / No / Back", "No, cancel, Defense; steps back in menus", false),
			new Action("primary", "Main action", "The highlighted action on the bottom screen", false),
			new Action("secondary", "Second action", "The second card action (Set) and the other answer", false),
			new Action("toggle", "Field \u2194 buttons", "Move between the top-screen cursor and the bottom screen", false),
			new Action("shortcut", "Shortcut", "Extra Deck in duels, Save in the deck editor", false),
			new Action("phase_prev", "Previous phase", "Also the cursor left in the keyboard", false),
			new Action("phase_next", "Next phase", "Also the cursor right in the keyboard", false),
			new Action("tab_prev", "Previous tab", "Bottom-screen tabs; symbols in the keyboard", false),
			new Action("tab_next", "Next tab", "Bottom-screen tabs; shift in the keyboard", false),
			new Action("grave", "Open Graveyard", "Your Graveyard, straight away", true),
			new Action("banished", "Open Banished", "Your banished cards, straight away", true),
			new Action("extra", "Open Extra Deck", "Your Extra Deck, straight away", true),
			new Action("hide_cursor", "Hide cursor", "Put the top-screen cursor away", true),
	};

	private final SharedPreferences prefs;

	PadBindings(SharedPreferences prefs) {
		this.prefs = prefs;
	}

	/** The scheme's button for an action (Android button codes go by position). */
	static int defaultCode(int action, boolean nintendo) {
		switch (action) {
			case 0: return nintendo ? KeyEvent.KEYCODE_BUTTON_B : KeyEvent.KEYCODE_BUTTON_A;
			case 1: return nintendo ? KeyEvent.KEYCODE_BUTTON_A : KeyEvent.KEYCODE_BUTTON_B;
			case 2: return nintendo ? KeyEvent.KEYCODE_BUTTON_X : KeyEvent.KEYCODE_BUTTON_Y;
			case 3: return nintendo ? KeyEvent.KEYCODE_BUTTON_Y : KeyEvent.KEYCODE_BUTTON_X;
			case 4: return KeyEvent.KEYCODE_BUTTON_SELECT;
			case 5: return KeyEvent.KEYCODE_BUTTON_START;
			case 6: return KeyEvent.KEYCODE_BUTTON_L1;
			case 7: return KeyEvent.KEYCODE_BUTTON_R1;
			case 8: return KeyEvent.KEYCODE_BUTTON_L2;
			case 9: return KeyEvent.KEYCODE_BUTTON_R2;
			default: return 0; // the extra actions start unbound
		}
	}

	/** Button code for every action: the player's choice, else the scheme's default. */
	int[] codes(boolean nintendo) {
		final int[] out = new int[ACTIONS.length];
		for (int i = 0; i < ACTIONS.length; i++)
			out[i] = prefs.getInt("bind_" + ACTIONS[i].id, defaultCode(i, nintendo));
		return out;
	}

	/** Puts a button on an action; whatever had that button before gets this action's old one. */
	void assign(int action, int code, boolean nintendo) {
		final int[] now = codes(nintendo);
		final var edit = prefs.edit();
		for (int i = 0; i < now.length; i++)
			if (i != action && now[i] == code)
				edit.putInt("bind_" + ACTIONS[i].id, now[action]);
		edit.putInt("bind_" + ACTIONS[action].id, code).apply();
	}

	void unbind(int action) {
		prefs.edit().putInt("bind_" + ACTIONS[action].id, 0).apply();
	}

	void reset() {
		final var edit = prefs.edit();
		for (Action a : ACTIONS)
			edit.remove("bind_" + a.id);
		for (String k : new String[]{"pad_speed", "pad_snap", "pad_hide", "pad_deadzone", "pad_invert"})
			edit.remove(k);
		edit.apply();
	}

	/* ---- cursor and sticks ---- */
	int speed() { return prefs.getInt("pad_speed", 100); }          // % of the normal speed
	int snap() { return prefs.getInt("pad_snap", 2); }              // 0 off, 1 light, 2 normal, 3 strong
	int hideSeconds() { return prefs.getInt("pad_hide", 4); }       // 0: never
	int deadzone() { return prefs.getInt("pad_deadzone", 15); }     // % of the stick's travel
	boolean invertScroll() { return prefs.getBoolean("pad_invert", false); }

	void set(String key, int value) {
		prefs.edit().putInt(key, value).apply();
	}

	void setInvert(boolean on) {
		prefs.edit().putBoolean("pad_invert", on).apply();
	}

	/** The name printed on a button, as the current scheme labels it. */
	static String name(int code, boolean nintendo) {
		switch (code) {
			case 0: return "\u2014";
			case KeyEvent.KEYCODE_BUTTON_A: return nintendo ? "B" : "A";
			case KeyEvent.KEYCODE_BUTTON_B: return nintendo ? "A" : "B";
			case KeyEvent.KEYCODE_BUTTON_X: return nintendo ? "Y" : "X";
			case KeyEvent.KEYCODE_BUTTON_Y: return nintendo ? "X" : "Y";
			case KeyEvent.KEYCODE_BUTTON_L1: return "L";
			case KeyEvent.KEYCODE_BUTTON_R1: return "R";
			case KeyEvent.KEYCODE_BUTTON_L2: return "L2";
			case KeyEvent.KEYCODE_BUTTON_R2: return "R2";
			case KeyEvent.KEYCODE_BUTTON_THUMBL: return "L3";
			case KeyEvent.KEYCODE_BUTTON_THUMBR: return "R3";
			case KeyEvent.KEYCODE_BUTTON_START: return "Start";
			case KeyEvent.KEYCODE_BUTTON_SELECT: return "Select";
			case KeyEvent.KEYCODE_BUTTON_MODE: return "Mode";
			case KeyEvent.KEYCODE_BUTTON_C: return "C";
			case KeyEvent.KEYCODE_BUTTON_Z: return "Z";
			default:
				if (code >= KeyEvent.KEYCODE_BUTTON_1 && code <= KeyEvent.KEYCODE_BUTTON_16)
					return "Btn " + (code - KeyEvent.KEYCODE_BUTTON_1 + 1);
				return "#" + code;
		}
	}
}

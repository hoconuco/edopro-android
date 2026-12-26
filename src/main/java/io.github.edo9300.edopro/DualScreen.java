package io.github.edo9300.edopro;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Presentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Companion UI for devices with a second built-in screen (Retroid Pocket Duo, AYN Thor, ...).
 * <p>
 * The game keeps rendering on the activity's display. The other display gets a screen tailored
 * to what the game is doing:
 * <ul>
 * <li>Duel: LP/turn/phase bar, card actions, prompts, chain options, pile viewers, card info, log and chat.</li>
 * <li>Deck editor: deck stats with an unsaved-changes warning, add/remove buttons for the shown card,
 * quick type filters and search, deck and banlist pickers, and the editor's tools.</li>
 * <li>Main menu: quick launch buttons and the theme picker.</li>
 * </ul>
 * The native side pushes updates through {@link EpNativeActivity}'s dualScreen* methods, which
 * may be called from any thread; taps go back through the EpNativeActivity.dualScreen* natives.
 * <p>
 * State lives here rather than in the Presentation so that it survives the secondary
 * screen being turned off and on again (the Duo lets you do that with the function key).
 */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
final class DualScreen implements DisplayManager.DisplayListener {
	static final String TAG = "EDOProDualScreen";
	static final int MAX_LINES = 500;

	/* ---------------- themes ---------------- */

	static final class Theme {
		final String id, name;
		final int bgTop, bgBottom, hexLine, glowA, glowB, panel, border, text, subtle, accent, highlight,
				onHighlight, btnTop, btnBottom, btnPressed, btnEdge, btnText, lpSelf, lpOpp;

		Theme(String id, String name, int bgTop, int bgBottom, int hexLine, int glowA, int glowB, int panel, int border,
			  int text, int subtle, int accent, int highlight, int onHighlight, int btnTop, int btnBottom,
			  int btnPressed, int btnEdge, int btnText, int lpSelf, int lpOpp) {
			this.id = id;
			this.name = name;
			this.bgTop = bgTop;
			this.bgBottom = bgBottom;
			this.hexLine = hexLine;
			this.glowA = glowA;
			this.glowB = glowB;
			this.panel = panel;
			this.border = border;
			this.text = text;
			this.subtle = subtle;
			this.accent = accent;
			this.highlight = highlight;
			this.onHighlight = onHighlight;
			this.btnTop = btnTop;
			this.btnBottom = btnBottom;
			this.btnPressed = btnPressed;
			this.btnEdge = btnEdge;
			this.btnText = btnText;
			this.lpSelf = lpSelf;
			this.lpOpp = lpOpp;
		}
	}

	static final Theme[] THEMES = {
			new Theme("obsidian", "Obsidian Gold",
					Color.rgb(20, 17, 10), Color.BLACK, Color.argb(54, 212, 175, 55),
					Color.argb(70, 212, 160, 40), Color.argb(55, 255, 210, 90),
					Color.argb(225, 14, 12, 8), Color.argb(170, 212, 175, 55),
					Color.rgb(247, 241, 225), Color.rgb(184, 169, 127), Color.rgb(233, 196, 106),
					Color.rgb(255, 210, 74), Color.rgb(30, 22, 4),
					Color.rgb(96, 78, 30), Color.rgb(38, 30, 10), Color.rgb(120, 94, 24), Color.rgb(232, 196, 90),
					Color.rgb(255, 246, 220), Color.rgb(120, 200, 255), Color.rgb(255, 120, 120)),
			// True OLED: pure black everywhere, charcoal hex lines and panels, soft white text
			new Theme("oled", "OLED Charcoal",
					Color.BLACK, Color.BLACK, Color.argb(70, 62, 62, 68),
					Color.argb(22, 140, 140, 150), Color.argb(14, 110, 110, 120),
					Color.argb(235, 10, 10, 11), Color.argb(200, 46, 46, 50),
					Color.rgb(232, 232, 235), Color.rgb(138, 138, 145), Color.rgb(184, 188, 198),
					Color.rgb(222, 222, 226), Color.rgb(12, 12, 14),
					Color.rgb(44, 44, 48), Color.rgb(24, 24, 27), Color.rgb(14, 14, 16), Color.rgb(70, 70, 76),
					Color.rgb(240, 240, 242), Color.rgb(143, 184, 255), Color.rgb(255, 143, 143)),
			new Theme("ignis", "Ignis Purple",
					Color.rgb(22, 14, 46), Color.BLACK, Color.argb(46, 140, 110, 255),
					Color.argb(80, 124, 58, 237), Color.argb(70, 255, 120, 40),
					Color.argb(215, 22, 17, 48), Color.argb(160, 124, 92, 246),
					Color.rgb(242, 239, 255), Color.rgb(168, 160, 205), Color.rgb(196, 160, 255),
					Color.rgb(250, 204, 21), Color.rgb(30, 20, 0),
					Color.rgb(139, 92, 246), Color.rgb(91, 33, 182), Color.rgb(67, 26, 140), Color.rgb(196, 170, 255),
					Color.WHITE, Color.rgb(96, 205, 255), Color.rgb(255, 120, 140)),
			new Theme("abyss", "Abyss Blue",
					Color.rgb(6, 22, 38), Color.BLACK, Color.argb(50, 80, 200, 255),
					Color.argb(70, 30, 140, 255), Color.argb(50, 0, 255, 200),
					Color.argb(220, 8, 20, 34), Color.argb(160, 64, 170, 255),
					Color.rgb(230, 244, 255), Color.rgb(140, 170, 200), Color.rgb(110, 200, 255),
					Color.rgb(64, 224, 208), Color.rgb(0, 30, 30),
					Color.rgb(30, 110, 190), Color.rgb(12, 52, 110), Color.rgb(10, 40, 80), Color.rgb(120, 200, 255),
					Color.WHITE, Color.rgb(110, 220, 255), Color.rgb(255, 130, 130)),
			new Theme("crimson", "Crimson Night",
					Color.rgb(34, 6, 10), Color.BLACK, Color.argb(50, 255, 70, 80),
					Color.argb(80, 220, 30, 50), Color.argb(50, 255, 140, 60),
					Color.argb(220, 26, 8, 12), Color.argb(170, 220, 60, 70),
					Color.rgb(255, 238, 238), Color.rgb(200, 150, 150), Color.rgb(255, 140, 140),
					Color.rgb(255, 196, 64), Color.rgb(40, 16, 0),
					Color.rgb(170, 30, 45), Color.rgb(90, 10, 20), Color.rgb(70, 8, 16), Color.rgb(255, 120, 130),
					Color.WHITE, Color.rgb(120, 200, 255), Color.rgb(255, 150, 120)),
	};

	Theme T = THEMES[3]; // Abyss Blue (set from prefs in the constructor)

	/** Tabs on this screen: the main menu has two (Home, Settings), the others three. */
	int tabCount() {
		return mode.equals("menu") ? 2 : 3;
	}

	/** The game's cursor takes the theme's accent colour. */
	void sendAccent() {
		try {
			EpNativeActivity.dualScreenSetAccent(T.highlight);
		} catch (UnsatisfiedLinkError ignored) {
		}
	}

	/* Matches the enums in porting_android.cpp */
	static final int G_PHASE = 0, G_ACTION = 1, G_PROMPT = 2, G_DUEL = 3, G_DECK = 4, G_MENU = 5;
	static final int R_PRIMARY = 1, R_SECONDARY = 2, R_PHASE_L = 3, R_PHASE_R = 4, R_SAVE = 5, R_FILTER = 6, R_DANGER = 7, R_EXIT = 8, R_MORE = 9, R_SHUFFLE = 10;
	static final int F_ENABLED = 1, F_PRESSED = 2, F_CURRENT = 4, F_INERT = 8, F_TOGGLE = 16;

	static final class Control {
		int index, group, role, flags;
		String label;

		boolean has(int f) {
			return (flags & f) != 0;
		}
	}

	static final class Item {
		int index;
		boolean selected;
		String name;
	}

	static final class DeckInfo {
		String name = "", banlist = "", editName = "";
		boolean dirty;
		int main, monsters, spells, traps, extra, fusion, synchro, xyz, link, side;
	}

	static final class CardEntry {
		int index, code, controller, location;
		int order; // ordering cards: the number given so far (0 = not yet)
		int ops; // what can be done with it right from the list (keys of cardOps)
		boolean selected;
	}

	static final class CardState {
		int code, inMain, inExtra, inSide, limit;
		boolean canAdd;
	}

	final Activity activity;
	final DisplayManager displayManager;
	final SharedPreferences prefs;
	PadBindings bindings; // Settings > Controls
	final Handler ui = new Handler(Looper.getMainLooper());

	// Mirrored state (UI thread only)
	int cardCode = 0;
	String cardName = "", cardInfo = "", cardData = "", cardSet = "", cardPasscode = "", cardText = "";
	Bitmap cardImage = null;
	byte[] cardImageBytes = null;
	final ArrayList<String> log = new ArrayList<>();
	final ArrayList<String> chat = new ArrayList<>();
	int tab = 0;
	String mode = "menu";
	int lpSelf = 0, lpOpp = 0, turn = 0, turnPlayer = 0;
	String nameSelf = "", nameOpp = "";
	boolean panelShown = false;
	final ArrayList<String> prompts = new ArrayList<>();
	final ArrayList<Control> controls = new ArrayList<>();
	String settingsRaw = "";
	final ArrayList<Item> decks = new ArrayList<>(), banlists = new ArrayList<>(), cardTypes = new ArrayList<>();
	// finer search filters for the chosen category (kind, monster type, attribute) and the level/rank
	final ArrayList<Item> subTypes = new ArrayList<>(), races = new ArrayList<>(), attributes = new ArrayList<>();
	String starValue = null; // null: no level filter for this category
	DeckInfo deckInfo = null;
	final ArrayList<int[]> deckCards = new ArrayList<>(); // {section, code}
	final ArrayList<Integer> results = new ArrayList<>();
	int resultCount = 0;
	CardState cardState = null;
	boolean controller = false;
	String cardListKind = "", cardListTitle = "";
	int fieldPick = -1; // the choice clicked on the game screen, if any
	boolean fieldCancel = false;
	boolean sorting = false; // the open card list asks to put cards in order
	final java.util.LinkedHashMap<Integer, String> cardOps = new java.util.LinkedHashMap<>(); // Activate, Special Summon...
	String backLabel = ""; // what B does while the controller is on an open list ("" = back to the field)
	int materialsCode = 0, materialsCount = 0; // Xyz materials of the monster under the cursor
	String materialsText = "";
	long[] zones = null; // {selectable, selected} bits while a zone is to be picked
	String debugText = "";
	final ArrayList<CardEntry> cardList = new ArrayList<>();
	final android.util.LruCache<Integer, Bitmap> thumbs = new android.util.LruCache<>(220);
	final java.util.HashSet<Integer> thumbsPending = new java.util.HashSet<>();
	final java.util.HashMap<Integer, Integer> thumbTries = new java.util.HashMap<>();

	CompanionScreen presentation = null;
	boolean started = false;

	static boolean isSupported() {
		return Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1;
	}

	/* ---- the bottom screen's font: Fira Sans (OFL, bundled), Roboto if it can't be loaded ---- */
	private static Typeface fontRegular = Typeface.DEFAULT, fontBold = Typeface.DEFAULT_BOLD;

	static Typeface uiRegular() {
		return fontRegular;
	}

	static Typeface uiBold() {
		return fontBold;
	}

	private static void loadFonts(android.content.res.AssetManager assets) {
		try {
			fontRegular = Typeface.createFromAsset(assets, "ds_fonts/FiraSans-Regular.ttf");
			fontBold = Typeface.createFromAsset(assets, "ds_fonts/FiraSans-SemiBold.ttf");
		} catch (RuntimeException e) {
			Log.w(TAG, "Bundled font not loaded, using the system one", e);
		}
	}

	DualScreen(Activity activity) {
		this.activity = activity;
		loadFonts(activity.getAssets());
		this.displayManager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
		this.prefs = activity.getSharedPreferences("dual_screen", Context.MODE_PRIVATE);
		this.bindings = new PadBindings(prefs);
		// new key: everyone starts on Abyss Blue once; a theme picked afterwards is kept
		final String themeId = prefs.getString("theme_v2", "abyss");
		for (Theme t : THEMES)
			if (t.id.equals(themeId))
				T = t;
	}

	void setTheme(Theme theme) {
		if (theme == T)
			return;
		T = theme;
		prefs.edit().putString("theme_v2", theme.id).apply();
		// Rebuild the screen with the new colours
		dismiss();
		updatePresentation();
		applyGameBackground();
		sendAccent();
	}

	boolean matchGameBackground() {
		return prefs.getBoolean("match_game_bg", true);
	}

	void setMatchGameBackground(boolean match) {
		prefs.edit().putBoolean("match_game_bg", match).apply();
		applyGameBackground();
	}

	/** "EDOPro DS" wordmark for the game screen's main menu. */
	static void paintTitle(Canvas canvas, Theme theme, int w, int h) {
		final float size = h * 0.17f;
		final var p = new Paint(Paint.ANTI_ALIAS_FLAG);
		p.setTypeface(uiBold());
		p.setTextSize(size);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
			p.setLetterSpacing(0.06f);
		final String word = "EDOPro";
		final float wordW = p.measureText(word);
		// "DS" sits in a framed badge after the word
		final var badge = new Paint(Paint.ANTI_ALIAS_FLAG);
		badge.setTypeface(p.getTypeface());
		badge.setTextSize(size * 0.62f);
		final float dsW = badge.measureText("DS");
		final float padX = size * 0.18f, gap = size * 0.22f;
		final float total = wordW + gap + dsW + 2 * padX;
		final float x = (w - total) / 2f, baseline = h * 0.40f;
		// soft glow behind, then a vertical gradient fill
		p.setColor(theme.highlight);
		p.setShadowLayer(size * 0.35f, 0, 0, Color.argb(150, Color.red(theme.highlight), Color.green(theme.highlight), Color.blue(theme.highlight)));
		canvas.drawText(word, x, baseline, p);
		p.clearShadowLayer();
		p.setShader(new LinearGradient(0, baseline - size, 0, baseline, theme.text, theme.highlight, Shader.TileMode.CLAMP));
		canvas.drawText(word, x, baseline, p);
		final float bx = x + wordW + gap, top = baseline - size * 0.74f, bottom = baseline + size * 0.06f;
		final var frame = new Paint(Paint.ANTI_ALIAS_FLAG);
		frame.setStyle(Paint.Style.STROKE);
		frame.setStrokeWidth(size * 0.06f);
		frame.setColor(theme.highlight);
		canvas.drawRoundRect(new android.graphics.RectF(bx, top, bx + dsW + 2 * padX, bottom), size * 0.08f, size * 0.08f, frame);
		badge.setColor(theme.highlight);
		canvas.drawText("DS", bx + padX, baseline - size * 0.06f, badge);
		// thin rule and tagline under the title
		final var rule = new Paint(Paint.ANTI_ALIAS_FLAG);
		rule.setShader(new LinearGradient(x, 0, x + total, 0, new int[]{Color.TRANSPARENT, theme.highlight, Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
		rule.setStrokeWidth(Math.max(2f, size * 0.03f));
		final float ry = baseline + size * 0.32f;
		canvas.drawLine(x, ry, x + total, ry, rule);
		final var tag = new Paint(Paint.ANTI_ALIAS_FLAG);
		tag.setColor(theme.subtle);
		tag.setTextSize(size * 0.2f);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
			tag.setLetterSpacing(0.4f);
		tag.setTextAlign(Paint.Align.CENTER);
		canvas.drawText("DUAL SCREEN EDITION", w / 2f, ry + size * 0.42f, tag);
	}

	boolean backgroundSent = false;
	volatile int backgroundGeneration = 0;

	/** Paints the same hex backdrop for the game screen (or restores the game's own). */
	void applyGameBackground() {
		backgroundSent = true;
		final int generation = ++backgroundGeneration;
		final Theme theme = T;
		final boolean match = matchGameBackground();
		final var size = new android.graphics.Point();
		activity.getWindowManager().getDefaultDisplay().getRealSize(size);
		final int w = Math.max(size.x, size.y), h = Math.min(size.x, size.y); // the game runs in landscape
		final float hex = activity.getResources().getDisplayMetrics().density * 40;
		new Thread(() -> {
			int[] plain = null, menu = null;
			if (match && w > 0 && h > 0) {
				try {
					final var bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
					final var canvas = new Canvas(bmp);
					new HexBackground(theme, hex).paint(canvas, w, h);
					plain = new int[w * h];
					bmp.getPixels(plain, 0, w, 0, 0, w, h);
					// the main menu gets the title on top of the same backdrop
					paintTitle(canvas, theme, w, h);
					menu = new int[w * h];
					bmp.getPixels(menu, 0, w, 0, 0, w, h);
					bmp.recycle();
				} catch (OutOfMemoryError e) {
					plain = menu = null;
				}
			}
			if (generation != backgroundGeneration)
				return; // a newer request superseded this one
			final int[] fp = plain, fm = menu;
			final int fw = fp != null ? w : 0, fh = fp != null ? h : 0;
			if (fp == null) {
				// back to the skin: menu first, so it doesn't fall back to our plain picture
				callNative(() -> EpNativeActivity.dualScreenSetBackground(null, 0, 0, true));
				callNative(() -> EpNativeActivity.dualScreenSetBackground(null, 0, 0, false));
			} else {
				callNative(() -> EpNativeActivity.dualScreenSetBackground(fp, fw, fh, false));
				callNative(() -> EpNativeActivity.dualScreenSetBackground(fm, fw, fh, true));
			}
		}, "dual-screen-background").start();
	}

	/** Face button scheme: Xbox (A bottom, B right) unless Nintendo was picked in the menu. */
	boolean nintendoLayout() {
		// new key: earlier builds saved a guess for the Retroid; start everyone on Xbox
		return prefs.getBoolean("button_scheme_nintendo", false);
	}

	void setNintendoLayout(boolean nintendo) {
		prefs.edit().putBoolean("button_scheme_nintendo", nintendo).apply();
		try {
			EpNativeActivity.dualScreenSetNintendoLayout(nintendo);
		} catch (UnsatisfiedLinkError ignored) {
		}
		sendControls();
	}

	/* ---- Settings > Controls ---- */
	int capturing = -1; // action waiting for "press a button", or -1

	/** Hands the button table and the cursor options to the game. */
	void sendControls() {
		try {
			EpNativeActivity.dualScreenSetBindings(bindings.codes(nintendoLayout()));
			EpNativeActivity.dualScreenSetPadOptions(bindings.speed(), bindings.snap(), bindings.hideSeconds() * 1000,
					bindings.deadzone(), bindings.invertScroll());
		} catch (UnsatisfiedLinkError ignored) {
		}
	}

	void startCapture(int action) {
		capturing = action;
		try {
			EpNativeActivity.dualScreenCaptureButton(true);
		} catch (UnsatisfiedLinkError ignored) {
		}
		final int which = action;
		ui.postDelayed(() -> { // nobody pressed anything: give up quietly
			if (capturing == which)
				stopCapture();
		}, 6000);
	}

	void stopCapture() {
		capturing = -1;
		try {
			EpNativeActivity.dualScreenCaptureButton(false);
		} catch (UnsatisfiedLinkError ignored) {
		}
		if (presentation != null)
			presentation.buildThemes();
	}

	/** The game reports the button pressed while waiting (game thread). */
	void onCaptured(String code) {
		ui.post(() -> {
			if (capturing < 0)
				return;
			try {
				bindings.assign(capturing, Integer.parseInt(code.trim()), nintendoLayout());
			} catch (NumberFormatException ignored) {
			}
			capturing = -1;
			sendControls();
			if (presentation != null)
				presentation.buildThemes();
		});
	}

	/** The name of the button that does what a hint letter stands for (A, B, X, Y, L, R). */
	String boundName(String logical) {
		final int[] codes = bindings.codes(nintendoLayout());
		final boolean nin = nintendoLayout();
		switch (logical) {
			case "A": return PadBindings.name(codes[0], nin);
			case "B": return PadBindings.name(codes[1], nin);
			case "Y": return PadBindings.name(codes[2], nin);
			case "X": return PadBindings.name(codes[3], nin);
			case "L": return PadBindings.name(codes[6], nin);
			case "R": return PadBindings.name(codes[7], nin);
			case "L2 R2": return PadBindings.name(codes[8], nin) + " " + PadBindings.name(codes[9], nin);
			default: return logical;
		}
	}

	/* ---------------- lifecycle (UI thread) ---------------- */

	void onStart() {
		started = true;
		try {
			displayManager.registerDisplayListener(this, ui);
			updatePresentation();
		} catch (RuntimeException e) {
			Log.w(TAG, "Companion screen disabled: " + e);
		}
	}

	void onStop() {
		started = false;
		try {
			displayManager.unregisterDisplayListener(this);
		} catch (RuntimeException ignored) {
		}
		dismiss();
	}

	@Override
	public void onDisplayAdded(int displayId) {
		updatePresentation();
	}

	@Override
	public void onDisplayRemoved(int displayId) {
		updatePresentation();
	}

	@Override
	public void onDisplayChanged(int displayId) {
		updatePresentation();
	}

	@SuppressWarnings("deprecation")
	Display findSecondaryDisplay() {
		final int ownId = activity.getWindowManager().getDefaultDisplay().getDisplayId();
		// Only real presentation-capable screens (built-in second panels, HDMI, ...).
		// Private/virtual displays (screen recording, casting, OEM overlays) must be skipped:
		// showing a window on them crashes on some phones.
		for (Display d : displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
			if (d.getDisplayId() != ownId && isOn(d) && (d.getFlags() & Display.FLAG_PRIVATE) == 0)
				return d;
		}
		// Some handhelds expose their second panel as a plain built-in display without the
		// presentation flag; accept those too, but never virtual/overlay displays.
		for (Display d : displayManager.getDisplays()) {
			if (d.getDisplayId() != ownId && isOn(d) && (d.getFlags() & Display.FLAG_PRIVATE) == 0 && isPhysical(d))
				return d;
		}
		return null;
	}

	// Display.getType() is hidden API: TYPE_INTERNAL = 1, TYPE_EXTERNAL = 2 are physical panels.
	static boolean isPhysical(Display d) {
		try {
			final int type = (int) Display.class.getMethod("getType").invoke(d);
			return type == 1 || type == 2;
		} catch (Throwable t) {
			return false;
		}
	}

	static boolean isOn(Display d) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH)
			return d.getState() != Display.STATE_OFF;
		return true;
	}

	void updatePresentation() {
		if (!started || activity.isFinishing())
			return;
		final Display target = findSecondaryDisplay();
		if (presentation != null && (target == null || presentation.getDisplay().getDisplayId() != target.getDisplayId()))
			dismiss();
		if (target == null || presentation != null)
			return;
		try {
			presentation = new CompanionScreen(this, activity, target);
			presentation.show();
			setNativeActive(true);
			setNintendoLayout(nintendoLayout());
			sendControls();
			sendAccent();
			Log.i(TAG, "Showing companion screen on display " + target.getDisplayId() + " (" + target.getName() + ")");
		} catch (RuntimeException e) {
			Log.w(TAG, "Couldn't show companion screen: " + e.getMessage());
			presentation = null;
		}
	}

	void dismiss() {
		if (presentation != null) {
			setNativeActive(false);
			try {
				presentation.dismiss();
			} catch (Exception ignored) {
			}
			presentation = null;
		}
	}

	// While the companion screen is up, the game moves its side panel, phase/chain buttons and
	// card action menu off the main screen; when it goes away (screen turned off) they come back.
	static void setNativeActive(boolean active) {
		try {
			EpNativeActivity.dualScreenSetActive(active);
		} catch (UnsatisfiedLinkError e) {
			Log.w(TAG, "Native side not ready: " + e);
		}
	}

	interface NativeCall {
		void run();
	}

	static void callNative(NativeCall call) {
		try {
			call.run();
		} catch (UnsatisfiedLinkError e) {
			Log.w(TAG, "Native side not ready: " + e);
		}
	}

	static void click(int index) {
		callNative(() -> EpNativeActivity.dualScreenClick(index));
	}

	/* ---------------- updates from native (any thread) ---------------- */

	// Pictures are decoded on a worker thread (never on the game's), newest last; recently shown
	// cards are kept decoded so sweeping the cursor back and forth over a hand is instant.
	final java.util.concurrent.ExecutorService decoder = java.util.concurrent.Executors.newSingleThreadExecutor();
	final android.util.LruCache<Integer, Bitmap> artCache = new android.util.LruCache<>(8);

	void showCard(int code, String name, String info, String data, String set, String passcode, String text, byte[] image) {
		decoder.execute(() -> {
			Bitmap cached = image != null ? artCache.get(code) : null;
			if (image != null && cached == null) {
				cached = decode(image, 900);
				if (cached != null)
					artCache.put(code, cached);
			}
			final Bitmap bmp = cached;
			ui.post(() -> applyCard(code, name, info, data, set, passcode, text, image, bmp));
		});
	}

	void applyCard(int code, String name, String info, String data, String set, String passcode, String text, byte[] image, Bitmap bmp) {
		{
			// Same card re-sent without a picture (still downloading): keep what we have.
			final boolean changed = code != cardCode;
			if (bmp != null || changed) {
				cardImage = bmp;
				cardImageBytes = bmp != null ? image : null;
			}
			cardCode = code;
			cardName = nz(name);
			cardInfo = nz(info);
			cardData = nz(data);
			cardSet = nz(set);
			cardPasscode = nz(passcode);
			cardText = nz(text);
			if (presentation != null)
				presentation.bindCard(changed);
		}
	}

	void clearCard() {
		ui.post(() -> {
			cardCode = 0;
			cardName = cardInfo = cardData = cardSet = cardPasscode = cardText = "";
			cardImage = null;
			cardImageBytes = null;
			if (presentation != null)
				presentation.bindCard(true);
		});
	}

	void addLog(String line) {
		ui.post(() -> {
			append(log, nz(line));
			if (presentation != null)
				presentation.bindLists();
		});
	}

	void clearLog() {
		ui.post(() -> {
			log.clear();
			if (presentation != null)
				presentation.bindLists();
		});
	}

	void addChat(String line) {
		ui.post(() -> {
			append(chat, nz(line));
			if (presentation != null)
				presentation.bindLists();
		});
	}

	void clearChat() {
		ui.post(() -> {
			chat.clear();
			if (presentation != null)
				presentation.bindLists();
		});
	}

	static Item item(String[] f) {
		final var it = new Item();
		it.index = Integer.parseInt(f[1]);
		it.selected = f[2].equals("1");
		it.name = f[3];
		return it;
	}

	/**
	 * What the game is currently showing, one record per line, tab separated
	 * (see sendSnapshot in porting_android.cpp).
	 */
	void setControls(String snapshot) {
		final var newControls = new ArrayList<Control>();
		final var newPrompts = new ArrayList<String>();
		final var newDecks = new ArrayList<Item>();
		final var newBanlists = new ArrayList<Item>();
		final var newTypes = new ArrayList<Item>();
		final var newSub = new ArrayList<Item>();
		final var newRace = new ArrayList<Item>();
		final var newAttr = new ArrayList<Item>();
		String newStar = null;
		final var newSettings = new StringBuilder();
		final var newCards = new ArrayList<CardEntry>();
		final var newDeckCards = new ArrayList<int[]>();
		final var newResults = new ArrayList<Integer>();
		int newResultCount = 0;
		String listKind = "", listTitle = "";
		int newFieldPick = -1;
		boolean newFieldCancel = false, newSorting = false;
		long[] newZones = null;
		final var newOps = new java.util.LinkedHashMap<Integer, String>();
		String newBack = "", newMaterials = "";
		int newMatCode = 0, newMatCount = 0;
		String newDebug = "";
		DeckInfo newDeckInfo = null;
		CardState newCardState = null;
		String newMode = "menu";
		boolean newPanel = false;
		int lp0 = 0, lp1 = 0, t = 0, tp = 0;
		String n0 = "", n1 = "";
		for (String line : nz(snapshot).split("\n")) {
			final String[] f = line.split("\t", -1);
			try {
				switch (f[0]) {
					case "mode":
						newMode = f[1];
						break;
					case "panel":
						newPanel = f[1].equals("1");
						break;
					case "status":
						lp0 = Integer.parseInt(f[1]);
						lp1 = Integer.parseInt(f[2]);
						t = Integer.parseInt(f[3]);
						n0 = f[4];
						n1 = f[5];
						tp = f.length > 6 ? Integer.parseInt(f[6]) : 0;
						break;
					case "prompt":
						if (!f[1].isEmpty())
							newPrompts.add(f[1]);
						break;
					case "deckinfo": {
						final var d = new DeckInfo();
						d.name = f[1];
						d.dirty = f[2].equals("1");
						d.main = Integer.parseInt(f[3]);
						d.monsters = Integer.parseInt(f[4]);
						d.spells = Integer.parseInt(f[5]);
						d.traps = Integer.parseInt(f[6]);
						d.extra = Integer.parseInt(f[7]);
						d.fusion = Integer.parseInt(f[8]);
						d.synchro = Integer.parseInt(f[9]);
						d.xyz = Integer.parseInt(f[10]);
						d.link = Integer.parseInt(f[11]);
						d.side = Integer.parseInt(f[12]);
						d.banlist = f[13];
						if (f.length > 14)
							d.editName = f[14];
						newDeckInfo = d;
						break;
					}
					case "dbg":
						newDebug = f.length > 1 ? f[1] : "";
						break;
					case "zones":
						newZones = new long[]{Long.parseLong(f[1]), f.length > 2 ? Long.parseLong(f[2]) : 0};
						break;
					case "pick":
						newFieldPick = Integer.parseInt(f[1]);
						break;
					case "cardop":
						newOps.put(Integer.parseInt(f[1]), f[2]);
						break;
					case "back":
						newBack = f[1];
						break;
					case "materials":
						newMatCode = Integer.parseInt(f[1]);
						newMatCount = Integer.parseInt(f[2]);
						newMaterials = f[3];
						break;
					case "sorting":
						newSorting = true;
						break;
					case "fieldcancel":
						newFieldCancel = true;
						break;
					case "cardlist":
						listKind = f[1];
						listTitle = f[2];
						break;
					case "card": {
						final var c = new CardEntry();
						c.index = Integer.parseInt(f[1]);
						c.code = Integer.parseInt(f[2]);
						c.selected = f[3].equals("1");
						c.controller = Integer.parseInt(f[4]);
						c.location = Integer.parseInt(f[5]);
						c.order = f.length > 6 ? Integer.parseInt(f[6]) : 0;
						c.ops = f.length > 7 ? Integer.parseInt(f[7]) : 0;
						newCards.add(c);
						break;
					}
					case "deckcard":
						newDeckCards.add(new int[]{Integer.parseInt(f[1]), Integer.parseInt(f[2])});
						break;
					case "result":
						newResults.add(Integer.parseInt(f[1]));
						break;
					case "resultcount":
						newResultCount = Integer.parseInt(f[1]);
						break;
					case "deckitem":
						newDecks.add(item(f));
						break;
					case "lfitem":
						newBanlists.add(item(f));
						break;
					case "setting":
						newSettings.append(line).append('\n');
						break;
					case "typeitem":
						newTypes.add(item(f));
						break;
					case "subitem":
						newSub.add(item(f));
						break;
					case "raceitem":
						newRace.add(item(f));
						break;
					case "attritem":
						newAttr.add(item(f));
						break;
					case "starval":
						newStar = f.length > 1 ? f[1] : "";
						break;
					case "cardstate": {
						final var c = new CardState();
						c.code = Integer.parseInt(f[1]);
						c.inMain = Integer.parseInt(f[2]);
						c.inExtra = Integer.parseInt(f[3]);
						c.inSide = Integer.parseInt(f[4]);
						c.limit = Integer.parseInt(f[5]);
						c.canAdd = f[6].equals("1");
						newCardState = c;
						break;
					}
					case "ctl": {
						final var c = new Control();
						c.index = Integer.parseInt(f[1]);
						c.group = Integer.parseInt(f[2]);
						c.role = Integer.parseInt(f[3]);
						c.flags = Integer.parseInt(f[4]);
						c.label = f.length > 5 && !f[5].isEmpty() ? f[5] : "OK";
						newControls.add(c);
						break;
					}
					default:
						break;
				}
			} catch (RuntimeException ignored) {
				// malformed line: skip it
			}
		}
		final String fMode = newMode, fn0 = n0, fn1 = n1;
		final boolean fPanel = newPanel;
		final int flp0 = lp0, flp1 = lp1, ft = t, ftp = tp;
		final DeckInfo fDeck = newDeckInfo;
		final CardState fCard = newCardState;
		final String fListKind = listKind, fListTitle = listTitle;
		final int fFieldPick = newFieldPick;
		final boolean fFieldCancel = newFieldCancel, fSorting = newSorting;
		final String fStar = newStar;
		final long[] fZones = newZones;
		final String fDebug = newDebug;
		final int fResultCount = newResultCount;
		final String fBack = newBack, fMaterials = newMaterials;
		final int fMatCode = newMatCode, fMatCount = newMatCount;
		ui.post(() -> {
			if (!backgroundSent)
				applyGameBackground();
			if (!fMode.equals(mode))
				tab = 0; // each mode opens on its first tab
			mode = fMode;
			panelShown = fPanel;
			lpSelf = flp0;
			lpOpp = flp1;
			turn = ft;
			turnPlayer = ftp;
			nameSelf = fn0;
			nameOpp = fn1;
			prompts.clear();
			prompts.addAll(newPrompts);
			controls.clear();
			controls.addAll(newControls);
			decks.clear();
			decks.addAll(newDecks);
			banlists.clear();
			banlists.addAll(newBanlists);
			cardTypes.clear();
			cardTypes.addAll(newTypes);
			subTypes.clear();
			subTypes.addAll(newSub);
			races.clear();
			races.addAll(newRace);
			attributes.clear();
			attributes.addAll(newAttr);
			starValue = fStar;
			settingsRaw = newSettings.toString();
			deckInfo = fDeck;
			cardState = fCard;
			deckCards.clear();
			deckCards.addAll(newDeckCards);
			results.clear();
			results.addAll(newResults);
			resultCount = fResultCount;
			cardListKind = fListKind;
			fieldCancel = fFieldCancel;
			fieldPick = fFieldPick;
			sorting = fSorting;
			zones = fZones;
			debugText = fDebug;
			cardListTitle = fListTitle;
			cardList.clear();
			cardList.addAll(newCards);
			cardOps.clear();
			cardOps.putAll(newOps);
			backLabel = fBack;
			final boolean newMat = fMatCode != materialsCode || fMatCount != materialsCount || !fMaterials.equals(materialsText);
			materialsCode = fMatCode;
			materialsCount = fMatCount;
			materialsText = fMaterials;
			if (presentation != null) {
				if (newMat)
					presentation.bindMaterials();
				presentation.bindControls();
			}
		});
	}

	/** "Materials (2): Card A, Card B" for the shown card if it's an Xyz Monster under the cursor, else empty. */
	String materialsLine() {
		if (materialsCode == 0 || materialsCode != cardCode)
			return "";
		return "Materials (" + materialsCount + ")" + (materialsText.isEmpty() ? "" : ": " + materialsText);
	}

	/** Frame around cards that can do something: gold, or cyan where the theme's own accent is gold. */
	int flashColor() {
		final float[] hsv = new float[3];
		Color.colorToHSV(T.highlight, hsv);
		return hsv[1] > 0.3f && hsv[0] > 25 && hsv[0] < 70 ? Color.rgb(64, 224, 255) : Color.rgb(255, 200, 40);
	}

	/** Thumbnail for the card lists; asks the game for the picture the first time. */
	Bitmap thumb(int code) {
		if (code == 0)
			return null;
		final Bitmap b = thumbs.get(code);
		if (b == null && thumbsPending.add(code))
			requestImage(code);
		return b;
	}

	// A grid can ask for 100+ pictures at once; feed them to the game a few at a time so its
	// frame never stalls on file reads.
	final java.util.ArrayDeque<Integer> imageQueue = new java.util.ArrayDeque<>();
	boolean imagePump = false;

	void requestImage(int code) {
		imageQueue.add(code);
		if (!imagePump) {
			imagePump = true;
			ui.post(this::pumpImages);
		}
	}

	void pumpImages() {
		for (int i = 0; i < 6 && !imageQueue.isEmpty(); i++) {
			final int code = imageQueue.poll();
			callNative(() -> EpNativeActivity.dualScreenRequestImage(code));
		}
		if (imageQueue.isEmpty())
			imagePump = false;
		else
			ui.postDelayed(this::pumpImages, 60);
	}

	void cardImage(int code, byte[] image) {
		decoder.execute(() -> {
		final Bitmap bmp = image != null ? decodeThumb(image) : null;
		ui.post(() -> {
			if (bmp != null) {
				thumbs.put(code, bmp);
			} else {
				// Still downloading: ask again in a moment (the game fetches it meanwhile)
				final Integer tries = thumbTries.get(code);
				final int n = tries == null ? 0 : tries;
				if (n < 10) {
					thumbTries.put(code, n + 1);
					ui.postDelayed(() -> requestImage(code), 1500);
				} else {
					thumbsPending.remove(code);
				}
			}
			if (presentation != null)
				presentation.refreshThumbs();
		});
		});
	}

	void setController(boolean active) {
		ui.post(() -> {
			controller = active;
			if (presentation != null)
				presentation.bindControls();
		});
	}

	volatile int keyboardFlags = 0;
	// read by the game thread when Back is pressed (see back())
	volatile boolean pickOpen = false; // a card of the open list shows its actions
	volatile boolean viewerOpen = false, pickerOpen = false, confirmOpen = false, dirtyEditing = false;

	/** Back button: close what this screen has open, or guard unsaved deck edits. */
	boolean back() {
		if (presentation == null)
			return false;
		if (viewerOpen) {
			ui.post(() -> presentation.closeViewer());
			return true;
		}
		if (pickOpen) {
			ui.post(() -> {
				if (presentation != null)
					presentation.dropPick();
			});
			return true;
		}
		if (confirmOpen) {
			ui.post(() -> presentation.cancelConfirm());
			return true;
		}
		if (pickerOpen) {
			ui.post(() -> presentation.closePicker());
			return true;
		}
		if (dirtyEditing) {
			ui.post(() -> presentation.confirmExit());
			return true;
		}
		return false;
	}

	void keyboardHint(int flags) {
		keyboardFlags = flags;
	}

	/** Opens the companion keyboard if the second screen is showing; false = use Android's. */
	boolean showKeyboard(String current) {
		if (presentation == null)
			return false;
		final int flags = keyboardFlags;
		keyboardFlags = 0;
		ui.post(() -> {
			if (presentation != null)
				presentation.openKeyboard(nz(current), flags);
			else
				((EpNativeActivity) activity).showSystemDialog(nz(current));
		});
		return true;
	}

	void nav(String cmd) {
		ui.post(() -> {
			if (presentation != null)
				presentation.nav(nz(cmd));
		});
	}

	void padPressed(String which) {
		// no on-screen feedback: the game screen already reacts to the press
	}

	void nextTab() {
		ui.post(() -> {
			tab = (tab + 1) % tabCount();
			if (presentation != null)
				presentation.bindTabs();
		});
	}

	static void append(ArrayList<String> list, String line) {
		list.add(line);
		while (list.size() > MAX_LINES)
			list.remove(0);
	}

	static String nz(String s) {
		return s == null ? "" : s;
	}

	/** Grid tiles are small: half-size, 16-bit pictures keep hundreds of them in memory. */
	static Bitmap decodeThumb(byte[] data) {
		try {
			final var bounds = new BitmapFactory.Options();
			bounds.inJustDecodeBounds = true;
			BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
			int sample = 1;
			while (bounds.outHeight / (sample * 2) >= 240)
				sample *= 2;
			final var opts = new BitmapFactory.Options();
			opts.inSampleSize = sample;
			opts.inPreferredConfig = Bitmap.Config.RGB_565;
			return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
		} catch (Exception | OutOfMemoryError e) {
			return null;
		}
	}

	static Bitmap decode(byte[] data, int maxHeight) {
		try {
			final var bounds = new BitmapFactory.Options();
			bounds.inJustDecodeBounds = true;
			BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
			int sample = 1;
			while (bounds.outHeight / (sample * 2) >= maxHeight)
				sample *= 2;
			final var opts = new BitmapFactory.Options();
			opts.inSampleSize = sample;
			return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
		} catch (Exception | OutOfMemoryError e) {
			Log.w(TAG, "Couldn't decode card image: " + e);
			return null;
		}
	}

	/* ---------------- drawing helpers ---------------- */

	/** A thin text cursor drawn between two letters without taking any width. */
	static final class CaretSpan extends android.text.style.ReplacementSpan {
		final int color, width;

		CaretSpan(int color, int width) {
			this.color = color;
			this.width = width;
		}

		@Override
		public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
			if (fm != null)
				paint.getFontMetricsInt(fm); // full line height even with no letters around it
			return 0;
		}

		@Override
		public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
			final int old = paint.getColor();
			paint.setColor(color);
			canvas.drawRect(x - width / 2f, top, x + width / 2f, bottom, paint);
			paint.setColor(old);
		}
	}

	/** Dark gradient with a faint hexagon grid and two soft glows, like the game's backdrop. */
	static final class HexBackground extends Drawable {
		final Paint fill = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
		final float hex;
		final Theme theme;
		Bitmap cache = null;

		HexBackground(Theme theme, float hexSize) {
			this.theme = theme;
			hex = hexSize;
			line.setStyle(Paint.Style.STROKE);
			line.setStrokeWidth(Math.max(1f, hexSize / 30f));
			line.setColor(theme.hexLine);
		}

		@Override
		protected void onBoundsChange(Rect bounds) {
			super.onBoundsChange(bounds);
			cache = null;
		}

		@Override
		public void draw(Canvas canvas) {
			final Rect b = getBounds();
			if (b.width() <= 0 || b.height() <= 0)
				return;
			// Static picture: render once per size, then just blit it.
			if (cache == null || cache.getWidth() != b.width() || cache.getHeight() != b.height()) {
				try {
					cache = Bitmap.createBitmap(b.width(), b.height(), Bitmap.Config.ARGB_8888);
				} catch (OutOfMemoryError e) {
					cache = null;
					paint(canvas, b.width(), b.height());
					return;
				}
				paint(new Canvas(cache), b.width(), b.height());
			}
			canvas.drawBitmap(cache, b.left, b.top, null);
		}

		void paint(Canvas canvas, int width, int height) {
			fill.setShader(new LinearGradient(0, 0, 0, height, theme.bgTop, theme.bgBottom, Shader.TileMode.CLAMP));
			canvas.drawRect(0, 0, width, height, fill);
			final float r = Math.max(width, height) * 0.6f;
			glow.setShader(new RadialGradient(width * 0.95f, height * 0.05f, r, theme.glowA, Color.TRANSPARENT, Shader.TileMode.CLAMP));
			canvas.drawRect(0, 0, width, height, glow);
			glow.setShader(new RadialGradient(width * 0.05f, height * 1.0f, r * 0.8f, theme.glowB, Color.TRANSPARENT, Shader.TileMode.CLAMP));
			canvas.drawRect(0, 0, width, height, glow);
			final float w = (float) Math.sqrt(3) * hex, h = 1.5f * hex;
			final Path p = new Path();
			int row = 0;
			for (float y = -hex; y < height + hex; y += h, row++) {
				for (float x = (row % 2 == 0 ? 0 : w / 2) - w; x < width + w; x += w) {
					p.rewind();
					for (int i = 0; i < 6; i++) {
						final double a = Math.toRadians(60 * i - 30);
						final float px = x + (float) (hex * Math.cos(a)), py = y + (float) (hex * Math.sin(a));
						if (i == 0)
							p.moveTo(px, py);
						else
							p.lineTo(px, py);
					}
					p.close();
					canvas.drawPath(p, line);
				}
			}
		}

		@Override
		public void setAlpha(int alpha) {
		}

		@Override
		public void setColorFilter(ColorFilter colorFilter) {
		}

		@Override
		public int getOpacity() {
			return PixelFormat.OPAQUE;
		}
	}

	/** Lays children out left to right, wrapping onto new lines; centres each line. */
	/** Small, quick animations in the spirit of the game's duel UI. */
	static final class Fx {
		/** a panel rises into place, like a card being drawn */
		static void rise(View v) {
			v.setAlpha(0f);
			v.setTranslationY(v.getResources().getDisplayMetrics().density * 40);
			v.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(new DecelerateInterpolator(1.6f)).start();
		}

		/** cards and answers turn face-up one after another */
		static void flipIn(View v, long delay) {
			v.setCameraDistance(v.getResources().getDisplayMetrics().density * 6000);
			v.setRotationY(-80f);
			v.setAlpha(0f);
			v.setScaleX(0.9f);
			v.setScaleY(0.9f);
			v.animate().rotationY(0f).alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(delay).setDuration(240)
					.setInterpolator(new OvershootInterpolator(1.1f)).start();
		}

		/** a question flashes in like an effect activation */
		static void shine(View v) {
			v.setScaleX(1.25f);
			v.setScaleY(1.25f);
			v.setAlpha(0f);
			v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260).setInterpolator(new OvershootInterpolator(1.4f)).start();
		}

		/** the current phase pulses when it changes */
		static void pulse(View v) {
			v.setScaleX(1.25f);
			v.setScaleY(1.25f);
			v.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(new OvershootInterpolator(2f)).start();
		}

		/** a frame that keeps flashing for as long as it's on screen */
		static void blink(View v) {
			final var a = android.animation.ObjectAnimator.ofFloat(v, "alpha", 1f, 0.15f);
			a.setDuration(520);
			a.setRepeatMode(android.animation.ValueAnimator.REVERSE);
			a.setRepeatCount(android.animation.ValueAnimator.INFINITE);
			v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
				@Override
				public void onViewAttachedToWindow(View view) {
					a.start();
				}

				@Override
				public void onViewDetachedFromWindow(View view) {
					a.cancel();
				}
			});
		}

		/** buttons sink a little under the finger */
		static void pressable(View v) {
			v.setOnTouchListener((view, e) -> {
				switch (e.getActionMasked()) {
					case MotionEvent.ACTION_DOWN:
						view.animate().scaleX(0.94f).scaleY(0.94f).setDuration(70).start();
						break;
					case MotionEvent.ACTION_UP:
					case MotionEvent.ACTION_CANCEL:
						view.animate().scaleX(1f).scaleY(1f).setDuration(120).setInterpolator(new OvershootInterpolator(2f)).start();
						break;
					default:
						break;
				}
				return false; // the click still goes through
			});
		}

		/** switching tabs: the new view slides in */
		static void slideIn(View v, boolean fromRight) {
			v.setAlpha(0f);
			v.setTranslationX(v.getResources().getDisplayMetrics().density * (fromRight ? 36 : -36));
			v.animate().alpha(1f).translationX(0f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
		}
	}

	/** Card picture box that keeps the card's shape at whatever width it gets. */
	static final class AspectFrame extends FrameLayout {
		AspectFrame(Context c) {
			super(c);
		}

		@Override
		protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
			final int w = MeasureSpec.getSize(widthMeasureSpec);
			super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
					MeasureSpec.makeMeasureSpec(Math.round(w * 1.46f), MeasureSpec.EXACTLY));
		}
	}

	/** Even grid that fills the whole width: as many columns as fit, every tile the same size. */
	static final class TileGrid extends ViewGroup {
		final int gap, minTile;
		int cols = 1, tileW = 0, offsetX = 0;

		int caption() {
			return Math.round(18 * getResources().getDisplayMetrics().scaledDensity);
		}

		TileGrid(Context c, int gap, int minTile) {
			super(c);
			this.gap = gap;
			this.minTile = minTile;
		}

		@Override
		protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
			final int width = MeasureSpec.getSize(widthMeasureSpec);
			final int inner = width - getPaddingLeft() - getPaddingRight();
			final int n = Math.max(1, getChildCount());
			// the visible height of the scroll area: choose the biggest tiles that still fit on
			// one screen; only long lists fall back to small tiles and scrolling
			int avail = getParent() instanceof View ? ((View) getParent()).getHeight() : 0;
			if (avail <= 0)
				avail = inner * 2 / 3;
			avail -= getPaddingTop() + getPaddingBottom();
			final int caption = caption();
			final int maxW = inner * 2 / 5; // one card alone still leaves room around it
			int best = -1;
			for (int c = 1; c <= n; c++) {
				int w = Math.min(maxW, (inner - (c - 1) * gap) / c);
				final int rows = (n + c - 1) / c;
				final int hFit = (avail - (rows - 1) * gap) / rows - caption;
				w = Math.min(w, Math.round(hFit / 1.46f));
				if (w > best) {
					best = w;
					cols = c;
				}
			}
			if (best < minTile) { // too many to fit: small tiles, scroll
				cols = Math.max(3, (inner + gap) / (minTile + gap));
				best = (inner - (cols - 1) * gap) / cols;
			}
			tileW = Math.max(1, best);
			// centre the block of tiles
			final int used = cols * tileW + (cols - 1) * gap;
			offsetX = Math.max(0, (inner - Math.min(cols, n) * tileW - (Math.min(cols, n) - 1) * gap) / 2);
			int height = 0, rowH = 0;
			for (int i = 0; i < getChildCount(); i++) {
				final View v = getChildAt(i);
				v.measure(MeasureSpec.makeMeasureSpec(tileW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
				rowH = Math.max(rowH, v.getMeasuredHeight());
				if (i % cols == cols - 1 || i == getChildCount() - 1) {
					height += rowH + (height > 0 ? gap : 0);
					rowH = 0;
				}
			}
			setMeasuredDimension(width, height + getPaddingTop() + getPaddingBottom());
		}

		@Override
		protected void onLayout(boolean changed, int l, int t, int r, int b) {
			int y = getPaddingTop(), rowH = 0;
			for (int i = 0; i < getChildCount(); i++) {
				final View v = getChildAt(i);
				final int col = i % cols;
				final int x = getPaddingLeft() + offsetX + col * (tileW + gap);
				v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
				rowH = Math.max(rowH, v.getMeasuredHeight());
				if (col == cols - 1) {
					y += rowH + gap;
					rowH = 0;
				}
			}
		}
	}

	static final class FlowLayout extends ViewGroup {
		final int gap;
		int align = 0; // -1 left, 0 centre, 1 right

		FlowLayout(Context context, int gap) {
			super(context);
			this.gap = gap;
		}

		@Override
		protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
			final int maxWidth = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
			int x = 0, y = 0, lineHeight = 0, widest = 0;
			for (int i = 0; i < getChildCount(); i++) {
				final View child = getChildAt(i);
				if (child.getVisibility() == GONE)
					continue;
				child.measure(MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
						MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
				if (x > 0 && x + child.getMeasuredWidth() > maxWidth) {
					x = 0;
					y += lineHeight + gap;
					lineHeight = 0;
				}
				x += child.getMeasuredWidth() + gap;
				widest = Math.max(widest, x - gap);
				lineHeight = Math.max(lineHeight, child.getMeasuredHeight());
			}
			// wrap_content: only as wide as the buttons, so a row can hold two flows side by side
			final int w = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(widthMeasureSpec)
					: Math.min(MeasureSpec.getSize(widthMeasureSpec), widest + getPaddingLeft() + getPaddingRight());
			setMeasuredDimension(w, y + lineHeight + getPaddingTop() + getPaddingBottom());
		}

		@Override
		protected void onLayout(boolean changed, int l, int t, int r, int b) {
			final int maxWidth = r - l - getPaddingLeft() - getPaddingRight();
			int i = 0, y = getPaddingTop();
			while (i < getChildCount()) {
				int lineWidth = 0, lineHeight = 0, end = i;
				while (end < getChildCount()) {
					final View c = getChildAt(end);
					if (c.getVisibility() == GONE) {
						end++;
						continue;
					}
					final int w = c.getMeasuredWidth();
					if (lineWidth > 0 && lineWidth + gap + w > maxWidth)
						break;
					lineWidth += (lineWidth > 0 ? gap : 0) + w;
					lineHeight = Math.max(lineHeight, c.getMeasuredHeight());
					end++;
				}
				int x = getPaddingLeft() + (align < 0 ? 0 : align > 0 ? maxWidth - lineWidth : (maxWidth - lineWidth) / 2);
				for (int k = i; k < end; k++) {
					final View c = getChildAt(k);
					if (c.getVisibility() == GONE)
						continue;
					final int cy = y + (lineHeight - c.getMeasuredHeight()) / 2;
					c.layout(x, cy, x + c.getMeasuredWidth(), cy + c.getMeasuredHeight());
					x += c.getMeasuredWidth() + gap;
				}
				y += lineHeight + gap;
				i = end;
			}
		}
	}

	/* ---------------- the actual secondary-screen UI ---------------- */

}

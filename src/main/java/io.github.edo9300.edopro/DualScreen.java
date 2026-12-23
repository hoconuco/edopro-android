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
	private static final String TAG = "EDOProDualScreen";
	private static final int MAX_LINES = 500;

	/* ---------------- themes ---------------- */

	private static final class Theme {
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

	private static final Theme[] THEMES = {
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

	private Theme T = THEMES[1]; // OLED Charcoal (set from prefs in the constructor)

	/* Matches the enums in porting_android.cpp */
	private static final int G_PHASE = 0, G_ACTION = 1, G_PROMPT = 2, G_DUEL = 3, G_DECK = 4, G_MENU = 5;
	private static final int R_PRIMARY = 1, R_SECONDARY = 2, R_PHASE_L = 3, R_PHASE_R = 4, R_SAVE = 5, R_FILTER = 6, R_DANGER = 7, R_EXIT = 8, R_MORE = 9;
	private static final int F_ENABLED = 1, F_PRESSED = 2, F_CURRENT = 4, F_INERT = 8, F_TOGGLE = 16;

	private static final class Control {
		int index, group, role, flags;
		String label;

		boolean has(int f) {
			return (flags & f) != 0;
		}
	}

	private static final class Item {
		int index;
		boolean selected;
		String name;
	}

	private static final class DeckInfo {
		String name = "", banlist = "", editName = "";
		boolean dirty;
		int main, monsters, spells, traps, extra, fusion, synchro, xyz, link, side;
	}

	private static final class CardEntry {
		int index, code, controller, location;
		boolean selected;
	}

	private static final class CardState {
		int code, inMain, inExtra, inSide, limit;
		boolean canAdd;
	}

	private final Activity activity;
	private final DisplayManager displayManager;
	private final SharedPreferences prefs;
	private final Handler ui = new Handler(Looper.getMainLooper());

	// Mirrored state (UI thread only)
	private int cardCode = 0;
	private String cardName = "", cardInfo = "", cardData = "", cardSet = "", cardPasscode = "", cardText = "";
	private Bitmap cardImage = null;
	private byte[] cardImageBytes = null;
	private final ArrayList<String> log = new ArrayList<>();
	private final ArrayList<String> chat = new ArrayList<>();
	private int tab = 0;
	private String mode = "menu";
	private int lpSelf = 0, lpOpp = 0, turn = 0;
	private String nameSelf = "", nameOpp = "";
	private boolean panelShown = false;
	private final ArrayList<String> prompts = new ArrayList<>();
	private final ArrayList<Control> controls = new ArrayList<>();
	private String settingsRaw = "";
	private final ArrayList<Item> decks = new ArrayList<>(), banlists = new ArrayList<>(), cardTypes = new ArrayList<>();
	private DeckInfo deckInfo = null;
	private final ArrayList<int[]> deckCards = new ArrayList<>(); // {section, code}
	private final ArrayList<Integer> results = new ArrayList<>();
	private int resultCount = 0;
	private CardState cardState = null;
	private boolean controller = false;
	private String cardListKind = "", cardListTitle = "";
	private boolean fieldCancel = false;
	private String debugText = "";
	private final ArrayList<CardEntry> cardList = new ArrayList<>();
	private final android.util.LruCache<Integer, Bitmap> thumbs = new android.util.LruCache<>(220);
	private final java.util.HashSet<Integer> thumbsPending = new java.util.HashSet<>();
	private final java.util.HashMap<Integer, Integer> thumbTries = new java.util.HashMap<>();

	private CompanionPresentation presentation = null;
	private boolean started = false;

	static boolean isSupported() {
		return Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1;
	}

	DualScreen(Activity activity) {
		this.activity = activity;
		this.displayManager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
		this.prefs = activity.getSharedPreferences("dual_screen", Context.MODE_PRIVATE);
		final String themeId = prefs.getString("theme", "oled");
		for (Theme t : THEMES)
			if (t.id.equals(themeId))
				T = t;
	}

	private void setTheme(Theme theme) {
		if (theme == T)
			return;
		T = theme;
		prefs.edit().putString("theme", theme.id).apply();
		// Rebuild the screen with the new colours
		dismiss();
		updatePresentation();
		applyGameBackground();
	}

	private boolean matchGameBackground() {
		return prefs.getBoolean("match_game_bg", true);
	}

	private void setMatchGameBackground(boolean match) {
		prefs.edit().putBoolean("match_game_bg", match).apply();
		applyGameBackground();
	}

	/** "EDOPro DS" wordmark for the game screen's main menu. */
	private static void paintTitle(Canvas canvas, Theme theme, int w, int h) {
		final float size = h * 0.17f;
		final var p = new Paint(Paint.ANTI_ALIAS_FLAG);
		p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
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

	private boolean backgroundSent = false;
	private volatile int backgroundGeneration = 0;

	/** Paints the same hex backdrop for the game screen (or restores the game's own). */
	private void applyGameBackground() {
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

	/** Face buttons printed Nintendo style (A right, B bottom), like the Retroid/AYN handhelds. */
	private boolean nintendoLayout() {
		final String maker = (Build.MANUFACTURER + " " + Build.BRAND + " " + Build.MODEL).toLowerCase(Locale.ROOT);
		final boolean guess = maker.contains("retroid") || maker.contains("moorechip") || maker.contains("ayn");
		return prefs.getBoolean("nintendo_layout", guess);
	}

	private void setNintendoLayout(boolean nintendo) {
		prefs.edit().putBoolean("nintendo_layout", nintendo).apply();
		try {
			EpNativeActivity.dualScreenSetNintendoLayout(nintendo);
		} catch (UnsatisfiedLinkError ignored) {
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
	private Display findSecondaryDisplay() {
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
	private static boolean isPhysical(Display d) {
		try {
			final int type = (int) Display.class.getMethod("getType").invoke(d);
			return type == 1 || type == 2;
		} catch (Throwable t) {
			return false;
		}
	}

	private static boolean isOn(Display d) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH)
			return d.getState() != Display.STATE_OFF;
		return true;
	}

	private void updatePresentation() {
		if (!started || activity.isFinishing())
			return;
		final Display target = findSecondaryDisplay();
		if (presentation != null && (target == null || presentation.getDisplay().getDisplayId() != target.getDisplayId()))
			dismiss();
		if (target == null || presentation != null)
			return;
		try {
			presentation = new CompanionPresentation(activity, target);
			presentation.show();
			setNativeActive(true);
			setNintendoLayout(nintendoLayout());
			Log.i(TAG, "Showing companion screen on display " + target.getDisplayId() + " (" + target.getName() + ")");
		} catch (RuntimeException e) {
			Log.w(TAG, "Couldn't show companion screen: " + e.getMessage());
			presentation = null;
		}
	}

	private void dismiss() {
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
	private static void setNativeActive(boolean active) {
		try {
			EpNativeActivity.dualScreenSetActive(active);
		} catch (UnsatisfiedLinkError e) {
			Log.w(TAG, "Native side not ready: " + e);
		}
	}

	private interface NativeCall {
		void run();
	}

	private static void callNative(NativeCall call) {
		try {
			call.run();
		} catch (UnsatisfiedLinkError e) {
			Log.w(TAG, "Native side not ready: " + e);
		}
	}

	private static void click(int index) {
		callNative(() -> EpNativeActivity.dualScreenClick(index));
	}

	/* ---------------- updates from native (any thread) ---------------- */

	// Pictures are decoded on a worker thread (never on the game's), newest last; recently shown
	// cards are kept decoded so sweeping the cursor back and forth over a hand is instant.
	private final java.util.concurrent.ExecutorService decoder = java.util.concurrent.Executors.newSingleThreadExecutor();
	private final android.util.LruCache<Integer, Bitmap> artCache = new android.util.LruCache<>(8);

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

	private void applyCard(int code, String name, String info, String data, String set, String passcode, String text, byte[] image, Bitmap bmp) {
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

	private static Item item(String[] f) {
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
		final var newSettings = new StringBuilder();
		final var newCards = new ArrayList<CardEntry>();
		final var newDeckCards = new ArrayList<int[]>();
		final var newResults = new ArrayList<Integer>();
		int newResultCount = 0;
		String listKind = "", listTitle = "";
		boolean newFieldCancel = false;
		String newDebug = "";
		DeckInfo newDeckInfo = null;
		CardState newCardState = null;
		String newMode = "menu";
		boolean newPanel = false;
		int lp0 = 0, lp1 = 0, t = 0;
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
		final int flp0 = lp0, flp1 = lp1, ft = t;
		final DeckInfo fDeck = newDeckInfo;
		final CardState fCard = newCardState;
		final String fListKind = listKind, fListTitle = listTitle;
		final boolean fFieldCancel = newFieldCancel;
		final String fDebug = newDebug;
		final int fResultCount = newResultCount;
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
			debugText = fDebug;
			cardListTitle = fListTitle;
			cardList.clear();
			cardList.addAll(newCards);
			if (presentation != null)
				presentation.bindControls();
		});
	}

	/** Thumbnail for the card lists; asks the game for the picture the first time. */
	private Bitmap thumb(int code) {
		if (code == 0)
			return null;
		final Bitmap b = thumbs.get(code);
		if (b == null && thumbsPending.add(code))
			requestImage(code);
		return b;
	}

	// A grid can ask for 100+ pictures at once; feed them to the game a few at a time so its
	// frame never stalls on file reads.
	private final java.util.ArrayDeque<Integer> imageQueue = new java.util.ArrayDeque<>();
	private boolean imagePump = false;

	private void requestImage(int code) {
		imageQueue.add(code);
		if (!imagePump) {
			imagePump = true;
			ui.post(this::pumpImages);
		}
	}

	private void pumpImages() {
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

	private volatile int keyboardFlags = 0;
	// read by the game thread when Back is pressed (see back())
	private volatile boolean viewerOpen = false, pickerOpen = false, confirmOpen = false, dirtyEditing = false;

	/** Back button: close what this screen has open, or guard unsaved deck edits. */
	boolean back() {
		if (presentation == null)
			return false;
		if (viewerOpen) {
			ui.post(() -> presentation.closeViewer());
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
			tab = (tab + 1) % 3;
			if (presentation != null)
				presentation.bindTabs();
		});
	}

	private static void append(ArrayList<String> list, String line) {
		list.add(line);
		while (list.size() > MAX_LINES)
			list.remove(0);
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}

	/** Grid tiles are small: half-size, 16-bit pictures keep hundreds of them in memory. */
	private static Bitmap decodeThumb(byte[] data) {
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

	private static Bitmap decode(byte[] data, int maxHeight) {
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
	private static final class CaretSpan extends android.text.style.ReplacementSpan {
		private final int color, width;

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
	private static final class HexBackground extends Drawable {
		private final Paint fill = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final float hex;
		private final Theme theme;
		private Bitmap cache = null;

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

		private void paint(Canvas canvas, int width, int height) {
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
	private static final class Fx {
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
	private static final class AspectFrame extends FrameLayout {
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
	private static final class TileGrid extends ViewGroup {
		private final int gap, minTile;
		private int cols = 1, tileW = 0, offsetX = 0;

		private int caption() {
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

	private static final class FlowLayout extends ViewGroup {
		private final int gap;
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

	private final class CompanionPresentation extends Presentation {
		// card
		private ImageView image;
		private TextView name, details, text, placeholder;
		private ScrollView textScroll;
		private View cardView;
		// lists
		private ListView list, picker;
		private LineAdapter lineAdapter;
		private ItemAdapter itemAdapter;
		// menu
		private ScrollView homeView, themesView, settingsView;
		private LinearLayout settingsList;
		private String settingsBuilt = null;
		private int settingsOpenCombo = -1;
		private FlowLayout homeFlow;
		private LinearLayout themesList;
		// duel
		private LinearLayout status, actionsPanel, phaseRow, toolsRow, pilesRow;
		private boolean wasChoosing = false;
		private FrameLayout contentFrame;
		private String lastPhase = "";
		private String lastChoiceKey = "";
		private FlowLayout actionsFlow, duelFlow, pilesFlow;
		private TextView statusSelf, statusOpp, statusTurn, actionsTitle, pilesTitle;
		// deck editor
		private LinearLayout deckHeader, deckPanel, confirmRow;
		private TextView deckName, deckStats, deckDirty, cardCount, confirmText;
		private FlowLayout cardFlow, filterFlow, deckFlow;
		// chrome
		private LinearLayout legend;
		private final TextView[] tabs = new TextView[3];
		private TextView flashView;
		private FrameLayout viewer;
		private ImageView viewerImage;
		private TextView viewerName, viewerDetails, viewerText;
		private ScrollView viewerScroll;
		private int viewerWanted = 0; // card asked for with a long press, shown when its data arrives
		private String lastKey = null;
		private int pendingDeck = -1; // deck the user tapped while having unsaved changes
		private boolean pendingExit = false; // Back pressed in the deck editor with unsaved changes
		private TextView toast;

		void cancelConfirm() {
			pendingDeck = -1;
			pendingExit = false;
			lastKey = null;
			bindControls();
		}

		void closePicker() {
			pickerKind = 0;
			lastKey = null;
			bindControls();
		}

		void confirmExit() {
			pendingExit = true;
			lastKey = null;
			bindControls();
		}

		void showToast(String text) {
			if (toast == null)
				return;
			toast.setText(text);
			toast.animate().cancel();
			toast.setVisibility(View.VISIBLE);
			toast.setAlpha(1f);
			toast.animate().alpha(0f).setStartDelay(1400).setDuration(400)
					.withEndAction(() -> toast.setVisibility(View.GONE)).start();
		}
		// card lists (searches, materials, Extra Deck, piles)
		private LinearLayout cardsPanel;
		private TextView cardsTitle, cardsDetail, debugLine;
		private String bindError = "";
		private ViewGroup cardsFlow;
		private ScrollView choiceCardsScroll, choiceTextScroll;
		private TextView choiceText, choiceSub;
		private LinearLayout choiceOptions;
		private boolean choiceActive = false;
		private boolean cardsDetailOn = false;
		private LinearLayout cardsButtons;
		private View chatBar;
		private boolean pilesOpponent = false;
		private boolean moreOpen = false;
		// controller navigation of this screen
		private boolean navOn = false;
		private View navRing, navFocus;
		private FrameLayout navFrame;
		private final Rect navLast = new Rect();
		private long lastTabStep = 0;

		void nav(String cmd) {
			if (navFrame == null)
				return;
			switch (cmd) {
				case "on":
					navOn = true;
					if (!usable(navFocus))
						navFocus = nearest(navLast.isEmpty() ? null : navLast);
					break;
				case "off":
					navOn = false;
					break;
				case "up":
				case "down":
				case "left":
				case "right":
					navOn = true;
					move(cmd);
					break;
				case "press":
					if (usable(navFocus))
						press(navFocus, false);
					break;
				case "hold":
					if (usable(navFocus))
						press(navFocus, true);
					break;
				case "tabprev":
				case "tabnext": {
					final long now = android.os.SystemClock.uptimeMillis();
					if (now - lastTabStep < 180)
						return; // the same press can arrive as a key and as a trigger axis
					lastTabStep = now;
					tab = (tab + (cmd.equals("tabnext") ? 1 : 2)) % 3;
					pickerKind = 0;
					lastKey = null;
					bindControls();
					break;
				}
				case "start":
					startShortcut();
					break;
				case "kb:backspace":
				case "kb:cancel":
				case "kb:enter":
				case "kb:left":
				case "kb:right":
				case "kb:page":
				case "kb:shift":
				case "kb:space":
					kbCommand(cmd.substring(3));
					break;
				default:
					if (cmd.startsWith("toast:")) {
						showToast(cmd.substring(6));
						return;
					}
					if (cmd.startsWith("scroll ")) {
						try {
							scrollContent(Integer.parseInt(cmd.substring(7)));
						} catch (NumberFormatException ignored) {
						}
					}
					return;
			}
			bindLegend();
			updateRing();
		}

		/* ---- on-screen keyboard (replaces Android's popup while this screen is up) ---- */

		private FrameLayout kb;
		private TextView kbText;
		private LinearLayout kbRows;
		private final StringBuilder kbValue = new StringBuilder();
		private int kbCursor = 0;
		private boolean kbShift = false, kbSymbols = false, kbPassword = false, kbAccepting = false;
		private String kbOriginal = "";

		private void buildKeyboard(FrameLayout frame) {
			kb = new FrameLayout(getContext());
			kb.setBackgroundColor(Color.argb(250, 0, 0, 0));
			kb.setClickable(true); // nothing underneath reacts while typing
			kb.setVisibility(View.GONE);
			final var col = new LinearLayout(getContext());
			col.setOrientation(LinearLayout.VERTICAL);
			col.setPadding(dp(8), dp(8), dp(8), dp(8));
			final var field = new LinearLayout(getContext());
			field.setOrientation(LinearLayout.HORIZONTAL);
			field.setGravity(Gravity.CENTER_VERTICAL);
			final var fieldBg = new GradientDrawable();
			fieldBg.setColor(T.panel);
			fieldBg.setStroke(dp(2), T.highlight);
			fieldBg.setCornerRadius(dp(3));
			field.setBackground(fieldBg);
			field.setPadding(dp(12), dp(10), dp(12), dp(10));
			kbText = label(22, T.text);
			kbText.setSingleLine(true);
			kbText.setIncludeFontPadding(true);
			kbText.setGravity(Gravity.CENTER_VERTICAL);
			// one line tall whether empty or not
			kbText.setMinHeight((int) (kbText.getPaint().getFontMetrics().bottom - kbText.getPaint().getFontMetrics().top) + dp(4));
			kbText.setEllipsize(TextUtils.TruncateAt.START);
			field.addView(kbText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			col.addView(field);
			final var help = label(12, T.subtle);
			help.setText("Y enter • B delete • X cancel • L/R move • L2 symbols • R2 shift • Select space");
			col.addView(help, matchWrap(dp(4)));
			kbRows = new LinearLayout(getContext());
			kbRows.setOrientation(LinearLayout.VERTICAL);
			col.addView(kbRows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			kb.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			frame.addView(kb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		}

		void openKeyboard(String current, int flags) {
			kbOriginal = current;
			kbValue.setLength(0);
			kbValue.append(current);
			kbCursor = kbValue.length();
			kbPassword = (flags & 1) != 0;
			kbSymbols = (flags & 2) != 0; // number boxes open on the page with the digits
			kbShift = false;
			kbAccepting = true;
			viewer.setVisibility(View.GONE);
			kb.setVisibility(View.VISIBLE);
			kb.bringToFront();
			navRing.bringToFront();
			renderKeyboard();
			callNative(() -> EpNativeActivity.dualScreenSetKeyboard(true));
			// the controller starts on the keys
			navOn = true;
			navFocus = null;
			ui.post(() -> {
				navFocus = nearest(null);
				updateRing();
			});
		}

		private void closeKeyboard(boolean accept) {
			if (!kbAccepting)
				return;
			kbAccepting = false;
			kb.setVisibility(View.GONE);
			callNative(() -> EpNativeActivity.dualScreenSetKeyboard(false));
			final String text = accept ? kbValue.toString() : kbOriginal;
			// same answer the system dialog gives: fills the game's box, enter on accept
			EpNativeActivity.putMessageBoxResult(text, accept);
			navFocus = null;
			updateRing();
		}

		private long kbToggleAt = 0;

		private void kbCommand(String c) {
			if (kb == null || kb.getVisibility() != View.VISIBLE)
				return;
			if (c.equals("page") || c.equals("shift")) {
				// L2/R2 can arrive twice (as a button and as a trigger): toggle once
				final long now = android.os.SystemClock.uptimeMillis();
				if (now - kbToggleAt < 250)
					return;
				kbToggleAt = now;
			}
			switch (c) {
				case "backspace":
					if (kbCursor > 0) {
						kbValue.deleteCharAt(kbCursor - 1);
						kbCursor--;
					}
					break;
				case "cancel": closeKeyboard(false); return;
				case "enter": closeKeyboard(true); return;
				case "left": kbCursor = Math.max(0, kbCursor - 1); break;
				case "right": kbCursor = Math.min(kbValue.length(), kbCursor + 1); break;
				case "page": kbSymbols = !kbSymbols; renderKeyboard(); break;
				case "shift": kbShift = !kbShift; renderKeyboard(); break;
				case "space": kbType(" "); return;
				default: break;
			}
			updateKbText();
		}

		private void kbType(String s) {
			kbValue.insert(kbCursor, s);
			kbCursor += s.length();
			if (kbShift && !kbSymbols) {
				kbShift = false; // one capital, like a phone keyboard
				renderKeyboard();
			}
			updateKbText();
		}

		private void updateKbText() {
			final String shown;
			if (kbPassword) {
				final var sb = new StringBuilder();
				for (int i = 0; i < kbValue.length(); i++)
					sb.append('\u2022');
				shown = sb.toString();
			} else {
				shown = kbValue.toString();
			}
			final var sb = new SpannableStringBuilder(shown.substring(0, kbCursor));
			final int caret = sb.length();
			sb.append('\u200B'); // zero-width: the caret takes no room between letters
			sb.setSpan(new CaretSpan(T.highlight, dp(2)), caret, caret + 1, 0);
			sb.append(shown.substring(kbCursor));
			kbText.setText(sb);
		}

		private void renderKeyboard() {
			final String focused = navFocus instanceof TextView ? String.valueOf(((TextView) navFocus).getText()) : null;
			kbRows.removeAllViews();
			final String[][] letters = {
					{"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
					{"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
					{"a", "s", "d", "f", "g", "h", "j", "k", "l", "-"},
					{"\u21E7", "z", "x", "c", "v", "b", "n", "m", "'", "\u232B"}};
			final String[][] symbols = {
					{"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
					{"@", "#", "$", "%", "&", "*", "+", "=", "(", ")"},
					{"!", "?", "\"", ":", ";", "/", "_", "<", ">", "~"},
					{"[", "]", "{", "}", "\\", "|", "^", "`", ".", "\u232B"}};
			for (String[] row : kbSymbols ? symbols : letters) {
				final var line = new LinearLayout(getContext());
				line.setOrientation(LinearLayout.HORIZONTAL);
				for (String k : row)
					line.addView(key(k), keyLp(1f));
				kbRows.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			}
			final var last = new LinearLayout(getContext());
			last.setOrientation(LinearLayout.HORIZONTAL);
			last.addView(key(kbSymbols ? "ABC" : "?123"), keyLp(1.4f));
			last.addView(key("\uD83C\uDF10"), keyLp(1f));
			last.addView(key(","), keyLp(1f));
			last.addView(key("space"), keyLp(3.6f));
			last.addView(key("."), keyLp(1f));
			last.addView(key("\u25C0"), keyLp(1f));
			last.addView(key("\u25B6"), keyLp(1f));
			last.addView(key("\u23CE"), keyLp(1.6f));
			kbRows.addView(last, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			updateKbText();
			// keep the highlight on the same key after switching page or case
			if (focused != null && navOn) {
				ui.post(() -> {
					for (View v : candidates())
						if (v instanceof TextView && String.valueOf(((TextView) v).getText()).equalsIgnoreCase(focused)) {
							navFocus = v;
							break;
						}
					updateRing();
				});
			}
		}

		private LinearLayout.LayoutParams keyLp(float weight) {
			final var lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
			lp.setMargins(dp(2), dp(2), dp(2), dp(2));
			return lp;
		}

		private View key(String k) {
			final boolean upper = kbShift && !kbSymbols && k.length() == 1 && Character.isLetter(k.charAt(0));
			final String label = upper ? k.toUpperCase(Locale.ROOT) : k;
			final var t = label(k.length() > 2 ? 14 : 19, T.btnText);
			t.setTypeface(Typeface.DEFAULT_BOLD);
			t.setGravity(Gravity.CENTER);
			t.setText(label);
			final boolean special = k.length() > 1 || k.equals("\u21E7") || k.equals("\u232B");
			final var bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
					special ? new int[]{T.btnBottom, T.btnBottom} : new int[]{T.btnTop, T.btnBottom});
			bg.setCornerRadius(dp(3));
			bg.setStroke(dp(1), k.equals("\u23CE") || (k.equals("\u21E7") && kbShift) ? T.highlight : T.btnEdge);
			t.setBackground(bg);
			t.setOnClickListener(v -> {
				switch (k) {
					case "\u21E7": kbCommand("shift"); break;
					case "\u232B": kbCommand("backspace"); break;
					case "?123":
					case "ABC": kbCommand("page"); break;
					case "space": kbType(" "); break;
					case "\u25C0": kbCommand("left"); break;
					case "\u25B6": kbCommand("right"); break;
					case "\u23CE": kbCommand("enter"); break;
					case "\uD83C\uDF10": {
						// Android's keyboard (other languages, voice): hand the text over
						final String text = kbValue.toString();
						kbAccepting = false;
						kb.setVisibility(View.GONE);
						callNative(() -> EpNativeActivity.dualScreenSetKeyboard(false));
						((EpNativeActivity) activity).showSystemDialog(text);
						updateRing();
						break;
					}
					default: kbType(label); break;
				}
			});
			return t;
		}

		/** Start: the most useful thing for the current screen. */
		private void startShortcut() {
			if (mode.equals("duel")) {
				callNative(() -> EpNativeActivity.dualScreenOpenPile(0x40)); // Extra Deck
			} else if (mode.equals("deck")) {
				for (Control c : controls)
					if (c.role == R_SAVE && c.has(F_ENABLED))
						click(c.index);
			}
		}

		private boolean usable(View v) {
			return v != null && v.getWindowToken() != null && v.isShown() && v.isEnabled();
		}

		private void press(View v, boolean hold) {
			if (v.getParent() instanceof ListView) {
				final ListView lv = (ListView) v.getParent();
				final int pos = lv.getPositionForView(v);
				if (pos != ListView.INVALID_POSITION)
					lv.performItemClick(v, pos, lv.getItemIdAtPosition(pos));
				return;
			}
			if (hold)
				v.performLongClick();
			else
				v.performClick();
		}

		private void collect(View v, List<View> out) {
			if (v.getVisibility() != View.VISIBLE || v == navRing)
				return;
			if (v.getParent() instanceof ListView || (v.isEnabled() && (v.hasOnClickListeners() || v.isLongClickable()))) {
				out.add(v);
				if (!(v instanceof ViewGroup) || v.hasOnClickListeners())
					return; // a button and its label count once
			}
			if (v instanceof ViewGroup) {
				final ViewGroup g = (ViewGroup) v;
				for (int i = 0; i < g.getChildCount(); i++)
					collect(g.getChildAt(i), out);
			}
		}

		private List<View> candidates() {
			final var out = new ArrayList<View>();
			// with the picture viewer open, only it counts
			collect(kb != null && kb.getVisibility() == View.VISIBLE ? kb
					: viewer.getVisibility() == View.VISIBLE ? viewer : navFrame, out);
			final var visible = new ArrayList<View>();
			final Rect r = new Rect();
			for (View v : out)
				if (v.isShown() && v.getGlobalVisibleRect(r) && r.width() > 0 && r.height() > 0)
					visible.add(v);
			return visible;
		}

		private Rect rectOf(View v) {
			final int[] at = new int[2];
			v.getLocationOnScreen(at);
			return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
		}

		private View nearest(Rect to) {
			View best = null;
			long bestScore = Long.MAX_VALUE;
			for (View v : candidates()) {
				final Rect r = rectOf(v);
				final long score = to == null ? (long) r.top * 10000 + r.left
						: (long) Math.pow(r.centerX() - to.centerX(), 2) + (long) Math.pow(r.centerY() - to.centerY(), 2);
				if (score < bestScore) {
					bestScore = score;
					best = v;
				}
			}
			return best;
		}

		private void move(String dir) {
			if (!usable(navFocus)) {
				navFocus = nearest(navLast.isEmpty() ? null : navLast);
				return;
			}
			final Rect cur = rectOf(navFocus);
			View best = null;
			long bestScore = Long.MAX_VALUE;
			for (View v : candidates()) {
				if (v == navFocus)
					continue;
				final Rect r = rectOf(v);
				final int dx = r.centerX() - cur.centerX(), dy = r.centerY() - cur.centerY();
				final int along, across;
				switch (dir) {
					case "up": along = -dy; across = Math.abs(dx); break;
					case "down": along = dy; across = Math.abs(dx); break;
					case "left": along = -dx; across = Math.abs(dy); break;
					default: along = dx; across = Math.abs(dy); break;
				}
				if (along <= dp(4))
					continue;
				// prefer what's straight ahead over what's merely close
				final long score = (long) along + 3L * across;
				if (score < bestScore) {
					bestScore = score;
					best = v;
				}
			}
			if (best == null && kb != null && kb.getVisibility() == View.VISIBLE)
				best = wrapAround(dir, cur);
			if (best == null) {
				// at the edge of a scrolled list: scroll it, the next press continues inside
				scrollContent(dir.equals("up") ? -dp(160) : dir.equals("down") ? dp(160) : 0);
				return;
			}
			navFocus = best;
			best.requestRectangleOnScreen(new Rect(0, 0, best.getWidth(), best.getHeight()), false);
		}

		/** Keyboard: past the last key of a row continue from the other end (q <- p, top <-> bottom). */
		private View wrapAround(String dir, Rect cur) {
			View best = null;
			long bestScore = Long.MAX_VALUE;
			final boolean horizontal = dir.equals("left") || dir.equals("right");
			for (View v : candidates()) {
				if (v == navFocus)
					continue;
				final Rect r = rectOf(v);
				final boolean sameLine = horizontal ? (r.top < cur.centerY() && r.bottom > cur.centerY())
						: (r.left < cur.centerX() && r.right > cur.centerX());
				if (!sameLine)
					continue;
				// the farthest key on the opposite side
				final long score;
				switch (dir) {
					case "left": score = -r.centerX(); break;   // rightmost
					case "right": score = r.centerX(); break;   // leftmost
					case "up": score = -r.centerY(); break;     // bottom row
					default: score = r.centerY(); break;        // top row
				}
				if (score < bestScore) {
					bestScore = score;
					best = v;
				}
			}
			return best;
		}

		/** Right stick (and D-pad at the end of a list): scroll whatever is showing. */
		private void scrollContent(int px) {
			if (px == 0)
				return;
			for (View v : new View[]{cardsPanel, gridScroll, list, picker, homeView, themesView, settingsView, cardView}) {
				if (v == null || v.getVisibility() != View.VISIBLE)
					continue;
				if (v == cardsPanel)
					v = cardsFlow.getParent() instanceof View ? (View) cardsFlow.getParent() : v;
				if (v == cardView)
					v = textScroll;
				if (v instanceof ListView)
					((ListView) v).smoothScrollBy(px, 0);
				else
					v.scrollBy(0, px);
				return;
			}
		}

		void updateRing() {
			if (navRing == null)
				return;
			if (!navOn || !controller) {
				navRing.setVisibility(View.GONE);
				return;
			}
			if (!usable(navFocus))
				navFocus = nearest(navLast.isEmpty() ? null : navLast);
			if (navFocus == null) {
				navRing.setVisibility(View.GONE);
				return;
			}
			final Rect r = rectOf(navFocus);
			navLast.set(r);
			final int[] base = new int[2];
			navFrame.getLocationOnScreen(base);
			final int grow = dp(3);
			final var lp = (FrameLayout.LayoutParams) navRing.getLayoutParams();
			final int w = r.width() + 2 * grow, h = r.height() + 2 * grow;
			final int x = r.left - base[0] - grow, y = r.top - base[1] - grow;
			if (lp.width != w || lp.height != h || lp.leftMargin != x || lp.topMargin != y) {
				lp.width = w;
				lp.height = h;
				lp.leftMargin = x;
				lp.topMargin = y;
				navRing.setLayoutParams(lp);
			}
			navRing.setVisibility(View.VISIBLE);
		}
		private boolean deckMoreOpen = false;
		private int pickerKind = 0; // 0 none, 1 decks, 2 banlists (opened from the deck header)
		private ScrollView gridScroll;
		private LinearLayout gridBox;
		private LinearLayout deckChips, findSection, toolsSection;

		/**
		 * The game's three chain buttons as one: each press moves to the next mode
		 * (Chain: OFF -> Always pause -> Chain: ON -> normal again).
		 */
		private View chainToggle(List<Control> options) {
			int on = -1;
			for (int i = 0; i < options.size(); i++)
				if (options.get(i).has(F_PRESSED))
					on = i;
			final String label = on < 0 ? "\u26D3 Chain: Normal" : "\u26D3 " + options.get(on).label;
			final int current = on;
			return button(label, 13, true, on >= 0, true, null, () -> {
				// pressing the active one releases it; the game keeps them exclusive
				final Control next = current < 0 ? options.get(0)
						: current < options.size() - 1 ? options.get(current + 1) : options.get(current);
				click(next.index);
			});
		}

		/** Mutually exclusive game toggles (chain options) drawn as one pill switch. */
		private View segmented(List<Control> options) {
			final var row = new LinearLayout(getContext());
			row.setOrientation(LinearLayout.HORIZONTAL);
			final var bg = new GradientDrawable();
			bg.setCornerRadius(dp(4));
			bg.setStroke(dp(1), T.btnEdge);
			row.setBackground(bg);
			row.setPadding(dp(2), dp(2), dp(2), dp(2));
			for (Control c : options) {
				final boolean on = c.has(F_PRESSED);
				final var t = label(13, on ? T.onHighlight : T.text);
				t.setTypeface(Typeface.DEFAULT_BOLD);
				t.setText(c.label);
				t.setPadding(dp(10), dp(6), dp(10), dp(6));
				if (on) {
					final var ob = new GradientDrawable();
					ob.setCornerRadius(dp(3));
					ob.setColor(T.highlight);
					t.setBackground(ob);
				}
				if (c.has(F_ENABLED))
					t.setOnClickListener(v -> click(c.index));
				row.addView(t);
			}
			return row;
		}

		CompanionPresentation(Context outer, Display display) {
			super(outer, display);
		}

		/* ---- small view factories ---- */

		private int dp(float v) {
			return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
		}

		private TextView label(float sp, int color) {
			final var tv = new TextView(getContext());
			tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
			tv.setTextColor(color);
			return tv;
		}

		private TextView heading(String s) {
			final var t = label(12, T.subtle);
			t.setTypeface(Typeface.DEFAULT_BOLD);
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
				t.setLetterSpacing(0.14f);
			t.setText(s.toUpperCase(Locale.ROOT));
			return t;
		}

		private GradientDrawable panelBg() {
			final var d = new GradientDrawable();
			d.setColor(T.panel);
			d.setCornerRadius(dp(4));
			d.setStroke(dp(1), T.border);
			return d;
		}

		private LinearLayout panel() {
			final var p = new LinearLayout(getContext());
			p.setOrientation(LinearLayout.VERTICAL);
			p.setBackground(panelBg());
			p.setPadding(dp(10), dp(8), dp(10), dp(10));
			return p;
		}

		private Drawable buttonBg(boolean highlight) {
			final var normal = new GradientDrawable();
			normal.setColor(T.btnBottom);
			normal.setCornerRadius(dp(4));
			normal.setStroke(dp(highlight ? 2 : 1), highlight ? T.highlight : T.btnEdge);
			final var pressed = new GradientDrawable();
			pressed.setColor(T.btnPressed);
			pressed.setCornerRadius(dp(4));
			pressed.setStroke(dp(2), T.highlight);
			final var states = new StateListDrawable();
			states.addState(new int[]{android.R.attr.state_pressed}, pressed);
			states.addState(new int[]{}, normal);
			return states;
		}

		private LinearLayout.LayoutParams matchWrap(int topMargin) {
			final var lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.topMargin = topMargin;
			return lp;
		}

		/** A controller glyph, coloured like the Duo's face buttons. */
		private TextView glyph(String which) {
			final var g = label(12, Color.WHITE);
			g.setTypeface(Typeface.DEFAULT_BOLD);
			g.setGravity(Gravity.CENTER);
			g.setText(which);
			final var bg = new GradientDrawable();
			int color = Color.rgb(90, 90, 110);
			final boolean nin = nintendoLayout();
			// Nintendo: red A, yellow B, blue X, green Y. Xbox: green A, red B, blue X, yellow Y.
			switch (which) {
				case "A": color = nin ? Color.rgb(220, 38, 38) : Color.rgb(16, 124, 16); break;
				case "B": color = nin ? Color.rgb(234, 179, 8) : Color.rgb(210, 36, 36); break;
				case "X": color = nin ? Color.rgb(37, 99, 235) : Color.rgb(24, 98, 214); break;
				case "Y": color = nin ? Color.rgb(22, 163, 74) : Color.rgb(230, 175, 0); break;
				default: break;
			}
			bg.setColor(color);
			if (which.length() == 1 && "ABXY".contains(which)) {
				bg.setShape(GradientDrawable.OVAL);
				g.setLayoutParams(new LinearLayout.LayoutParams(dp(22), dp(22)));
			} else {
				bg.setCornerRadius(dp(2));
				g.setPadding(dp(6), 0, dp(6), 0);
				g.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(22)));
			}
			g.setBackground(bg);
			return g;
		}

		/** A game-style button; {@code onTap} runs when pressed. */
		private View button(String text, float sp, boolean compact, boolean highlight, boolean enabled, String hint, Runnable onTap) {
			final var row = new LinearLayout(getContext());
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(Gravity.CENTER);
			row.setBackground(buttonBg(highlight));
			row.setPadding(dp(compact ? 12 : 18), dp(compact ? 8 : 12), dp(compact ? 12 : 18), dp(compact ? 8 : 12));
			row.setMinimumWidth(dp(compact ? 56 : 96));
			if (hint != null && controller) {
				final var g = glyph(hint);
				((LinearLayout.LayoutParams) g.getLayoutParams()).rightMargin = dp(8);
				row.addView(g);
			}
			final var t = label(sp, T.btnText);
			t.setTypeface(Typeface.DEFAULT_BOLD);
			t.setText(text);

			row.addView(t);
			row.setAlpha(enabled ? 1f : 0.4f);
			row.setEnabled(enabled);
			row.setClickable(enabled);
			if (enabled && onTap != null)
				row.setOnClickListener(v -> onTap.run());
			if (enabled)
				Fx.pressable(row);
			return row;
		}

		/** A button that presses the matching button in the game. */
		private View button(Control c, float sp, boolean compact) {
			String hint = null;
			switch (c.role) {
				case R_PRIMARY: hint = "Y"; break;
				case R_SECONDARY: hint = "X"; break;
				case R_PHASE_L: hint = "L"; break;
				case R_PHASE_R: hint = "R"; break;
				default: break;
			}
			final boolean highlight = c.role == R_PRIMARY || (c.has(F_TOGGLE) && c.has(F_PRESSED));
			return button(c.label, sp, compact, highlight, c.has(F_ENABLED), hint, () -> click(c.index));
		}

		/* ---- layout ---- */

		@Override
		protected void onCreate(Bundle savedInstanceState) {
			super.onCreate(savedInstanceState);
			// Keep keyboard/gamepad focus on the game window; touches still reach this screen.
			getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
					| WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

			final int pad = dp(6);
			final var root = new LinearLayout(getContext());
			root.setOrientation(LinearLayout.VERTICAL);
			root.setBackground(new HexBackground(T, dp(34)));
			root.setPadding(pad, pad, pad, pad);

			buildStatus(root);
			buildDeckHeader(root); // right under the status bar, where the eye lands when looking down
			buildContent(root);
			buildActions(root);
			buildDeckPanel(root);
			buildBottomBar(root);

			final var frame = new FrameLayout(getContext());
			frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			buildOverlays(frame);
			navRing = new View(getContext());
			final var ring = new GradientDrawable();
			ring.setCornerRadius(dp(4));
			ring.setStroke(dp(3), T.highlight);
			navRing.setBackground(ring);
			navRing.setVisibility(View.GONE);
			frame.addView(navRing, new FrameLayout.LayoutParams(0, 0));
			navFrame = frame;
			buildKeyboard(frame);
			frame.getViewTreeObserver().addOnGlobalLayoutListener(this::updateRing);
			frame.getViewTreeObserver().addOnScrollChangedListener(this::updateRing);
			setContentView(frame);

			bindCard(true);
			bindControls();
			bindTabs();
		}

		private void buildStatus(LinearLayout root) {
			status = panel();
			status.setPadding(dp(14), dp(8), dp(14), dp(8));
			final var lpRow = new LinearLayout(getContext());
			lpRow.setOrientation(LinearLayout.HORIZONTAL);
			lpRow.setGravity(Gravity.CENTER_VERTICAL);
			statusSelf = label(15, T.text);
			statusOpp = label(15, T.text);
			statusOpp.setGravity(Gravity.END);
			statusTurn = label(12, T.highlight);
			statusTurn.setTypeface(Typeface.DEFAULT_BOLD);
			statusTurn.setGravity(Gravity.CENTER);
			statusTurn.setLetterSpacing(0.15f);
			final var middle = new LinearLayout(getContext());
			middle.setOrientation(LinearLayout.VERTICAL);
			middle.setGravity(Gravity.CENTER_HORIZONTAL);
			middle.addView(statusTurn);
			phaseRow = new LinearLayout(getContext());
			phaseRow.setOrientation(LinearLayout.HORIZONTAL);
			phaseRow.setGravity(Gravity.CENTER);
			middle.addView(phaseRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			lpRow.addView(statusSelf, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			lpRow.addView(middle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			lpRow.addView(statusOpp, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			status.addView(lpRow);
			toolsRow = new LinearLayout(getContext());
			toolsRow.setOrientation(LinearLayout.HORIZONTAL);
			toolsRow.setGravity(Gravity.CENTER_VERTICAL);
			status.addView(toolsRow, matchWrap(dp(8)));
			root.addView(status, matchWrap(0));
		}

		private void buildDeckHeader(LinearLayout root) {
			deckHeader = panel();
			deckHeader.setBackground(null); // the game screen already shows the deck's name and counts
			deckHeader.setPadding(0, 0, 0, 0);
			final var top = new LinearLayout(getContext());
			top.setOrientation(LinearLayout.HORIZONTAL);
			top.setGravity(Gravity.CENTER_VERTICAL);
			deckName = label(18, T.text);
			deckName.setTypeface(Typeface.DEFAULT_BOLD);
			deckName.setSingleLine(true);
			deckName.setEllipsize(TextUtils.TruncateAt.END);
			top.addView(deckName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			deckDirty = label(12, T.onHighlight);
			deckDirty.setTypeface(Typeface.DEFAULT_BOLD);
			deckDirty.setText("\u25CF UNSAVED");
			deckDirty.setPadding(dp(8), dp(3), dp(8), dp(3));
			final var badge = new GradientDrawable();
			badge.setColor(T.highlight);
			badge.setCornerRadius(dp(3));
			deckDirty.setBackground(badge);
			top.addView(deckDirty);
			deckHeader.addView(top);
			deckStats = label(13, T.subtle);
			deckStats.setPadding(0, dp(3), 0, 0);
			deckHeader.addView(deckStats);
			deckChips = new LinearLayout(getContext());
			deckChips.setOrientation(LinearLayout.HORIZONTAL);
			deckHeader.addView(deckChips, matchWrap(0));
			confirmRow = new LinearLayout(getContext());
			confirmRow.setOrientation(LinearLayout.VERTICAL);
			confirmText = label(14, T.highlight);
			confirmText.setTypeface(Typeface.DEFAULT_BOLD);
			confirmRow.addView(confirmText, matchWrap(dp(6)));
			deckHeader.addView(confirmRow);
			root.addView(deckHeader, matchWrap(0));
		}

		private void buildContent(LinearLayout root) {
			final int pad = dp(10);
			final var content = new FrameLayout(getContext());
			contentFrame = content;
			content.setBackground(panelBg());
			content.setPadding(pad, pad, pad, pad);
			final var fill = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);

			/* card */
			final var card = new LinearLayout(getContext());
			card.setOrientation(LinearLayout.HORIZONTAL);
			final var imageFrame = new FrameLayout(getContext());
			image = new ImageView(getContext());
			image.setScaleType(ImageView.ScaleType.FIT_CENTER);
			image.setAdjustViewBounds(true);
			// Long press the art for the full resolution picture
			image.setOnLongClickListener(v -> {
				openViewer();
				return true;
			});
			image.setOnClickListener(v -> openViewer());
			imageFrame.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			placeholder = label(15, T.subtle);
			placeholder.setGravity(Gravity.CENTER);
			placeholder.setText("Tap or hover a card");
			imageFrame.addView(placeholder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			card.addView(imageFrame, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.42f));
			final var info = new LinearLayout(getContext());
			info.setOrientation(LinearLayout.VERTICAL);
			info.setPadding(dp(14), 0, 0, 0);
			name = label(21, T.text);
			name.setTypeface(Typeface.DEFAULT_BOLD);
			name.setShadowLayer(dp(3), 0, dp(1), Color.argb(200, 0, 0, 0));
			details = label(13, T.accent);
			details.setPadding(0, dp(4), 0, dp(8));
			text = label(15, T.text);
			text.setLineSpacing(dp(2), 1f);
			textScroll = new ScrollView(getContext());
			textScroll.addView(text);
			info.addView(name);
			info.addView(details);
			info.addView(textScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			card.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.58f));
			cardView = card;
			content.addView(card, fill);

			/* log / chat */
			list = new ListView(getContext());
			list.setDivider(null);
			list.setStackFromBottom(true);
			list.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
			lineAdapter = new LineAdapter();
			list.setAdapter(lineAdapter);
			content.addView(list, new FrameLayout.LayoutParams(fill));
			chatBar = button("\u270E  Type a message", 15, false, false, true, null,
					() -> callNative(EpNativeActivity::dualScreenChat));
			content.addView(chatBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

			/* deck / banlist picker */
			picker = new ListView(getContext());
			picker.setDivider(null);
			itemAdapter = new ItemAdapter();
			picker.setAdapter(itemAdapter);
			picker.setOnItemClickListener((parent, view, position, id) -> onPick(itemAdapter.getItem(position)));
			content.addView(picker, new FrameLayout.LayoutParams(fill));

			/* deck editor grids: search results and the deck itself */
			gridScroll = new ScrollView(getContext());
			gridBox = new LinearLayout(getContext());
			gridBox.setOrientation(LinearLayout.VERTICAL);
			gridScroll.addView(gridBox);
			content.addView(gridScroll, new FrameLayout.LayoutParams(fill));

			/* the question screen: whatever the game asks (card picks, yes/no, options) takes the whole area */
			cardsPanel = new LinearLayout(getContext());
			cardsPanel.setOrientation(LinearLayout.VERTICAL);
			cardsTitle = label(17, T.highlight);
			cardsTitle.setTypeface(Typeface.DEFAULT_BOLD);
			cardsTitle.setMaxLines(3);
			cardsTitle.setEllipsize(TextUtils.TruncateAt.END);
			cardsPanel.addView(cardsTitle, matchWrap(0));
			choiceSub = label(12, T.subtle);
			cardsPanel.addView(choiceSub, matchWrap(dp(2)));
			// card pictures, filling the width
			choiceCardsScroll = new ScrollView(getContext());
			choiceCardsScroll.setFillViewport(true);
			cardsFlow = new TileGrid(getContext(), dp(6), dp(84));
			cardsFlow.setPadding(0, dp(6), 0, dp(6));
			choiceCardsScroll.addView(cardsFlow);
			cardsPanel.addView(choiceCardsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			// or the question itself, big, with long option lists stacked under it
			choiceTextScroll = new ScrollView(getContext());
			choiceTextScroll.setFillViewport(true);
			final var choiceBody = new LinearLayout(getContext());
			choiceBody.setOrientation(LinearLayout.VERTICAL);
			choiceBody.setGravity(Gravity.CENTER_VERTICAL);
			choiceText = label(20, T.text);
			choiceText.setTypeface(Typeface.DEFAULT_BOLD);
			choiceText.setGravity(Gravity.CENTER);
			choiceText.setLineSpacing(dp(2), 1f);
			choiceBody.addView(choiceText, matchWrap(0));
			choiceOptions = new LinearLayout(getContext());
			choiceOptions.setOrientation(LinearLayout.VERTICAL);
			choiceBody.addView(choiceOptions, matchWrap(dp(10)));
			choiceTextScroll.addView(choiceBody, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT));
			cardsPanel.addView(choiceTextScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			cardsDetail = label(13, T.text);
			cardsDetail.setMaxLines(4);
			cardsDetail.setEllipsize(TextUtils.TruncateAt.END);
			cardsDetail.setVisibility(View.GONE);
			cardsPanel.addView(cardsDetail, matchWrap(dp(4)));
			// answers: one row of equal, wide buttons along the bottom
			cardsButtons = new LinearLayout(getContext());
			cardsButtons.setOrientation(LinearLayout.HORIZONTAL);
			cardsPanel.addView(cardsButtons, matchWrap(dp(6)));
			content.addView(cardsPanel, new FrameLayout.LayoutParams(fill));

			/* main menu home */
			homeView = new ScrollView(getContext());
			final var home = new LinearLayout(getContext());
			home.setOrientation(LinearLayout.VERTICAL);
			home.setGravity(Gravity.CENTER_HORIZONTAL);
			home.setPadding(0, dp(8), 0, dp(8));
			final var title = label(30, T.highlight);
			title.setTypeface(Typeface.DEFAULT_BOLD);
			title.setText("EDOPro DS");
			title.setGravity(Gravity.CENTER);
			title.setShadowLayer(dp(6), 0, 0, T.glowA);
			home.addView(title);
			final var subtitle = label(13, T.subtle);
			subtitle.setText("Pick where to go");
			subtitle.setGravity(Gravity.CENTER);
			home.addView(subtitle, matchWrap(dp(2)));
			homeFlow = new FlowLayout(getContext(), dp(10));
			home.addView(homeFlow, matchWrap(dp(16)));
			final var tips = label(13, T.subtle);
			tips.setGravity(Gravity.CENTER);
			tips.setLineSpacing(dp(3), 1f);
			tips.setText("Long-press card art on this screen to see it full size.\n"
					+ "Older decks vs. the AI: set the banlist to N/A so card pools match.\n"
					+ "The deck editor has no undo for unsaved edits \u2014 watch for the UNSAVED badge.");
			home.addView(tips, matchWrap(dp(18)));
			homeView.addView(home);
			content.addView(homeView, new FrameLayout.LayoutParams(fill));

			/* theme picker */
			themesView = new ScrollView(getContext());
			themesList = new LinearLayout(getContext());
			themesList.setOrientation(LinearLayout.VERTICAL);
			themesView.addView(themesList);
			content.addView(themesView, new FrameLayout.LayoutParams(fill));
			buildThemes();

			/* the game's settings (gear menu), grouped by its pages */
			settingsView = new ScrollView(getContext());
			settingsList = new LinearLayout(getContext());
			settingsList.setOrientation(LinearLayout.VERTICAL);
			settingsList.setPadding(dp(2), 0, dp(2), dp(12));
			settingsView.addView(settingsList);
			content.addView(settingsView, new FrameLayout.LayoutParams(fill));

			// tiny line saying what the game waits for: lets a photo of a stuck screen explain itself
			debugLine = label(10, T.subtle);
			debugLine.setVisibility(View.GONE);
			content.addView(debugLine, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

			final var contentLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
			contentLp.topMargin = dp(6);
			root.addView(content, contentLp);
		}

		private void buildThemes() {
			themesList.removeAllViews();
			themesList.addView(heading("Theme"));
			final boolean match = matchGameBackground();
			final var matchRow = new LinearLayout(getContext());
			matchRow.setOrientation(LinearLayout.HORIZONTAL);
			matchRow.setGravity(Gravity.CENTER_VERTICAL);
			matchRow.setPadding(dp(12), dp(10), dp(12), dp(10));
			final var mbg = new GradientDrawable();
			mbg.setCornerRadius(dp(4));
			mbg.setColor(T.panel);
			mbg.setStroke(dp(1), T.border);
			matchRow.setBackground(mbg);
			final var mcol = new LinearLayout(getContext());
			mcol.setOrientation(LinearLayout.VERTICAL);
			final var mt = label(16, T.text);
			mt.setTypeface(Typeface.DEFAULT_BOLD);
			mt.setText("Use on the game screen too");
			mcol.addView(mt);
			final var ms = label(12, T.subtle);
			ms.setText("Same hex background on both screens; dark, AMOLED-friendly gradients");
			mcol.addView(ms);
			matchRow.addView(mcol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			// a small pill switch
			final var sw = new FrameLayout(getContext());
			final var track = new GradientDrawable();
			track.setCornerRadius(dp(4));
			track.setColor(match ? T.highlight : Color.argb(70, 255, 255, 255));
			sw.setBackground(track);
			final var knob = new View(getContext());
			final var kb = new GradientDrawable();
			kb.setShape(GradientDrawable.OVAL);
			kb.setColor(match ? T.onHighlight : Color.WHITE);
			knob.setBackground(kb);
			sw.addView(knob, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER_VERTICAL | (match ? Gravity.END : Gravity.START)));
			sw.setPadding(dp(3), dp(3), dp(3), dp(3));
			matchRow.addView(sw, new LinearLayout.LayoutParams(dp(52), dp(28)));
			matchRow.setOnClickListener(v -> {
				setMatchGameBackground(!match);
				buildThemes();
			});
			themesList.addView(matchRow, matchWrap(dp(8)));
			final boolean nin = nintendoLayout();
			final var layoutRow = new LinearLayout(getContext());
			layoutRow.setOrientation(LinearLayout.HORIZONTAL);
			layoutRow.setGravity(Gravity.CENTER_VERTICAL);
			layoutRow.setPadding(dp(12), dp(10), dp(12), dp(10));
			layoutRow.setBackground(mbg.getConstantState().newDrawable().mutate());
			final var lcol = new LinearLayout(getContext());
			lcol.setOrientation(LinearLayout.VERTICAL);
			final var lt = label(16, T.text);
			lt.setTypeface(Typeface.DEFAULT_BOLD);
			lt.setText("Controller buttons");
			lcol.addView(lt);
			final var ls = label(12, T.subtle);
			ls.setText(nin ? "Nintendo: A is the right button, B the bottom one" : "Xbox: A is the bottom button, B the right one");
			lcol.addView(ls);
			layoutRow.addView(lcol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			layoutRow.addView(button(nin ? "Nintendo" : "Xbox", 13, true, false, true, null, () -> {
				setNintendoLayout(!nin);
				buildThemes();
			}));
			themesList.addView(layoutRow, matchWrap(dp(8)));
			for (Theme theme : THEMES) {
				final var row = new LinearLayout(getContext());
				row.setOrientation(LinearLayout.HORIZONTAL);
				row.setGravity(Gravity.CENTER_VERTICAL);
				row.setPadding(dp(10), dp(10), dp(10), dp(10));
				final var bg = new GradientDrawable();
				bg.setCornerRadius(dp(4));
				bg.setColor(theme.panel);
				bg.setStroke(dp(theme == T ? 2 : 1), theme == T ? theme.highlight : theme.border);
				row.setBackground(bg);
				final var swatch = new View(getContext());
				swatch.setBackground(new HexBackground(theme, dp(9)));
				row.addView(swatch, new LinearLayout.LayoutParams(dp(96), dp(54)));
				final var col = new LinearLayout(getContext());
				col.setOrientation(LinearLayout.VERTICAL);
				col.setPadding(dp(14), 0, 0, 0);
				final var n = label(17, theme.text);
				n.setTypeface(Typeface.DEFAULT_BOLD);
				n.setText(theme.name);
				col.addView(n);
				final var dots = new LinearLayout(getContext());
				dots.setOrientation(LinearLayout.HORIZONTAL);
				for (int c : new int[]{theme.btnTop, theme.accent, theme.highlight, theme.border}) {
					final var d = new View(getContext());
					final var dd = new GradientDrawable();
					dd.setShape(GradientDrawable.OVAL);
					dd.setColor(c);
					d.setBackground(dd);
					final var lp = new LinearLayout.LayoutParams(dp(14), dp(14));
					lp.rightMargin = dp(6);
					lp.topMargin = dp(6);
					dots.addView(d, lp);
				}
				col.addView(dots);
				row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
				if (theme == T) {
					final var check = label(20, theme.highlight);
					check.setText("\u2713");
					row.addView(check);
				}
				row.setOnClickListener(v -> setTheme(theme));
				themesList.addView(row, matchWrap(dp(8)));
			}
		}

		private void buildActions(LinearLayout root) {
			actionsPanel = panel();
			actionsTitle = heading("Actions");
			actionsTitle.setVisibility(View.GONE);
			actionsFlow = new FlowLayout(getContext(), dp(8));
			actionsPanel.addView(actionsFlow, matchWrap(dp(6)));
			duelFlow = new FlowLayout(getContext(), dp(6));
			actionsPanel.addView(duelFlow, matchWrap(dp(8)));
			pilesTitle = heading("View");
			pilesTitle.setVisibility(View.GONE);
			pilesFlow = new FlowLayout(getContext(), dp(6));
			pilesRow = new LinearLayout(getContext());
			pilesRow.setOrientation(LinearLayout.HORIZONTAL);
			actionsPanel.addView(pilesRow, matchWrap(dp(2)));
			root.addView(actionsPanel, matchWrap(dp(6)));
		}

		private void buildDeckPanel(LinearLayout root) {
			deckPanel = panel();
			deckPanel.setPadding(dp(8), dp(6), dp(8), dp(6));
			// top: the card's name and copies
			cardCount = label(16, T.text);
			cardCount.setSingleLine(true);
			cardCount.setEllipsize(TextUtils.TruncateAt.END);
			deckPanel.addView(cardCount);
			// bottom: Category / Search / Reset on the left, SIDE / ADD / REMOVE on the right
			final var actionRow = new LinearLayout(getContext());
			actionRow.setOrientation(LinearLayout.HORIZONTAL);
			actionRow.setGravity(Gravity.BOTTOM);
			findSection = new LinearLayout(getContext());
			findSection.setOrientation(LinearLayout.VERTICAL);
			filterFlow = new FlowLayout(getContext(), dp(6));
			filterFlow.align = -1;
			findSection.addView(filterFlow);
			actionRow.addView(findSection, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			actionRow.addView(new View(getContext()), new LinearLayout.LayoutParams(0, 1, 1f));
			cardFlow = new FlowLayout(getContext(), dp(6));
			cardFlow.align = 1;
			actionRow.addView(cardFlow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			deckPanel.addView(actionRow, matchWrap(dp(4)));
			toolsSection = new LinearLayout(getContext());
			toolsSection.setOrientation(LinearLayout.VERTICAL);
			toolsSection.addView(heading("Deck"), matchWrap(dp(6)));
			deckFlow = new FlowLayout(getContext(), dp(6));
			toolsSection.addView(deckFlow, matchWrap(dp(6)));
			deckPanel.addView(toolsSection);
			root.addView(deckPanel, matchWrap(dp(6)));
		}

		private void buildBottomBar(LinearLayout root) {
			final var bottom = new LinearLayout(getContext());
			bottom.setOrientation(LinearLayout.HORIZONTAL);
			bottom.setGravity(Gravity.CENTER_VERTICAL);
			final var segment = new LinearLayout(getContext());
			segment.setOrientation(LinearLayout.HORIZONTAL);
			segment.setBackground(panelBg());
			segment.setPadding(dp(3), dp(3), dp(3), dp(3));
			for (int i = 0; i < 3; i++) {
				final int which = i;
				final var t = label(14, T.subtle);
				t.setTypeface(Typeface.DEFAULT_BOLD);
				t.setGravity(Gravity.CENTER);
				t.setPadding(dp(8), dp(7), dp(8), dp(7));
				t.setOnClickListener(v -> {
					final boolean right = which > tab;
					tab = which;
					pickerKind = 0;
					lastKey = null;
					bindControls();
					for (int k = 0; k < contentFrame.getChildCount(); k++) {
						final View child = contentFrame.getChildAt(k);
						if (child.getVisibility() == View.VISIBLE && child != debugLine)
							Fx.slideIn(child, right);
					}
				});
				tabs[i] = t;
				segment.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			}
			// the button hints sit inside the same bar, after the tabs
			legend = new LinearLayout(getContext());
			legend.setOrientation(LinearLayout.HORIZONTAL);
			legend.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
			legend.setPadding(dp(4), 0, dp(6), 0);
			segment.addView(legend, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
			segment.setGravity(Gravity.CENTER_VERTICAL);
			bottom.addView(segment, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			root.addView(bottom, matchWrap(dp(6)));
		}

		private void buildOverlays(FrameLayout frame) {
			final int pad = dp(10);
			flashView = label(40, Color.WHITE);
			flashView.setTypeface(Typeface.DEFAULT_BOLD);
			flashView.setGravity(Gravity.CENTER);
			flashView.setVisibility(View.GONE);
			frame.addView(flashView, new FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER));
			toast = label(15, T.onHighlight);
			toast.setTypeface(Typeface.DEFAULT_BOLD);
			toast.setPadding(dp(14), dp(8), dp(14), dp(8));
			final var tb = new GradientDrawable();
			tb.setColor(T.highlight);
			tb.setCornerRadius(dp(3));
			toast.setBackground(tb);
			toast.setVisibility(View.GONE);
			frame.addView(toast, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
					ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
			// full view: the picture at its own resolution on the left, the whole text on the right
			viewer = new FrameLayout(getContext());
			viewer.setBackgroundColor(Color.argb(245, 0, 0, 0));
			viewer.setVisibility(View.GONE);
			viewer.setPadding(pad, pad, pad, pad);
			viewer.setOnClickListener(v -> closeViewer());
			final var viewerRow = new LinearLayout(getContext());
			viewerRow.setOrientation(LinearLayout.HORIZONTAL);
			viewerImage = new ImageView(getContext());
			viewerImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
			viewerImage.setOnClickListener(v -> closeViewer());
			viewerRow.addView(viewerImage, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.47f));
			final var textCol = new LinearLayout(getContext());
			textCol.setOrientation(LinearLayout.VERTICAL);
			textCol.setPadding(dp(14), dp(4), dp(4), dp(4));
			viewerName = label(22, T.text);
			viewerName.setTypeface(Typeface.DEFAULT_BOLD);
			textCol.addView(viewerName);
			viewerDetails = label(14, T.accent);
			viewerDetails.setPadding(0, dp(4), 0, dp(10));
			textCol.addView(viewerDetails);
			viewerScroll = new ScrollView(getContext());
			viewerText = label(17, T.text);
			viewerText.setLineSpacing(dp(3), 1f);
			viewerScroll.addView(viewerText);
			textCol.addView(viewerScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			final var hint = label(12, T.subtle);
			hint.setText("Tap the picture to close");
			textCol.addView(hint, matchWrap(dp(6)));
			viewerRow.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.53f));
			viewer.addView(viewerRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			frame.addView(viewer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		}

		/* ---- overlays ---- */

		/** Long press on any card: full view of the card currently shown. */
		void openViewerFor(int code) {
			if (code == cardCode && cardCode != 0) {
				openViewer();
			} else {
				viewerWanted = code; // the game sends its data first, see bindCard
			}
		}

		void openViewer() {
			viewerWanted = 0;
			if (cardCode == 0)
				return;
			final byte[] data = cardImageBytes;
			viewerImage.setImageBitmap(cardImage);
			if (data != null) {
				// the downloaded file at its own resolution, decoded off the UI thread
				final int code = cardCode;
				decoder.execute(() -> {
					final Bitmap full = decode(data, 4096);
					ui.post(() -> {
						if (full != null && code == cardCode && viewer.getVisibility() == View.VISIBLE)
							viewerImage.setImageBitmap(full);
					});
				});
			}
			fillViewerText();
			viewerScroll.scrollTo(0, 0);
			if (viewer.getVisibility() == View.VISIBLE)
				return;
			viewerOpen = true;
			viewer.setVisibility(View.VISIBLE);
			viewer.setAlpha(0f);
			viewerImage.setScaleX(0.9f);
			viewerImage.setScaleY(0.9f);
			viewer.animate().alpha(1f).setDuration(150).start();
			viewerImage.animate().scaleX(1f).scaleY(1f).setDuration(180).start();
		}

		private void fillViewerText() {
			viewerName.setText(cardName);
			final var sb = new StringBuilder();
			for (String s : new String[]{cardInfo, cardData, cardSet, cardPasscode}) {
				if (s.isEmpty())
					continue;
				if (sb.length() > 0)
					sb.append('\n');
				sb.append(s);
			}
			viewerDetails.setText(sb);
			viewerDetails.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
			viewerText.setText(cardText);
		}

		void closeViewer() {
			viewerOpen = false;
			viewer.animate().alpha(0f).setDuration(120).withEndAction(() -> {
				viewer.setVisibility(View.GONE);
				viewerImage.setImageBitmap(null);
			}).start();
		}

		/** Briefly shows which controller button the game received. */
		void flash(String which) {
			if (flashView == null)
				return;
			flashView.setText(which);
			flashView.setTextSize(TypedValue.COMPLEX_UNIT_SP, which.length() > 1 ? 16 : 40);
			flashView.setBackground(glyph(which).getBackground());
			flashView.animate().cancel();
			flashView.setVisibility(View.VISIBLE);
			flashView.setAlpha(0.95f);
			flashView.setScaleX(1f);
			flashView.setScaleY(1f);
			flashView.animate().alpha(0f).scaleX(1.4f).scaleY(1.4f).setStartDelay(150).setDuration(350)
					.withEndAction(() -> flashView.setVisibility(View.GONE)).start();
		}

		/* ---- binding ---- */

		void bindCard(boolean changed) {
			if (image == null)
				return;
			image.setImageBitmap(cardImage);
			if (changed && cardImage != null) {
				image.setAlpha(0f);
				image.animate().alpha(1f).setDuration(160).start();
			}
			placeholder.setVisibility(cardImage == null && cardCode == 0 ? View.VISIBLE : View.GONE);
			name.setText(cardName);
			final var sb = new StringBuilder();
			for (String s : new String[]{cardInfo, cardData, cardSet, cardPasscode}) {
				if (s.isEmpty())
					continue;
				if (sb.length() > 0)
					sb.append('\n');
				sb.append(s);
			}
			details.setText(sb);
			details.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
			text.setText(cardText);
			if (changed)
				textScroll.scrollTo(0, 0);
			if (viewerWanted != 0 && viewerWanted == cardCode) {
				openViewer();
			} else if (viewer != null && viewer.getVisibility() == View.VISIBLE && changed) {
				openViewer(); // another card while the full view is open: follow it
			} else if (viewer != null && viewer.getVisibility() == View.VISIBLE && cardImage != null && viewerImage.getDrawable() == null) {
				viewerImage.setImageBitmap(cardImage);
			}
			if (mode.equals("deck") && status != null) {
				lastKey = null; // the add/remove strip shows the card's name
				bindControls();
			}
			if (cardsDetail != null) {
				cardsDetail.setText(cardsDetailOn && !cardName.isEmpty() ? cardName + " — " + cardText : "");
				cardsDetail.setVisibility(cardsDetailOn && !cardName.isEmpty() ? View.VISIBLE : View.GONE);
			}
		}

		private String locationName(CardEntry c) {
			final String where;
			switch (c.location & 0xff) {
				case 0x01: where = "Deck"; break;
				case 0x02: where = "Hand"; break;
				case 0x04: where = "Monster"; break;
				case 0x08: where = "Spell/Trap"; break;
				case 0x10: where = "GY"; break;
				case 0x20: where = "Banished"; break;
				case 0x40: where = "Extra"; break;
				case 0x80: where = "Material"; break;
				default: where = ""; break;
			}
			return c.controller == 1 ? "Opp " + where : where;
		}

		void refreshThumbs() {
			if (cardsFlow == null)
				return;
			if (gridBox != null)
				fillImages(gridBox);
			for (int i = 0; i < cardsFlow.getChildCount(); i++) {
				final View v = cardsFlow.getChildAt(i);
				if (v.getTag() instanceof CardEntry) {
					final CardEntry c = (CardEntry) v.getTag();
					final ImageView iv = v.findViewWithTag("img");
					if (iv != null && iv.getDrawable() == null) {
						final Bitmap b = thumbs.get(c.code);
						if (b != null)
							iv.setImageBitmap(b);
					}
				}
			}
		}

		/** Card choices as a grid of pictures, e.g. Synchro/Xyz/Fusion/Link targets, searches, materials. */
		private void bindChoice(List<Control> asks) {
			cardsFlow.removeAllViews();
			cardsButtons.removeAllViews();
			choiceOptions.removeAllViews();
			final boolean hasCards = !cardList.isEmpty();
			choiceActive = hasCards || !prompts.isEmpty() || !asks.isEmpty() || fieldCancel;
			if (!hasCards)
				cardsDetailOn = false;
			if (!choiceActive) {
				wasChoosing = false;
				lastChoiceKey = "";
				return;
			}
			// animate only when a new question arrives, not on every refresh of the same one
			final var keyB = new StringBuilder(cardListKind).append('|').append(cardListTitle);
			for (String p : prompts)
				keyB.append('|').append(p);
			for (Control c : asks)
				keyB.append('|').append(c.label);
			for (CardEntry c : cardList)
				keyB.append('|').append(c.code);
			final String choiceKey = keyB.toString();
			final boolean fresh = !choiceKey.equals(lastChoiceKey);
			final boolean entering = !wasChoosing;
			lastChoiceKey = choiceKey;
			wasChoosing = true;
			if (entering)
				Fx.rise(cardsPanel);
			final var promptLines = new ArrayList<String>();
			for (String p : prompts)
				if (!p.trim().isEmpty())
					promptLines.add(p.trim());
			final String question = TextUtils.join("\n", promptLines);
			// answer buttons: the game's own, plus "Don't activate" for optional effects on the field
			final List<View> answers = new ArrayList<>();
			for (Control c : asks)
				answers.add(button(c, 17, false));
			if (fieldCancel)
				answers.add(button("\u2715 Don't activate", 17, false, false, true, null,
						() -> callNative(() -> EpNativeActivity.dualScreenPickCard(-1, false))));
			final boolean stacked = !hasCards && answers.size() > 3; // effect lists: one per line
			final boolean bigRow = !hasCards && !stacked;          // yes/no, attack/defense: big targets
			LinearLayout bigLine = null;
			if (bigRow && !answers.isEmpty()) {
				bigLine = new LinearLayout(getContext());
				bigLine.setOrientation(LinearLayout.HORIZONTAL);
				choiceOptions.addView(bigLine, matchWrap(dp(24)));
			}
			int order = 0;
			for (View v : answers) {
				if (fresh)
					Fx.flipIn(v, order++ * 60L);
				if (bigRow) {
					v.setMinimumHeight(dp(110));
					final var lp = new LinearLayout.LayoutParams(0, dp(110), 1f);
					if (bigLine.getChildCount() > 0)
						lp.leftMargin = dp(12);
					bigLine.addView(v, lp);
				} else if (stacked) {
					v.setMinimumHeight(dp(52));
					choiceOptions.addView(v, matchWrap(dp(6)));
				} else {
					final var lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
					if (cardsButtons.getChildCount() > 0)
						lp.leftMargin = dp(6);
					cardsButtons.addView(v, lp);
				}
			}
			cardsButtons.setVisibility(cardsButtons.getChildCount() > 0 ? View.VISIBLE : View.GONE);
			choiceCardsScroll.setVisibility(hasCards ? View.VISIBLE : View.GONE);
			choiceTextScroll.setVisibility(hasCards ? View.GONE : View.VISIBLE);
			if (!hasCards) {
				cardsTitle.setVisibility(View.GONE);
				choiceSub.setVisibility(View.GONE);
				choiceText.setText(question.isEmpty() ? "Make your choice" : question);
				choiceText.setTextSize(TypedValue.COMPLEX_UNIT_SP, question.length() > 140 ? 18 : 23);
				if (fresh)
					Fx.shine(choiceText);
				return;
			}
			int selected = 0;
			for (CardEntry c : cardList)
				if (c.selected)
					selected++;
			final boolean picking = cardListKind.equals("select") || cardListKind.equals("field");
			String title = !cardListTitle.trim().isEmpty() ? cardListTitle.trim() : !question.isEmpty() ? question
					: picking ? "Choose a card" : "Cards";
			if (selected > 0)
				title += "  \u2022  " + selected + " selected";
			cardsTitle.setText(title);
			cardsTitle.setVisibility(View.VISIBLE);
			choiceSub.setText(cardListKind.equals("field") ? "Tap a card to pick it on the field \u2022 hold for the full card"
					: picking ? "Tap to choose \u2022 hold for the full card" : "Hold a card for the full card");
			choiceSub.setVisibility(View.VISIBLE);
			for (CardEntry c : cardList) {
				final var tile = new LinearLayout(getContext());
				tile.setOrientation(LinearLayout.VERTICAL);
				tile.setGravity(Gravity.CENTER_HORIZONTAL);
				tile.setTag(c);
				final var frame = new AspectFrame(getContext());
				final var bg = new GradientDrawable();
				bg.setCornerRadius(dp(2));
				bg.setColor(c.code == 0 ? T.btnBottom : Color.argb(80, 0, 0, 0));
				bg.setStroke(dp(c.selected ? 3 : 1), c.selected ? T.highlight : T.border);
				frame.setBackground(bg);
				frame.setPadding(dp(2), dp(2), dp(2), dp(2));
				final var iv = new ImageView(getContext());
				iv.setTag("img");
				iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
				final Bitmap b = thumb(c.code);
				if (b != null)
					iv.setImageBitmap(b);
				frame.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
				if (c.selected) {
					final var tick = label(14, T.onHighlight);
					tick.setTypeface(Typeface.DEFAULT_BOLD);
					tick.setText("\u2713");
					tick.setGravity(Gravity.CENTER);
					final var tb = new GradientDrawable();
					tb.setShape(GradientDrawable.OVAL);
					tb.setColor(T.highlight);
					tick.setBackground(tb);
					frame.addView(tick, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP | Gravity.END));
				}
				tile.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
				final var cap = label(11, T.subtle);
				cap.setText(locationName(c));
				cap.setGravity(Gravity.CENTER);
				cap.setSingleLine(true);
				tile.addView(cap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
				tile.setClickable(true);
				Fx.pressable(tile);
				tile.setOnClickListener(v -> {
					cardsDetailOn = true;
					callNative(() -> EpNativeActivity.dualScreenPickCard(c.index, !picking));
				});
				tile.setOnLongClickListener(v -> {
					if (c.code == 0)
						return true; // face-down: nothing to read
					callNative(() -> EpNativeActivity.dualScreenPickCard(c.index, true));
					openViewerFor(c.code);
					return true;
				});
				if (fresh)
					Fx.flipIn(tile, Math.min(cardsFlow.getChildCount(), 12) * 35L);
				cardsFlow.addView(tile);
			}
			// the grid sizes its tiles from the visible height, known once laid out
			choiceCardsScroll.post(cardsFlow::requestLayout);
		}

		private void buildSettings() {
			settingsBuilt = settingsRaw;
			settingsList.removeAllViews();
			if (settingsRaw.isEmpty()) {
				final var t = label(15, T.subtle);
				t.setText("Settings will appear here");
				settingsList.addView(t, matchWrap(dp(12)));
				return;
			}
			String group = null;
			for (String line : settingsRaw.split("\n")) {
				final String[] f = line.split("\t", -1);
				if (f.length < 6)
					continue;
				final int idx;
				try {
					idx = Integer.parseInt(f[1]);
				} catch (NumberFormatException e) {
					continue;
				}
				final String kind = f[2], g = f[3], name = f[4], value = f[5];
				if (!g.equals(group)) {
					group = g;
					final var h = heading(g.isEmpty() ? "Settings" : g);
					settingsList.addView(h, matchWrap(dp(group == null ? 4 : 14)));
				}
				settingsList.addView(settingRow(idx, kind, name, value, f.length > 6 ? f[6] : ""), matchWrap(dp(6)));
			}
		}

		private void setSetting(int idx, int value) {
			callNative(() -> EpNativeActivity.dualScreenSetting(idx, value));
		}

		private View settingRow(int idx, String kind, String name, String value, String extra) {
			final var row = new LinearLayout(getContext());
			row.setOrientation(LinearLayout.VERTICAL);
			final var bg = new GradientDrawable();
			bg.setColor(T.btnBottom);
			bg.setCornerRadius(dp(4));
			bg.setStroke(dp(1), T.border);
			row.setBackground(bg);
			row.setPadding(dp(12), dp(8), dp(12), dp(8));
			row.setMinimumHeight(dp(50));
			final var top = new LinearLayout(getContext());
			top.setOrientation(LinearLayout.HORIZONTAL);
			top.setGravity(Gravity.CENTER_VERTICAL);
			final var label = label(15, T.text);
			label.setText(name);
			top.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			row.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			int v = 0;
			try {
				v = Integer.parseInt(value);
			} catch (NumberFormatException ignored) {
			}
			final int cur = v;
			switch (kind) {
				case "check": {
					// an on/off switch; the whole row toggles it
					final var pill = label(13, cur != 0 ? T.onHighlight : T.subtle);
					pill.setTypeface(Typeface.DEFAULT_BOLD);
					pill.setText(cur != 0 ? "ON" : "OFF");
					pill.setGravity(Gravity.CENTER);
					pill.setPadding(dp(14), dp(5), dp(14), dp(5));
					final var pb = new GradientDrawable();
					pb.setCornerRadius(dp(20));
					if (cur != 0)
						pb.setColor(T.highlight);
					else
						pb.setStroke(dp(1), T.btnEdge);
					pill.setBackground(pb);
					top.addView(pill);
					row.setOnClickListener(x -> setSetting(idx, cur != 0 ? 0 : 1));
					break;
				}
				case "combo": {
					final String[] items = extra.split("\u001f", -1);
					final var now = label(14, T.highlight);
					now.setTypeface(Typeface.DEFAULT_BOLD);
					now.setText((cur >= 0 && cur < items.length ? items[cur] : "") + "  \u25BE");
					top.addView(now);
					row.setOnClickListener(x -> {
						settingsOpenCombo = settingsOpenCombo == idx ? -1 : idx;
						settingsBuilt = null;
						bindTabs();
					});
					if (settingsOpenCombo == idx) {
						final var choices = new FlowLayout(getContext(), dp(6));
						choices.align = -1;
						for (int i = 0; i < items.length; i++) {
							final int which = i;
							choices.addView(button(items[i], 14, true, i == cur, true, null, () -> {
								settingsOpenCombo = -1;
								setSetting(idx, which);
							}));
						}
						row.addView(choices, matchWrap(dp(8)));
					}
					break;
				}
				case "slider": {
					int min = 0, max = 100;
					try {
						final String[] mm = extra.split(",");
						min = Integer.parseInt(mm[0]);
						max = Integer.parseInt(mm[1]);
					} catch (RuntimeException ignored) {
					}
					final int fMin = min, fMax = Math.max(min + 1, max);
					final var shown = label(14, T.highlight);
					shown.setTypeface(Typeface.DEFAULT_BOLD);
					shown.setText(String.valueOf(cur));
					top.addView(shown);
					final var bar = new android.widget.SeekBar(getContext());
					bar.setMax(fMax - fMin);
					bar.setProgress(cur - fMin);
					bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
						@Override
						public void onProgressChanged(android.widget.SeekBar s, int p, boolean user) {
							shown.setText(String.valueOf(p + fMin));
						}

						@Override
						public void onStartTrackingTouch(android.widget.SeekBar s) {
						}

						@Override
						public void onStopTrackingTouch(android.widget.SeekBar s) {
							setSetting(idx, s.getProgress() + fMin);
						}
					});
					row.addView(bar, matchWrap(dp(6)));
					break;
				}
				default: { // a button inside the settings
					label.setTextColor(T.btnText);
					label.setTypeface(Typeface.DEFAULT_BOLD);
					label.setGravity(Gravity.CENTER);
					row.setOnClickListener(x -> setSetting(idx, 0));
					break;
				}
			}
			Fx.pressable(row);
			return row;
		}

		private String[] tabNames() {
			switch (mode) {
				case "deck": return new String[]{"Card", "Search", "Deck"};
				case "menu": return new String[]{"Home", "Themes", "Settings"};
				default: return new String[]{"Card", "Duel log", "Chat"};
			}
		}

		void bindLists() {
			if (lineAdapter == null)
				return;
			lineAdapter.notifyDataSetChanged();
		}

		void bindTabs() {
			if (cardView == null)
				return;
			final boolean deck = mode.equals("deck"), menu = mode.equals("menu");
			final boolean showPicker = deck && pickerKind != 0;
			final boolean showCard = !menu && tab == 0 && !showPicker;
			final boolean showSettings = menu && tab == 2;
			final boolean showLines = !deck && !menu && tab != 0;
			final boolean showGrid = deck && tab != 0 && !showPicker;
			// (the picker replaces whatever tab is showing)
			final boolean cards = choiceActive;
			cardsPanel.setVisibility(cards ? View.VISIBLE : View.GONE);
			gridScroll.setVisibility(showGrid && !cards ? View.VISIBLE : View.GONE);
			cardView.setVisibility(showCard && !cards ? View.VISIBLE : View.GONE);
			list.setVisibility(showLines && !cards ? View.VISIBLE : View.GONE);
			picker.setVisibility(showPicker && !cards ? View.VISIBLE : View.GONE);
			homeView.setVisibility(menu && tab == 0 && !cards ? View.VISIBLE : View.GONE);
			themesView.setVisibility(menu && tab == 1 && !cards ? View.VISIBLE : View.GONE);
			settingsView.setVisibility(showSettings && !cards ? View.VISIBLE : View.GONE);
			if (showSettings && !settingsRaw.equals(settingsBuilt))
				buildSettings();
			if (showLines)
				lineAdapter.setLines(tab == 2 ? chat : log);
			// chat: a box to type into, pinned under the messages
			final boolean chatting = showLines && tab == 2 && !cards;
			chatBar.setVisibility(chatting ? View.VISIBLE : View.GONE);
			list.setPadding(0, 0, 0, chatting ? dp(56) : 0);
			list.setClipToPadding(false);
			if (showPicker) {
				if (pickerKind == 3) {
					final var types = new ArrayList<Item>();
					for (Item it : cardTypes)
						if (it.index > 0)
							types.add(it);
					itemAdapter.setItems(types);
				} else {
					itemAdapter.setItems(pickerKind == 1 ? decks : banlists);
				}
				for (int i = 0; i < itemAdapter.getCount(); i++)
					if (itemAdapter.getItem(i).selected)
						picker.setSelection(Math.max(0, i - 2));
			}
			final String[] names = tabNames();
			for (int i = 0; i < 3; i++) {
				final boolean on = i == tab;
				tabs[i].setText(names[i]);
				tabs[i].setTextColor(on ? T.btnText : T.subtle);
				if (on) {
					final var bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{T.btnTop, T.btnBottom});
					bg.setCornerRadius(dp(3));
					bg.setStroke(dp(1), T.btnEdge);
					tabs[i].setBackground(bg);
				} else {
					tabs[i].setBackground(null);
				}
			}
		}

		private void show(View v, boolean visible) {
			final int want = visible ? View.VISIBLE : View.GONE;
			if (v.getVisibility() == want)
				return;
			v.setVisibility(want);
			if (visible) {
				v.setAlpha(0f);
				v.setTranslationY(dp(6));
				v.animate().alpha(1f).translationY(0).setDuration(110).start();
			}
		}

		void bindControls() {
			try {
				bindControlsInner();
				bindError = "";
			} catch (RuntimeException e) {
				bindError = e.toString();
				lastKey = "";
			}
			if (debugLine != null) {
				final String d = (debugText + (bindError.isEmpty() ? "" : "  ERR " + bindError)).trim();
				debugLine.setText(d);
				debugLine.setVisibility(d.isEmpty() ? View.GONE : View.VISIBLE);
			}
		}

		private void bindControlsInner() {
			if (status == null)
				return;
			// Rebuild only when something visible changed (snapshots repeat a lot).
			final var key = new StringBuilder(mode).append('|').append(controller).append('|').append(panelShown)
					.append('|').append(lpSelf).append('|').append(lpOpp).append('|').append(turn).append('|')
					.append(nameSelf).append('|').append(nameOpp).append('|').append(prompts).append('|').append(pendingDeck).append(pendingExit);
			for (Control c : controls)
				key.append('|').append(c.index).append(',').append(c.role).append(',').append(c.flags).append(',').append(c.label);
			for (List<Item> l : java.util.Arrays.asList(decks, banlists, cardTypes))
				for (Item it : l)
					key.append('|').append(it.selected ? '*' : ' ').append(it.name);
			key.append("|T").append(tab).append(pickerKind).append(deckMoreOpen).append(resultCount);
			for (int[] dc : deckCards)
				key.append(',').append(dc[0]).append(':').append(dc[1]);
			for (Integer r : results)
				key.append(';').append(r);
			key.append("|L").append(cardListKind).append(cardListTitle).append(fieldCancel).append(settingsRaw.hashCode());
			for (CardEntry c : cardList)
				key.append('|').append(c.code).append(c.selected ? '*' : ' ');
			if (deckInfo != null)
				key.append("|D").append(deckInfo.editName).append(deckInfo.name).append(deckInfo.dirty).append(deckInfo.main).append(',').append(deckInfo.extra)
						.append(',').append(deckInfo.side).append(deckInfo.banlist);
			if (cardState != null)
				key.append("|C").append(cardState.code).append(',').append(cardState.inMain + cardState.inExtra)
						.append(',').append(cardState.inSide).append(',').append(cardState.limit).append(cardState.canAdd);
			pickerOpen = pickerKind != 0;
			confirmOpen = pendingDeck >= 0 || pendingExit;
			dirtyEditing = mode.equals("deck") && deckInfo != null && deckInfo.dirty;
			if (!mode.equals("deck"))
				pendingExit = false;
			if (key.toString().equals(lastKey))
				return;
			lastKey = key.toString();

			final boolean duel = mode.equals("duel"), deck = mode.equals("deck"), side = mode.equals("side");
			final List<Control> phases = new ArrayList<>(), actions = new ArrayList<>(), asks = new ArrayList<>(),
					duelExtras = new ArrayList<>(), deckTools = new ArrayList<>(), menu = new ArrayList<>();
			for (Control c : controls) {
				switch (c.group) {
					case G_PHASE: phases.add(c); break;
					case G_ACTION: actions.add(c); break;
					case G_PROMPT: asks.add(c); break;
					case G_DUEL: duelExtras.add(c); break;
					case G_DECK: deckTools.add(c); break;
					case G_MENU: menu.add(c); break;
					default: break;
				}
			}

			// Priority mode: while the game asks something (a card choice, a yes/no, an option) it gets
			// the whole area and everything else steps aside until it's answered.
			bindChoice(asks);
			final boolean choosing = choiceActive;
			final boolean asking = choiceActive;
			bindDuel(duel, choosing, asking, phases, actions, asks, duelExtras);
			bindDeck(deck || side, deckTools);
			bindMenu(menu);
			bindLegend();
			bindTabs();
		}

		private void bindDuel(boolean duel, boolean choosing, boolean asking, List<Control> phases, List<Control> actions,
							  List<Control> asks, List<Control> duelExtras) {
			// Duel log / Chat get the whole screen (questions still show on top)
			final boolean fullList = duel && tab != 0 && !choosing;
			show(status, duel && !fullList);
			if (duel) {
				statusSelf.setText(lpLine(nameSelf.isEmpty() ? "You" : nameSelf, lpSelf, T.lpSelf, false));
				statusOpp.setText(lpLine(nameOpp.isEmpty() ? "Opponent" : nameOpp, lpOpp, T.lpOpp, true));
				statusTurn.setText(turn > 0 ? "TURN " + turn : "DUEL");
				phaseRow.removeAllViews();
				for (Control c : phases)
					phaseRow.addView(phasePill(c));
				phaseRow.setVisibility(phases.isEmpty() || choosing ? View.GONE : View.VISIBLE);
			}
			boolean hasPrimary = false;
			for (Control c : asks)
				if (c.role == R_PRIMARY && c.has(F_ENABLED))
					hasPrimary = true;
			actionsFlow.removeAllViews();
			boolean first = true;
			for (Control c : actions) {
				// Y does the first action when nothing else is waiting for confirmation
				if (first && !hasPrimary && c.has(F_ENABLED)) {
					c.role = R_PRIMARY;
					first = false;
				}
				actionsFlow.addView(button(c, 16, false));
			}
			actionsTitle.setVisibility(actions.isEmpty() ? View.GONE : View.VISIBLE);
			actionsFlow.setVisibility(actions.isEmpty() ? View.GONE : View.VISIBLE);
			duelFlow.removeAllViews();
			duelFlow.setVisibility(View.GONE);
			// Duel tools: one even row under the life points
			toolsRow.removeAllViews();
			final List<Control> chain = new ArrayList<>(), more = new ArrayList<>();
			for (Control c : duelExtras)
				(c.has(F_TOGGLE) ? chain : more).add(c);
			final List<View> tools = new ArrayList<>();
			if (!chain.isEmpty())
				tools.add(chainToggle(chain));
			for (Control c : more)
				tools.add(button(c, 13, true));
			if (duel)
				tools.add(button("\u2699 Menu", 13, true, panelShown, true, null,
						() -> callNative(EpNativeActivity::dualScreenTogglePanel)));
			for (View v : tools) {
				final var lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
				if (toolsRow.getChildCount() > 0)
					lp.leftMargin = dp(5);
				toolsRow.addView(v, lp);
			}
			toolsRow.setVisibility(!tools.isEmpty() && !asking ? View.VISIBLE : View.GONE);
			pilesFlow.removeAllViews();
			pilesRow.removeAllViews();
			if (duel) {
				// whose cards, then which pile: each one opens straight away
				final var who = new LinearLayout(getContext());
				who.setOrientation(LinearLayout.VERTICAL);
				final var whoBg = new GradientDrawable();
				whoBg.setCornerRadius(dp(4));
				whoBg.setStroke(dp(1), T.btnEdge);
				who.setBackground(whoBg);
				who.setPadding(dp(2), dp(2), dp(2), dp(2));
				for (int i = 0; i < 2; i++) {
					final boolean opp = i == 1;
					final var t = label(13, pilesOpponent == opp ? T.btnText : T.subtle);
					t.setTypeface(Typeface.DEFAULT_BOLD);
					t.setText(opp ? "Opponent" : "You");
					t.setGravity(Gravity.CENTER);
					t.setPadding(dp(12), dp(5), dp(12), dp(5));
					if (pilesOpponent == opp) {
						final var on = new GradientDrawable();
						on.setColor(T.highlight);
						on.setCornerRadius(dp(3));
						t.setBackground(on);
						t.setTextColor(T.onHighlight);
					}
					t.setOnClickListener(v -> {
						pilesOpponent = opp;
						lastKey = null;
						bindControls();
					});
					who.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
				}
				pilesRow.addView(who, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
				final String[] names = pilesOpponent ? new String[]{"Extra\nDeck", "Grave-\nyard", "Banished", "Materials"}
						: new String[]{"Extra\nDeck", "Grave-\nyard", "Banished", "Deck", "Materials"};
				for (int i = 0; i < names.length; i++) {
					final Runnable open;
					if (pilesOpponent) {
						final int which = new int[]{6, 4, 5, 7}[i];
						open = () -> callNative(() -> EpNativeActivity.dualScreenPile(which));
					} else if (i == 4) {
						open = () -> callNative(() -> EpNativeActivity.dualScreenPile(3));
					} else {
						final int loc = new int[]{0x40, 0x10, 0x20, 0x01}[i];
						open = () -> callNative(() -> EpNativeActivity.dualScreenOpenPile(loc));
					}
					final View b = button(names[i].replace("\n", " "), 14, false, false, true, null, open);
					b.setMinimumHeight(dp(56));
					final var lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
					lp.leftMargin = dp(6);
					pilesRow.addView(b, lp);
				}
			}
			// Card actions always show; piles wait while a question is open
			pilesRow.setVisibility(duel && !asking ? View.VISIBLE : View.GONE);
			pilesFlow.setVisibility(View.GONE);
			show(actionsPanel, !fullList && (!actions.isEmpty() || (duel && !asking)));
		}

		private void bindDeck(boolean building, List<Control> tools) {
			show(deckHeader, building && deckInfo != null);
			// the picker takes the screen; the grids keep only the add/remove strip
			show(deckPanel, building && pickerKind == 0);
			if (!building)
				return;
			final boolean editing = mode.equals("deck");
			// filters live with the results, the deck tools with the card view
			findSection.setVisibility(editing && tab == 1 ? View.VISIBLE : View.GONE);
			toolsSection.setVisibility(tab == 0 || !editing ? View.VISIBLE : View.GONE);
			bindDeckChips(editing);
			if (editing && tab != 0)
				bindGrid();
			((View) deckName.getParent()).setVisibility(View.GONE);
			deckStats.setVisibility(View.GONE);
			if (deckInfo != null) {
				deckName.setText(deckInfo.name.isEmpty() ? "Untitled deck" : deckInfo.name);
				deckDirty.setVisibility(deckInfo.dirty ? View.VISIBLE : View.GONE);
				final var sb = new SpannableStringBuilder();
				stat(sb, "Main", deckInfo.main, deckInfo.main < 40 || deckInfo.main > 60);
				sb.append(String.format(Locale.ROOT, " (%dM %dS %dT)", deckInfo.monsters, deckInfo.spells, deckInfo.traps));
				sb.append("   ");
				stat(sb, "Extra", deckInfo.extra, deckInfo.extra > 15);
				sb.append("   ");
				stat(sb, "Side", deckInfo.side, deckInfo.side > 15);
				if (!deckInfo.banlist.isEmpty())
					sb.append("   \u2022 ").append(deckInfo.banlist);
				deckStats.setText(sb);
			}
			// Switching decks with unsaved edits silently drops them in the game: ask first
			confirmRow.removeAllViews();
			if (pendingExit) {
				confirmText.setText("Unsaved changes will be lost. Exit anyway?");
				confirmRow.addView(confirmText, matchWrap(dp(6)));
				final var buttons = new FlowLayout(getContext(), dp(8));
				Control save = null, exit = null;
				for (Control c : tools) {
					if (c.role == R_SAVE) save = c;
					if (c.role == R_EXIT) exit = c;
				}
				final Control fs = save, fe = exit;
				buttons.addView(button("Save & exit", 14, true, true, fs != null && fe != null, null, () -> {
					// queued in order: the save finishes before the editor closes
					click(fs.index);
					click(fe.index);
					cancelConfirm();
				}));
				buttons.addView(button("Exit", 14, true, false, fe != null, null, () -> {
					click(fe.index);
					cancelConfirm();
				}));
				buttons.addView(button("Cancel", 14, true, false, true, null, this::cancelConfirm));
				confirmRow.addView(buttons, matchWrap(dp(6)));
			} else if (pendingDeck >= 0) {
				confirmText.setText("Unsaved changes will be lost. Switch deck anyway?");
				confirmRow.addView(confirmText, matchWrap(dp(6)));
				final var buttons = new FlowLayout(getContext(), dp(8));
				buttons.addView(button("Save first", 14, true, true, true, null, () -> {
					for (Control c : tools)
						if (c.label.equals(saveLabel(tools))) {
							click(c.index);
							break;
						}
					pendingDeck = -1;
					lastKey = null;
					bindControls();
				}));
				final int target = pendingDeck;
				buttons.addView(button("Switch", 14, true, false, true, null, () -> {
					pendingDeck = -1;
					callNative(() -> EpNativeActivity.dualScreenCombo(0, target));
				}));
				buttons.addView(button("Cancel", 14, true, false, true, null, () -> {
					pendingDeck = -1;
					lastKey = null;
					bindControls();
				}));
				confirmRow.addView(buttons, matchWrap(dp(6)));
			}
			confirmRow.setVisibility(pendingDeck >= 0 || pendingExit ? View.VISIBLE : View.GONE);

			/* shown card: copies in deck + add/remove */
			cardFlow.removeAllViews();
			if (cardState != null && mode.equals("deck")) {
				final int inDeck = cardState.inMain + cardState.inExtra;
				// just the card's name and how many copies are in the deck
				final var sb = new SpannableStringBuilder(cardName);
				sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), 0);
				sb.append("   ");
				final int s = sb.length();
				sb.append(String.valueOf(inDeck + cardState.inSide)).append("/").append(String.valueOf(cardState.limit));
				sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), 0);
				sb.setSpan(new ForegroundColorSpan(cardState.limit == 0 ? T.lpOpp : T.highlight), s, sb.length(), 0);
				if (cardState.limit == 0)
					sb.append("  Forbidden");
				cardCount.setText(sb);
				cardFlow.addView(button("\uFF0B SIDE", 15, true, false, cardState.canAdd, null,
						() -> callNative(() -> EpNativeActivity.dualScreenDeckCard(1, 0))));
				cardFlow.addView(button("\uFF0B ADD", 15, true, true, cardState.canAdd, null,
						() -> callNative(() -> EpNativeActivity.dualScreenDeckCard(0, 0))));
				cardFlow.addView(button("\uFF0D REMOVE", 15, true, false, inDeck + cardState.inSide > 0, null,
						() -> callNative(() -> EpNativeActivity.dualScreenDeckCard(2, 0))));
			} else {
				cardCount.setText(mode.equals("side") ? "Side deck: tap cards on the top screen to swap them" : "");
			}
			cardCount.setTextColor(T.text);
			cardCount.setVisibility(cardCount.getText().length() == 0 ? View.GONE : View.VISIBLE);

			/* quick type filters + search */
			filterFlow.removeAllViews();
			if (mode.equals("deck")) {
				// one "Category" button instead of a row of types; the list skips "(All)"
				String cat = null;
				for (Item it : cardTypes)
					if (it.selected && it.index > 0)
						cat = it.name;
				filterFlow.addView(button("\u25A4 " + (cat == null ? "Category" : cat) + " \u25BE", 15, true, cat != null, true, null, () -> {
					pickerKind = pickerKind == 3 ? 0 : 3;
					lastKey = null;
					bindControls();
				}));
				filterFlow.addView(button("\uD83D\uDD0D Search", 15, true, false, true, null,
						() -> callNative(EpNativeActivity::dualScreenSearch)));
				for (Control c : tools)
					if (c.role == R_FILTER)
						filterFlow.addView(button("\u21BA Reset", 15, true, false, c.has(F_ENABLED), null, () -> click(c.index)));
			}

			/* the editor's own buttons; Save glows while there are unsaved changes */
			deckFlow.removeAllViews();
			// Everyday tools first; sorting, sharing and the destructive ones behind "More"
			Control exit = null;
			final List<Control> more = new ArrayList<>();
			for (Control c : tools) {
				switch (c.role) {
					case R_FILTER: break;
					case R_EXIT: exit = c; break;
					case R_MORE:
					case R_DANGER: more.add(c); break;
					default: {
						final boolean hl = c.role == R_SAVE && deckInfo != null && deckInfo.dirty;
						deckFlow.addView(button((c.role == R_SAVE ? "\uD83D\uDCBE " : "") + c.label, 14, true, hl, c.has(F_ENABLED), null, () -> click(c.index)));
						break;
					}
				}
			}
			if (!more.isEmpty()) {
				deckFlow.addView(button(deckMoreOpen ? "\u25B4 Less" : "\u22EF More", 13, true, false, true, null, () -> {
					deckMoreOpen = !deckMoreOpen;
					lastKey = null;
					bindControls();
				}));
				if (deckMoreOpen) {
					for (Control c : more) {
						final View b = button(c.label, 13, true, false, c.has(F_ENABLED), null, () -> click(c.index));
						if (c.role == R_DANGER)
							tintLabel(b, T.lpOpp);
						deckFlow.addView(b);
					}
				}
			}
			if (exit != null) {
				final Control ex = exit;
				deckFlow.addView(button("\u2190 " + ex.label, 13, true, false, ex.has(F_ENABLED), null, () -> {
					if (deckInfo != null && deckInfo.dirty)
						confirmExit(); // the game would drop unsaved edits without asking
					else
						click(ex.index);
				}));
			}
			filterFlow.setVisibility(filterFlow.getChildCount() == 0 ? View.GONE : View.VISIBLE);
		}

		private void tintLabel(View button, int color) {
			if (button instanceof ViewGroup) {
				final ViewGroup g = (ViewGroup) button;
				final View last = g.getChildAt(g.getChildCount() - 1);
				if (last instanceof TextView)
					((TextView) last).setTextColor(color);
			}
		}

		private View chip(String text, boolean on, Runnable onTap) {
			final var t = label(13, on ? T.onHighlight : T.text);
			t.setTypeface(Typeface.DEFAULT_BOLD);
			t.setText(text);
			t.setSingleLine(true);
			t.setEllipsize(TextUtils.TruncateAt.END);
			t.setPadding(dp(10), dp(5), dp(10), dp(5));
			final var bg = new GradientDrawable();
			bg.setCornerRadius(dp(4));
			if (on)
				bg.setColor(T.highlight);
			bg.setStroke(dp(1), on ? T.highlight : T.btnEdge);
			t.setBackground(bg);
			t.setOnClickListener(v -> onTap.run());
			final var lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.rightMargin = dp(6);
			t.setLayoutParams(lp);
			return t;
		}

		/** Header shortcuts: switch deck, banlist, and the name used by Save as / Rename. */
		private void bindDeckChips(boolean editing) {
			deckChips.removeAllViews();
			if (!editing || deckInfo == null) {
				deckChips.setVisibility(View.GONE);
				return;
			}
			deckChips.setVisibility(View.VISIBLE);
			deckChips.addView(chip("\uD83D\uDCC2 Open \u25BE", pickerKind == 1, () -> {
				pickerKind = pickerKind == 1 ? 0 : 1;
				lastKey = null;
				bindControls();
			}));
			deckChips.addView(chip("\uD83D\uDCCB " + (deckInfo.banlist.isEmpty() ? "Banlist" : deckInfo.banlist) + " \u25BE", pickerKind == 2, () -> {
				pickerKind = pickerKind == 2 ? 0 : 2;
				lastKey = null;
				bindControls();
			}));
			deckChips.addView(chip("\u270E " + (deckInfo.editName.isEmpty() ? "Deck name" : deckInfo.editName), false,
					() -> callNative(EpNativeActivity::dualScreenEditDeckName)));
			if (deckInfo.dirty) {
				final var badge = label(12, T.onHighlight);
				badge.setTypeface(Typeface.DEFAULT_BOLD);
				badge.setText("\u25CF UNSAVED");
				badge.setPadding(dp(8), dp(5), dp(8), dp(5));
				final var bb = new GradientDrawable();
				bb.setColor(T.highlight);
				bb.setCornerRadius(dp(3));
				badge.setBackground(bb);
				deckChips.addView(badge);
			}
		}

		/** A card picture tile with an optional count badge. */
		private View tile(int code, String caption, int count, boolean selected, Runnable onTap, Runnable onHold) {
			final int w = dp(80), h = dp(116);
			final var tile = new LinearLayout(getContext());
			tile.setOrientation(LinearLayout.VERTICAL);
			tile.setGravity(Gravity.CENTER_HORIZONTAL);
			tile.setTag(code);
			final var frame = new FrameLayout(getContext());
			final var bg = new GradientDrawable();
			bg.setCornerRadius(dp(2));
			bg.setColor(Color.argb(80, 0, 0, 0));
			bg.setStroke(dp(selected ? 3 : 1), selected ? T.highlight : T.border);
			frame.setBackground(bg);
			frame.setPadding(dp(3), dp(3), dp(3), dp(3));
			final var iv = new ImageView(getContext());
			iv.setTag("img");
			iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
			final Bitmap b = thumb(code);
			if (b != null)
				iv.setImageBitmap(b);
			frame.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			final var loading = label(18, T.subtle);
			loading.setTag("ph");
			loading.setText("\u2026");
			loading.setGravity(Gravity.CENTER);
			loading.setVisibility(b == null ? View.VISIBLE : View.GONE);
			frame.addView(loading, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			if (count > 1) {
				final var badge = label(12, T.onHighlight);
				badge.setTypeface(Typeface.DEFAULT_BOLD);
				badge.setText("\u00D7" + count);
				badge.setPadding(dp(5), dp(1), dp(5), dp(1));
				final var bb = new GradientDrawable();
				bb.setCornerRadius(dp(3));
				bb.setColor(T.highlight);
				badge.setBackground(bb);
				frame.addView(badge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END));
			}
			tile.addView(frame, new LinearLayout.LayoutParams(w, h));
			if (caption != null) {
				final var cap = label(11, T.subtle);
				cap.setText(caption);
				cap.setGravity(Gravity.CENTER);
				tile.addView(cap, new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT));
			}
			tile.setOnClickListener(v -> onTap.run());
			tile.setOnLongClickListener(v -> {
				onHold.run();
				return true;
			});
			return tile;
		}

		/** Puts newly arrived pictures into grid tiles (tagged with their card code). */
		private void fillImages(ViewGroup group) {
			for (int i = 0; i < group.getChildCount(); i++) {
				final View v = group.getChildAt(i);
				if (v.getTag() instanceof Integer) {
					final ImageView iv = v.findViewWithTag("img");
					if (iv != null && iv.getDrawable() == null) {
						final Bitmap b = thumbs.get((Integer) v.getTag());
						if (b != null) {
							iv.setImageBitmap(b);
							final View ph = v.findViewWithTag("ph");
							if (ph != null)
								ph.setVisibility(View.GONE);
						}
					}
				} else if (v instanceof ViewGroup) {
					fillImages((ViewGroup) v);
				}
			}
		}

		/** Long press in the deck editor: show the card, then open it full screen. */
		private void fullView(int code) {
			callNative(() -> EpNativeActivity.dualScreenDeckCard(3, code));
			openViewerFor(code);
		}

		/** Search results or the deck itself as picture grids. */
		private String gridKey = null;

		private void bindGrid() {
			final int shown = cardState != null ? cardState.code : 0;
			final var gk = new StringBuilder().append(tab).append('|').append(shown).append('|').append(resultCount);
			if (tab == 1)
				for (Integer r : results)
					gk.append(',').append(r);
			else
				for (int[] dc : deckCards)
					gk.append(',').append(dc[0]).append(':').append(dc[1]);
			if (gk.toString().equals(gridKey) && gridBox.getChildCount() > 0)
				return; // same cards: keep the tiles (and their pictures and scroll position)
			gridKey = gk.toString();
			gridBox.removeAllViews();
			if (tab == 1) {
				gridBox.addView(heading(resultCount > results.size()
						? "Results: " + resultCount + " (first " + results.size() + " \u2014 narrow the search)"
						: "Results: " + resultCount));
				final var flow = new FlowLayout(getContext(), dp(8));
				for (Integer code : results) {
					final int c = code;
					flow.addView(tile(c, null, 1, c == shown,
							() -> callNative(() -> EpNativeActivity.dualScreenDeckCard(3, c)),
							() -> fullView(c)));
				}
				gridBox.addView(flow, matchWrap(dp(6)));
				return;
			}
			final String[] names = {"Main", "Extra", "Side"};
			for (int section = 0; section < 3; section++) {
				// one tile per card with a copy count, in deck order
				final var order = new ArrayList<Integer>();
				final var counts = new java.util.HashMap<Integer, Integer>();
				int total = 0;
				for (int[] dc : deckCards) {
					if (dc[0] != section)
						continue;
					total++;
					if (!counts.containsKey(dc[1]))
						order.add(dc[1]);
					final Integer prev = counts.get(dc[1]);
					counts.put(dc[1], prev == null ? 1 : prev + 1);
				}
				gridBox.addView(heading(names[section] + "  " + total), matchWrap(dp(section == 0 ? 0 : 12)));
				final var flow = new FlowLayout(getContext(), dp(8));
				for (Integer code : order) {
					final int c = code;
					flow.addView(tile(c, null, counts.get(code), c == shown,
							() -> callNative(() -> EpNativeActivity.dualScreenDeckCard(3, c)),
							() -> fullView(c)));
				}
				gridBox.addView(flow, matchWrap(dp(6)));
			}
		}

		/** The game's Save button is tagged with its own role (see collectControls). */
		private String saveLabel(List<Control> tools) {
			for (Control c : tools)
				if (c.role == R_SAVE)
					return c.label;
			return "";
		}

		private void stat(SpannableStringBuilder sb, String what, int n, boolean bad) {
			sb.append(what).append(' ');
			final int s = sb.length();
			sb.append(String.valueOf(n));
			sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), 0);
			sb.setSpan(new ForegroundColorSpan(bad ? T.lpOpp : T.text), s, sb.length(), 0);
		}

		private void onPick(Item it) {
			if (it == null || it.selected)
				return;
			final int kind = pickerKind;
			pickerKind = 0;
			lastKey = null;
			if (kind == 1) {
				if (deckInfo != null && deckInfo.dirty) {
					pendingDeck = it.index;
					lastKey = null;
					bindControls();
					return;
				}
				callNative(() -> EpNativeActivity.dualScreenCombo(0, it.index));
			} else if (kind == 3) {
				callNative(() -> EpNativeActivity.dualScreenCombo(2, it.index));
			} else {
				callNative(() -> EpNativeActivity.dualScreenCombo(1, it.index));
			}
			bindControls();
		}

		private void bindMenu(List<Control> menu) {
			homeFlow.removeAllViews();
			for (Control c : menu) {
				final View b = button(c.label, 17, false, false, c.has(F_ENABLED), null, () -> click(c.index));
				b.setMinimumWidth(dp(200));
				homeFlow.addView(b);
			}
		}

		private void bindLegend() {
			legend.removeAllViews();
			if (!controller)
				return;
			if (navOn) {
				addLegend("\u271A", "Move");
				addLegend("A", "Press");
				addLegend("X", "Hold");
				addLegend("B", "Field");
			} else {
				addLegend("A", "Select");
				addLegend("B", mode.equals("deck") ? "Add/Remove" : "Back");
				addLegend("\u271A", "Buttons");
				addLegend("L2 R2", "Tabs");
			}
		}

		private CharSequence lpLine(String who, int lp, int color, boolean right) {
			final var sb = new SpannableStringBuilder();
			final String lpText = String.valueOf(lp);
			if (right)
				sb.append(who).append("  ");
			final int s = sb.length();
			sb.append(lpText);
			sb.setSpan(new ForegroundColorSpan(color), s, sb.length(), 0);
			sb.setSpan(new RelativeSizeSpan(1.5f), s, sb.length(), 0);
			sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), 0);
			if (!right)
				sb.append("  ").append(who);
			return sb;
		}

		private View phasePill(Control c) {
			final boolean current = c.has(F_CURRENT);
			final boolean pressable = !c.has(F_INERT) && c.has(F_ENABLED);
			final var row = new LinearLayout(getContext());
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(Gravity.CENTER);
			row.setPadding(dp(12), dp(6), dp(12), dp(6));
			final var bg = new GradientDrawable();
			bg.setCornerRadius(dp(6));
			if (current) {
				bg.setColor(T.highlight);
			} else if (pressable) {
				bg.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
				bg.setColors(new int[]{T.btnTop, T.btnBottom});
				bg.setStroke(dp(1), T.btnEdge);
			} else {
				bg.setColor(Color.argb(60, 255, 255, 255));
			}
			row.setBackground(bg);
			if (controller && pressable && (c.role == R_PHASE_L || c.role == R_PHASE_R)) {
				final var g = glyph(c.role == R_PHASE_L ? "L" : "R");
				((LinearLayout.LayoutParams) g.getLayoutParams()).rightMargin = dp(6);
				row.addView(g);
			}
			final var t = label(14, current ? T.onHighlight : T.btnText);
			t.setTypeface(Typeface.DEFAULT_BOLD);
			t.setText(c.label);
			row.addView(t);
			if (pressable && !current) {
				row.setOnClickListener(v -> click(c.index));
				Fx.pressable(row);
			}
			if (current && !c.label.equals(lastPhase)) {
				lastPhase = c.label;
				Fx.pulse(row);
			}
			final var lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.leftMargin = lp.rightMargin = dp(3);
			row.setLayoutParams(lp);
			return row;
		}

		private void addLegend(String which, String what) {
			final var g = glyph(which);
			((LinearLayout.LayoutParams) g.getLayoutParams()).leftMargin = dp(8);
			legend.addView(g);
			final var t = label(11, T.subtle);
			t.setText(what);
			t.setPadding(dp(5), 0, 0, 0);
			legend.addView(t);
		}

		/* ---- list adapters ---- */

		private final class LineAdapter extends BaseAdapter {
			private List<String> lines = new ArrayList<>();

			void setLines(List<String> l) {
				lines = l;
				notifyDataSetChanged();
			}

			@Override
			public int getCount() {
				return lines.size();
			}

			@Override
			public String getItem(int position) {
				return lines.get(position);
			}

			@Override
			public long getItemId(int position) {
				return position;
			}

			@Override
			public View getView(int position, View convertView, ViewGroup parent) {
				final TextView v = convertView instanceof TextView ? (TextView) convertView : label(14, T.text);
				v.setPadding(dp(4), dp(3), dp(4), dp(3));
				v.setText(getItem(position));
				return v;
			}
		}

		private final class ItemAdapter extends BaseAdapter {
			private List<Item> items = new ArrayList<>();

			void setItems(List<Item> l) {
				items = new ArrayList<>(l);
				notifyDataSetChanged();
			}

			@Override
			public int getCount() {
				return items.size();
			}

			@Override
			public Item getItem(int position) {
				return position >= 0 && position < items.size() ? items.get(position) : null;
			}

			@Override
			public long getItemId(int position) {
				return position;
			}

			@Override
			public View getView(int position, View convertView, ViewGroup parent) {
				final TextView v = convertView instanceof TextView ? (TextView) convertView : label(16, T.text);
				final Item it = items.get(position);
				v.setPadding(dp(12), dp(10), dp(12), dp(10));
				v.setText(it.selected ? "\u2713  " + it.name : it.name);
				v.setTypeface(it.selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
				v.setTextColor(it.selected ? T.highlight : T.text);
				if (it.selected) {
					final var bg = new GradientDrawable();
					bg.setCornerRadius(dp(3));
					bg.setColor(Color.argb(40, Color.red(T.highlight), Color.green(T.highlight), Color.blue(T.highlight)));
					v.setBackground(bg);
				} else {
					v.setBackground(null);
				}
				return v;
			}
		}
	}
}

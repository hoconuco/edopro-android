package io.github.edo9300.edopro;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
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
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Companion UI for devices with a second built-in screen (Retroid Pocket Duo, AYN Thor, ...).
 * <p>
 * The game keeps rendering on the activity's display. This class shows, on the other display:
 * the inspected card (art + full text), duel status (LP, turn, phase), touch copies of the
 * game's buttons (phases, card actions, prompts, deck editor tools), the duel log and chat,
 * and controller button hints. The native side pushes updates through
 * {@link EpNativeActivity}'s dualScreen* methods, which may be called from any thread; taps
 * go back through {@link EpNativeActivity#dualScreenClick(int)}.
 * <p>
 * State lives here rather than in the Presentation so that it survives the secondary
 * screen being turned off and on again (the Duo lets you do that with the function key).
 */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
final class DualScreen implements DisplayManager.DisplayListener {
	private static final String TAG = "EDOProDualScreen";
	private static final int MAX_LINES = 500;

	/* Palette, matched to the game's purple hex theme */
	private static final int BG_TOP = Color.rgb(22, 14, 46);
	private static final int BG_BOTTOM = Color.rgb(8, 6, 20);
	private static final int HEX_LINE = Color.argb(46, 140, 110, 255);
	private static final int GLOW_WARM = Color.argb(70, 255, 120, 40);
	private static final int GLOW_COOL = Color.argb(80, 124, 58, 237);
	private static final int PANEL = Color.argb(215, 22, 17, 48);
	private static final int PANEL_BORDER = Color.argb(160, 124, 92, 246);
	private static final int TEXT = Color.rgb(242, 239, 255);
	private static final int SUBTLE = Color.rgb(168, 160, 205);
	private static final int ACCENT = Color.rgb(196, 160, 255);
	private static final int GOLD = Color.rgb(250, 204, 21);
	private static final int BTN_TOP = Color.rgb(139, 92, 246);
	private static final int BTN_BOTTOM = Color.rgb(91, 33, 182);
	private static final int BTN_PRESSED = Color.rgb(67, 26, 140);
	private static final int BTN_EDGE = Color.rgb(196, 170, 255);
	private static final int LP_SELF = Color.rgb(96, 205, 255);
	private static final int LP_OPP = Color.rgb(255, 120, 140);

	/* Matches the enums in porting_android.cpp */
	private static final int G_PHASE = 0, G_ACTION = 1, G_PROMPT = 2, G_DUEL = 3, G_DECK = 4;
	private static final int R_PRIMARY = 1, R_SECONDARY = 2, R_PHASE_L = 3, R_PHASE_R = 4;
	private static final int F_ENABLED = 1, F_PRESSED = 2, F_CURRENT = 4, F_INERT = 8, F_TOGGLE = 16;

	private static final int TAB_CARD = 0, TAB_LOG = 1, TAB_CHAT = 2;

	private static final class Control {
		int index, group, role, flags;
		String label;

		boolean has(int f) {
			return (flags & f) != 0;
		}
	}

	private final Activity activity;
	private final DisplayManager displayManager;
	private final Handler ui = new Handler(Looper.getMainLooper());

	// Mirrored state (UI thread only)
	private int cardCode = 0;
	private String cardName = "", cardInfo = "", cardData = "", cardSet = "", cardPasscode = "", cardText = "";
	private Bitmap cardImage = null;
	private final ArrayList<String> log = new ArrayList<>();
	private final ArrayList<String> chat = new ArrayList<>();
	private int tab = TAB_CARD;
	private String mode = "menu";
	private int lpSelf = 0, lpOpp = 0, turn = 0;
	private String nameSelf = "", nameOpp = "";
	private final ArrayList<String> prompts = new ArrayList<>();
	private final ArrayList<Control> controls = new ArrayList<>();
	private boolean controller = false;
	private boolean panelShown = false;
	private byte[] cardImageBytes = null;
	private final android.content.SharedPreferences prefs;

	private CompanionPresentation presentation = null;
	private boolean started = false;

	static boolean isSupported() {
		return Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1;
	}

	DualScreen(Activity activity) {
		this.activity = activity;
		this.displayManager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
		this.prefs = activity.getSharedPreferences("dual_screen", Context.MODE_PRIVATE);
	}

	/** Face buttons printed Nintendo style (A right, B bottom), like the Retroid/AYN handhelds. */
	private boolean nintendoLayout() {
		final String maker = (Build.MANUFACTURER + " " + Build.BRAND + " " + Build.MODEL).toLowerCase(java.util.Locale.ROOT);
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

	// While the companion screen is up, the game moves its phase/chain buttons off the
	// main screen; when it goes away (screen turned off) they come back.
	private static void setNativeActive(boolean active) {
		try {
			EpNativeActivity.dualScreenSetActive(active);
		} catch (UnsatisfiedLinkError e) {
			Log.w(TAG, "Native side not ready: " + e);
		}
	}

	private static void click(int index) {
		try {
			EpNativeActivity.dualScreenClick(index);
		} catch (UnsatisfiedLinkError e) {
			Log.w(TAG, "Native side not ready: " + e);
		}
	}

	/* ---------------- updates from native (any thread) ---------------- */

	void showCard(int code, String name, String info, String data, String set, String passcode, String text, byte[] image) {
		// Decode off the UI thread, sized for a ~1240x1080 panel.
		final Bitmap bmp = image != null ? decode(image, 900) : null;
		ui.post(() -> {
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
		});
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

	/**
	 * What the game is currently showing, one record per line, tab separated:
	 * mode/status/prompt/ctl records (see sendSnapshot in porting_android.cpp).
	 */
	void setControls(String snapshot) {
		final var newControls = new ArrayList<Control>();
		final var newPrompts = new ArrayList<String>();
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
					case "ctl": {
						final var c = new Control();
						c.index = Integer.parseInt(f[1]);
						c.group = Integer.parseInt(f[2]);
						c.role = Integer.parseInt(f[3]);
						c.flags = Integer.parseInt(f[4]);
						c.label = f[5];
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
		ui.post(() -> {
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
			if (presentation != null)
				presentation.bindControls();
		});
	}

	void setController(boolean active) {
		ui.post(() -> {
			controller = active;
			if (presentation != null)
				presentation.bindControls();
		});
	}

	void padPressed(String which) {
		ui.post(() -> {
			if (presentation != null)
				presentation.flash(nz(which));
		});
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

	/** Dark purple gradient with a faint hexagon grid and two soft glows, like the game's backdrop. */
	private static final class HexBackground extends Drawable {
		private final Paint fill = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final float hex;

		HexBackground(float hexSize) {
			hex = hexSize;
			line.setStyle(Paint.Style.STROKE);
			line.setStrokeWidth(Math.max(1f, hexSize / 30f));
			line.setColor(HEX_LINE);
		}

		private Bitmap cache = null;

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
			fill.setShader(new LinearGradient(0, 0, 0, height, BG_TOP, BG_BOTTOM, Shader.TileMode.CLAMP));
			canvas.drawRect(0, 0, width, height, fill);
			final float r = Math.max(width, height) * 0.6f;
			glow.setShader(new RadialGradient(width * 0.95f, height * 0.05f, r, GLOW_COOL, Color.TRANSPARENT, Shader.TileMode.CLAMP));
			canvas.drawRect(0, 0, width, height, glow);
			glow.setShader(new RadialGradient(width * 0.05f, height * 1.0f, r * 0.8f, GLOW_WARM, Color.TRANSPARENT, Shader.TileMode.CLAMP));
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

	/* ---------------- the actual secondary-screen UI ---------------- */

	private final class CompanionPresentation extends Presentation {
		private ImageView image;
		private TextView name, details, text, placeholder;
		private ScrollView textScroll;
		private ListView list;
		private ArrayAdapter<String> adapter;
		private View cardView;
		private LinearLayout status, actionsPanel, promptPanel, deckPanel, legend;
		private FlowLayout actionsFlow, promptFlow, deckFlow, duelFlow;
		private TextView promptText, statusSelf, statusOpp, statusTurn, actionsTitle;
		private LinearLayout phaseRow;
		private final TextView[] tabs = new TextView[3];
		private String lastControlsKey = null;
		private TextView flashView;
		private FrameLayout viewer;
		private ImageView viewerImage;
		private Bitmap viewerBitmap;

		void openViewer() {
			final byte[] data = cardImageBytes;
			if (data == null)
				return;
			final Bitmap full = decode(data, 4096); // the downloaded file at its own resolution
			if (full == null)
				return;
			viewerBitmap = full;
			viewerImage.setImageBitmap(full);
			viewer.setVisibility(View.VISIBLE);
			viewer.setAlpha(0f);
			viewerImage.setScaleX(0.9f);
			viewerImage.setScaleY(0.9f);
			viewer.animate().alpha(1f).setDuration(150).start();
			viewerImage.animate().scaleX(1f).scaleY(1f).setDuration(180).start();
		}

		void closeViewer() {
			viewer.animate().alpha(0f).setDuration(120).withEndAction(() -> {
				viewer.setVisibility(View.GONE);
				viewerImage.setImageBitmap(null);
				viewerBitmap = null;
			}).start();
		}

		/** Briefly shows which controller button the game received. */
		void flash(String which) {
			if (flashView == null)
				return;
			final var g = glyph(which);
			flashView.setText(which);
			flashView.setTextSize(TypedValue.COMPLEX_UNIT_SP, which.length() > 1 ? 16 : 40);
			flashView.setBackground(g.getBackground());
			flashView.animate().cancel();
			flashView.setVisibility(View.VISIBLE);
			flashView.setAlpha(0.95f);
			flashView.setScaleX(1f);
			flashView.setScaleY(1f);
			flashView.animate().alpha(0f).scaleX(1.4f).scaleY(1.4f).setStartDelay(150).setDuration(350)
					.withEndAction(() -> flashView.setVisibility(View.GONE)).start();
		}

		CompanionPresentation(Context outer, Display display) {
			super(outer, display);
		}

		private int dp(float v) {
			return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
		}

		private TextView label(float sp, int color) {
			final var tv = new TextView(getContext());
			tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
			tv.setTextColor(color);
			return tv;
		}

		private void spaced(TextView tv, float em) {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
				tv.setLetterSpacing(em);
		}

		private GradientDrawable panelBg() {
			final var d = new GradientDrawable();
			d.setColor(PANEL);
			d.setCornerRadius(dp(14));
			d.setStroke(dp(1), PANEL_BORDER);
			return d;
		}

		private Drawable buttonBg(boolean highlight, boolean toggledOn) {
			final var normal = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BTN_TOP, BTN_BOTTOM});
			normal.setCornerRadius(dp(12));
			normal.setStroke(dp(highlight || toggledOn ? 2 : 1), highlight || toggledOn ? GOLD : BTN_EDGE);
			final var pressed = new GradientDrawable();
			pressed.setColor(BTN_PRESSED);
			pressed.setCornerRadius(dp(12));
			pressed.setStroke(dp(2), GOLD);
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
			switch (which) {
				case "A": color = Color.rgb(220, 38, 38); break;
				case "B": color = Color.rgb(234, 179, 8); break;
				case "X": color = Color.rgb(37, 99, 235); break;
				case "Y": color = Color.rgb(22, 163, 74); break;
				default: break;
			}
			bg.setColor(color);
			if (which.length() == 1 && "ABXY".contains(which)) {
				bg.setShape(GradientDrawable.OVAL);
				g.setLayoutParams(new LinearLayout.LayoutParams(dp(22), dp(22)));
			} else {
				bg.setCornerRadius(dp(6));
				g.setPadding(dp(6), 0, dp(6), 0);
				g.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(22)));
			}
			g.setBackground(bg);
			return g;
		}

		/** A game-style purple button that presses the matching button in the game. */
		private View button(Control c, float sp, boolean compact) {
			final var row = new LinearLayout(getContext());
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(Gravity.CENTER);
			final boolean highlight = c.role == R_PRIMARY;
			row.setBackground(buttonBg(highlight, c.has(F_TOGGLE) && c.has(F_PRESSED)));
			row.setPadding(dp(compact ? 12 : 18), dp(compact ? 8 : 12), dp(compact ? 12 : 18), dp(compact ? 8 : 12));
			row.setMinimumWidth(dp(compact ? 64 : 96));
			String hint = null;
			if (controller) {
				switch (c.role) {
					case R_PRIMARY: hint = "Y"; break;
					case R_SECONDARY: hint = "X"; break;
					case R_PHASE_L: hint = "L"; break;
					case R_PHASE_R: hint = "R"; break;
					default: break;
				}
			}
			if (hint != null) {
				final var g = glyph(hint);
				final var lp = (LinearLayout.LayoutParams) g.getLayoutParams();
				lp.rightMargin = dp(8);
				row.addView(g);
			}
			final var t = label(sp, TEXT);
			t.setTypeface(Typeface.DEFAULT_BOLD);
			t.setText(c.label);
			t.setShadowLayer(dp(2), 0, dp(1), Color.argb(160, 0, 0, 0));
			row.addView(t);
			final boolean enabled = c.has(F_ENABLED);
			row.setAlpha(enabled ? 1f : 0.4f);
			row.setEnabled(enabled);
			row.setClickable(enabled);
			if (enabled)
				row.setOnClickListener(v -> click(c.index));
			return row;
		}

		@Override
		protected void onCreate(Bundle savedInstanceState) {
			super.onCreate(savedInstanceState);
			// Keep keyboard/gamepad focus on the game window; touches still reach this screen.
			getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
					| WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

			final int pad = dp(10);
			final var root = new LinearLayout(getContext());
			root.setOrientation(LinearLayout.VERTICAL);
			root.setBackground(new HexBackground(dp(34)));
			root.setPadding(pad, pad, pad, pad);

			/* --- duel status: LP, turn, phase --- */
			status = new LinearLayout(getContext());
			status.setOrientation(LinearLayout.VERTICAL);
			status.setBackground(panelBg());
			status.setPadding(dp(14), dp(8), dp(14), dp(8));
			final var lpRow = new LinearLayout(getContext());
			lpRow.setOrientation(LinearLayout.HORIZONTAL);
			lpRow.setGravity(Gravity.CENTER_VERTICAL);
			statusSelf = label(15, TEXT);
			statusOpp = label(15, TEXT);
			statusOpp.setGravity(Gravity.END);
			statusTurn = label(13, GOLD);
			statusTurn.setTypeface(Typeface.DEFAULT_BOLD);
			statusTurn.setGravity(Gravity.CENTER);
			spaced(statusTurn, 0.15f);
			lpRow.addView(statusSelf, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			lpRow.addView(statusTurn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			lpRow.addView(statusOpp, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			status.addView(lpRow);
			phaseRow = new LinearLayout(getContext());
			phaseRow.setOrientation(LinearLayout.HORIZONTAL);
			phaseRow.setGravity(Gravity.CENTER);
			status.addView(phaseRow, matchWrap(dp(6)));
			root.addView(status, matchWrap(0));

			/* --- main content: card / log / chat --- */
			final var content = new FrameLayout(getContext());
			content.setBackground(panelBg());
			content.setPadding(pad, pad, pad, pad);

			final var card = new LinearLayout(getContext());
			card.setOrientation(LinearLayout.HORIZONTAL);
			final var imageFrame = new FrameLayout(getContext());
			image = new ImageView(getContext());
			image.setScaleType(ImageView.ScaleType.FIT_CENTER);
			image.setAdjustViewBounds(true);
			imageFrame.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			placeholder = label(15, SUBTLE);
			placeholder.setGravity(Gravity.CENTER);
			placeholder.setText("Tap or hover a card");
			imageFrame.addView(placeholder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			card.addView(imageFrame, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.42f));

			final var info = new LinearLayout(getContext());
			info.setOrientation(LinearLayout.VERTICAL);
			info.setPadding(dp(14), 0, 0, 0);
			name = label(21, TEXT);
			name.setTypeface(Typeface.DEFAULT_BOLD);
			name.setShadowLayer(dp(3), 0, dp(1), Color.argb(200, 0, 0, 0));
			details = label(13, ACCENT);
			details.setPadding(0, dp(4), 0, dp(8));
			text = label(15, TEXT);
			text.setLineSpacing(dp(2), 1f);
			textScroll = new ScrollView(getContext());
			textScroll.addView(text);
			info.addView(name);
			info.addView(details);
			info.addView(textScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			card.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.58f));
			cardView = card;
			content.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

			list = new ListView(getContext());
			list.setDivider(null);
			list.setStackFromBottom(true);
			list.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
			adapter = new ArrayAdapter<>(getContext(), android.R.layout.simple_list_item_1, new ArrayList<>()) {
				@Override
				public View getView(int position, View convertView, ViewGroup parent) {
					final var v = (TextView) super.getView(position, convertView, parent);
					v.setTextColor(TEXT);
					v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
					v.setMinHeight(0);
					v.setPadding(dp(4), dp(3), dp(4), dp(3));
					return v;
				}
			};
			list.setAdapter(adapter);
			content.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			final var contentLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
			contentLp.topMargin = pad;
			root.addView(content, contentLp);

			/* --- card actions (Summon, Set, Activate...) + chain options --- */
			actionsPanel = new LinearLayout(getContext());
			actionsPanel.setOrientation(LinearLayout.VERTICAL);
			actionsPanel.setBackground(panelBg());
			actionsPanel.setPadding(pad, dp(8), pad, pad);
			actionsTitle = label(12, SUBTLE);
			spaced(actionsTitle, 0.12f);
			actionsTitle.setText("ACTIONS");
			actionsPanel.addView(actionsTitle);
			actionsFlow = new FlowLayout(getContext(), dp(8));
			actionsPanel.addView(actionsFlow, matchWrap(dp(6)));
			duelFlow = new FlowLayout(getContext(), dp(6));
			actionsPanel.addView(duelFlow, matchWrap(dp(8)));
			root.addView(actionsPanel, matchWrap(pad));

			/* --- whatever the game is asking --- */
			promptPanel = new LinearLayout(getContext());
			promptPanel.setOrientation(LinearLayout.VERTICAL);
			final var promptBg = panelBg();
			promptBg.setStroke(dp(2), GOLD);
			promptPanel.setBackground(promptBg);
			promptPanel.setPadding(dp(14), dp(10), dp(14), dp(12));
			promptText = label(16, TEXT);
			promptText.setTypeface(Typeface.DEFAULT_BOLD);
			promptText.setMaxLines(4);
			promptText.setEllipsize(TextUtils.TruncateAt.END);
			promptPanel.addView(promptText);
			promptFlow = new FlowLayout(getContext(), dp(8));
			promptPanel.addView(promptFlow, matchWrap(dp(10)));
			root.addView(promptPanel, matchWrap(pad));

			/* --- deck editor tools --- */
			deckPanel = new LinearLayout(getContext());
			deckPanel.setOrientation(LinearLayout.VERTICAL);
			deckPanel.setBackground(panelBg());
			deckPanel.setPadding(pad, dp(8), pad, pad);
			final var deckTitle = label(12, SUBTLE);
			spaced(deckTitle, 0.12f);
			deckTitle.setText("DECK");
			deckPanel.addView(deckTitle);
			deckFlow = new FlowLayout(getContext(), dp(8));
			deckPanel.addView(deckFlow, matchWrap(dp(6)));
			root.addView(deckPanel, matchWrap(pad));

			/* --- tabs + controller legend --- */
			final var bottom = new LinearLayout(getContext());
			bottom.setOrientation(LinearLayout.HORIZONTAL);
			bottom.setGravity(Gravity.CENTER_VERTICAL);
			final var segment = new LinearLayout(getContext());
			segment.setOrientation(LinearLayout.HORIZONTAL);
			segment.setBackground(panelBg());
			segment.setPadding(dp(4), dp(4), dp(4), dp(4));
			final String[] names = {"Card", "Duel log", "Chat"};
			for (int i = 0; i < 3; i++) {
				final int which = i;
				final var t = label(14, SUBTLE);
				t.setTypeface(Typeface.DEFAULT_BOLD);
				t.setText(names[i]);
				t.setGravity(Gravity.CENTER);
				t.setPadding(dp(16), dp(8), dp(16), dp(8));
				t.setOnClickListener(v -> {
					tab = which;
					bindTabs();
				});
				tabs[i] = t;
				segment.addView(t);
			}
			bottom.addView(segment);
			legend = new LinearLayout(getContext());
			legend.setOrientation(LinearLayout.HORIZONTAL);
			legend.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
			bottom.addView(legend, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			root.addView(bottom, matchWrap(pad));

			final var frame = new FrameLayout(getContext());
			frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			flashView = label(40, Color.WHITE);
			flashView.setTypeface(Typeface.DEFAULT_BOLD);
			flashView.setGravity(Gravity.CENTER);
			flashView.setVisibility(View.GONE);
			final var flashLp = new FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER);
			frame.addView(flashView, flashLp);
			viewer = new FrameLayout(getContext());
			viewer.setBackgroundColor(Color.argb(235, 5, 3, 14));
			viewer.setVisibility(View.GONE);
			viewerImage = new ImageView(getContext());
			viewerImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
			viewer.addView(viewerImage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			final var hint = label(13, SUBTLE);
			hint.setText("Tap to close");
			viewer.addView(hint, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
			viewer.setPadding(pad, pad, pad, pad);
			viewer.setOnClickListener(v -> closeViewer());
			frame.addView(viewer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			// Long press the art for the full resolution picture
			image.setOnLongClickListener(v -> {
				openViewer();
				return true;
			});
			setContentView(frame);
			bindCard(true);
			bindLists();
			bindTabs();
			bindControls();
		}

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
		}

		void bindLists() {
			if (adapter == null || tab == TAB_CARD)
				return;
			adapter.setNotifyOnChange(false);
			adapter.clear();
			adapter.addAll(tab == TAB_CHAT ? chat : log);
			adapter.notifyDataSetChanged();
		}

		void bindTabs() {
			if (cardView == null)
				return;
			cardView.setVisibility(tab == TAB_CARD ? View.VISIBLE : View.GONE);
			list.setVisibility(tab == TAB_CARD ? View.GONE : View.VISIBLE);
			for (int i = 0; i < 3; i++) {
				final boolean on = i == tab;
				tabs[i].setTextColor(on ? Color.WHITE : SUBTLE);
				if (on) {
					final var bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BTN_TOP, BTN_BOTTOM});
					bg.setCornerRadius(dp(10));
					tabs[i].setBackground(bg);
				} else {
					tabs[i].setBackground(null);
				}
			}
			bindLists();
		}

		private void show(View v, boolean visible) {
			final int want = visible ? View.VISIBLE : View.GONE;
			if (v.getVisibility() == want)
				return;
			v.setVisibility(want);
			if (visible) {
				v.setAlpha(0f);
				v.setTranslationY(dp(12));
				v.animate().alpha(1f).translationY(0).setDuration(180).start();
			}
		}

		void bindControls() {
			if (status == null)
				return;
			// Rebuild only when something visible changed (snapshots repeat a lot).
			final var key = new StringBuilder(mode).append('|').append(controller).append('|').append(panelShown).append('|')
					.append(lpSelf).append('|').append(lpOpp).append('|').append(turn).append('|')
					.append(nameSelf).append('|').append(nameOpp).append('|').append(prompts);
			for (Control c : controls)
				key.append('|').append(c.index).append(',').append(c.role).append(',').append(c.flags).append(',').append(c.label);
			if (key.toString().equals(lastControlsKey))
				return;
			lastControlsKey = key.toString();

			final boolean duel = mode.equals("duel");
			final List<Control> phases = new ArrayList<>(), actions = new ArrayList<>(), asks = new ArrayList<>(),
					duelExtras = new ArrayList<>(), deck = new ArrayList<>();
			for (Control c : controls) {
				switch (c.group) {
					case G_PHASE: phases.add(c); break;
					case G_ACTION: actions.add(c); break;
					case G_PROMPT: asks.add(c); break;
					case G_DUEL: duelExtras.add(c); break;
					case G_DECK: deck.add(c); break;
					default: break;
				}
			}

			/* status */
			show(status, duel);
			if (duel) {
				statusSelf.setText(lpLine(nameSelf.isEmpty() ? "You" : nameSelf, lpSelf, LP_SELF, false));
				statusOpp.setText(lpLine(nameOpp.isEmpty() ? "Opponent" : nameOpp, lpOpp, LP_OPP, true));
				statusTurn.setText(turn > 0 ? "TURN " + turn : "DUEL");
				phaseRow.removeAllViews();
				for (Control c : phases)
					phaseRow.addView(phasePill(c));
				phaseRow.setVisibility(phases.isEmpty() ? View.GONE : View.VISIBLE);
			}

			/* actions + chain options */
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
			duelFlow.removeAllViews();
			for (Control c : duelExtras)
				duelFlow.addView(button(c, 13, true));
			if (duel) {
				final var panel = new Control();
				panel.label = "\u2699 Game panel";
				panel.flags = F_ENABLED | F_TOGGLE | (panelShown ? F_PRESSED : 0);
				panel.index = -1;
				final View b = button(panel, 13, true);
				b.setOnClickListener(v -> {
					try {
						EpNativeActivity.dualScreenTogglePanel();
					} catch (UnsatisfiedLinkError ignored) {
					}
				});
				duelFlow.addView(b);
			}
			actionsTitle.setVisibility(actions.isEmpty() ? View.GONE : View.VISIBLE);
			actionsFlow.setVisibility(actions.isEmpty() ? View.GONE : View.VISIBLE);
			duelFlow.setVisibility(duelFlow.getChildCount() == 0 ? View.GONE : View.VISIBLE);
			show(actionsPanel, !actions.isEmpty() || duelFlow.getChildCount() > 0);

			/* prompt */
			promptFlow.removeAllViews();
			for (Control c : asks)
				promptFlow.addView(button(c, 17, false));
			promptText.setText(TextUtils.join("\n", prompts));
			promptText.setVisibility(prompts.isEmpty() ? View.GONE : View.VISIBLE);
			show(promptPanel, !asks.isEmpty() || !prompts.isEmpty());

			/* deck editor */
			deckFlow.removeAllViews();
			final boolean building = mode.equals("deck") || mode.equals("side");
			if (mode.equals("deck")) {
				final var search = new Control();
				search.label = "\uD83D\uDD0D  Search cards";
				search.flags = F_ENABLED;
				search.index = -1;
				final View b = button(search, 15, true);
				b.setOnClickListener(v -> {
					try {
						EpNativeActivity.dualScreenSearch();
					} catch (UnsatisfiedLinkError ignored) {
					}
				});
				deckFlow.addView(b);
			}
			for (Control c : deck)
				deckFlow.addView(button(c, 15, true));
			show(deckPanel, building && deckFlow.getChildCount() > 0);

			/* controller legend */
			legend.removeAllViews();
			if (controller) {
				addLegend("A", "Select");
				addLegend("B", "Back");
				addLegend("\u271A", "Cursor");
				addLegend("SELECT", "Tabs");
				final boolean nin = nintendoLayout();
				final var chip = label(12, TEXT);
				chip.setText(nin ? "Layout: Nintendo" : "Layout: Xbox");
				chip.setPadding(dp(10), dp(4), dp(10), dp(4));
				final var bg = new GradientDrawable();
				bg.setCornerRadius(dp(10));
				bg.setStroke(dp(1), BTN_EDGE);
				chip.setBackground(bg);
				final var lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
				lp.leftMargin = dp(12);
				chip.setLayoutParams(lp);
				chip.setOnClickListener(v -> {
					setNintendoLayout(!nin);
					lastControlsKey = null;
					bindControls();
				});
				legend.addView(chip);
			}
		}

		private CharSequence lpLine(String who, int lp, int color, boolean right) {
			final var sb = new android.text.SpannableStringBuilder();
			final String lpText = String.valueOf(lp);
			if (right) {
				sb.append(who).append("  ");
				final int s = sb.length();
				sb.append(lpText);
				sb.setSpan(new android.text.style.ForegroundColorSpan(color), s, sb.length(), 0);
				sb.setSpan(new android.text.style.RelativeSizeSpan(1.5f), s, sb.length(), 0);
				sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), s, sb.length(), 0);
			} else {
				sb.append(lpText);
				sb.setSpan(new android.text.style.ForegroundColorSpan(color), 0, sb.length(), 0);
				sb.setSpan(new android.text.style.RelativeSizeSpan(1.5f), 0, sb.length(), 0);
				sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, sb.length(), 0);
				sb.append("  ").append(who);
			}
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
			bg.setCornerRadius(dp(20));
			if (current) {
				bg.setColor(GOLD);
			} else if (pressable) {
				bg.setColors(new int[]{BTN_TOP, BTN_BOTTOM});
				bg.setStroke(dp(1), BTN_EDGE);
			} else {
				bg.setColor(Color.argb(60, 255, 255, 255));
			}
			row.setBackground(bg);
			if (controller && pressable && (c.role == R_PHASE_L || c.role == R_PHASE_R)) {
				final var g = glyph(c.role == R_PHASE_L ? "L" : "R");
				((LinearLayout.LayoutParams) g.getLayoutParams()).rightMargin = dp(6);
				row.addView(g);
			}
			final var t = label(14, current ? Color.rgb(30, 20, 0) : TEXT);
			t.setTypeface(Typeface.DEFAULT_BOLD);
			t.setText(c.label);
			row.addView(t);
			if (pressable && !current)
				row.setOnClickListener(v -> click(c.index));
			final var lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.leftMargin = lp.rightMargin = dp(3);
			row.setLayoutParams(lp);
			return row;
		}

		private void addLegend(String which, String what) {
			final var g = glyph(which);
			((LinearLayout.LayoutParams) g.getLayoutParams()).leftMargin = dp(10);
			legend.addView(g);
			final var t = label(12, SUBTLE);
			t.setText(what);
			t.setPadding(dp(5), 0, 0, 0);
			legend.addView(t);
		}
	}

	/** Lays children out left to right, wrapping onto new lines; centres each line. */
	private static final class FlowLayout extends ViewGroup {
		private final int gap;

		FlowLayout(Context context, int gap) {
			super(context);
			this.gap = gap;
		}

		@Override
		protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
			final int maxWidth = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
			int x = 0, y = 0, lineHeight = 0;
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
				lineHeight = Math.max(lineHeight, child.getMeasuredHeight());
			}
			setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), y + lineHeight + getPaddingTop() + getPaddingBottom());
		}

		@Override
		protected void onLayout(boolean changed, int l, int t, int r, int b) {
			final int maxWidth = r - l - getPaddingLeft() - getPaddingRight();
			int i = 0, y = getPaddingTop();
			while (i < getChildCount()) {
				// collect one line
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
				int x = getPaddingLeft() + (maxWidth - lineWidth) / 2;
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
}

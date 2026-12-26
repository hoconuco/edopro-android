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

import static io.github.edo9300.edopro.DualScreen.*;

/** Shared state and small view factories (labels, buttons, panels, glyphs) for the companion screen. */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
abstract class DsBase extends Presentation {
	final DualScreen ds;

	DsBase(DualScreen ds, Context outer, Display display) {
		super(outer, display);
		this.ds = ds;
	}

	/* ---- implemented by the layers above (one file per part of the screen) ---- */
	abstract void showToast(String text);
	abstract void buildKeyboard(FrameLayout frame);
	abstract void kbCommand(String c);
	abstract List<View> candidates();
	abstract View nearest(Rect to);
	abstract void updateRing();

	/** The text line under a card choice: only for a card you tapped in the list that is open now. */
	void refreshCardsDetail() {
		if (cardsDetail == null)
			return;
		boolean inList = false;
		for (CardEntry c : ds.cardList)
			if (c.code != 0 && c.code == ds.cardCode)
				inList = true;
		final boolean on = cardsDetailOn && inList && !ds.cardName.isEmpty();
		cardsDetail.setText(on ? ds.cardName + " \u2014 " + ds.cardText : "");
		cardsDetail.setVisibility(on ? View.VISIBLE : View.GONE);
	}
	abstract void buildStatus(LinearLayout root);
	abstract void buildDeckHeader(LinearLayout root);
	abstract void buildThemes();
	abstract void buildActions(LinearLayout root);
	abstract void buildDeckPanel(LinearLayout root);
	abstract void openViewerFor(int code);
	abstract void bindChoice(List<Control> asks);
	abstract void buildSettings();
	abstract void bindTabs();
	abstract void bindControls();
	abstract void bindDuel(boolean duel, boolean choosing, boolean asking, List<Control> phases, List<Control> actions, List<Control> asks, List<Control> duelExtras);
	abstract void bindDeck(boolean building, List<Control> tools);
	abstract void fillImages(ViewGroup group);
	abstract void onPick(Item it);
	abstract void bindMenu(List<Control> menu);
	abstract void bindLegend();

	// card
	ImageView image;
	TextView name, details, materials, text, placeholder;
	LinearLayout cardTextColumn; // materials and effect text, scrolled together
	ScrollView textScroll;
	View cardView;
	// lists
	ListView list, picker;
	LineAdapter lineAdapter;
	ItemAdapter itemAdapter;
	// menu
	ScrollView homeView, themesView, settingsView;
	LinearLayout settingsList;
	String settingsBuilt = null;
	int settingsOpenCombo = -1;
	LinearLayout homeGrid;
	LinearLayout themesList;
	// duel
	LinearLayout status, actionsPanel, phaseRow, toolsRow, pilesRow;
	boolean wasChoosing = false;
	FrameLayout contentFrame;
	String lastPhase = "";
	String lastChoiceKey = "";
	FlowLayout actionsFlow;
	TextView statusSelf, statusOpp, statusTurn;
	// deck editor
	LinearLayout deckHeader, deckPanel, confirmRow;
	TextView deckName, deckStats, deckDirty, cardCount, cardWhere, confirmText;
	FlowLayout filterFlow, deckFlow;
	// chrome
	LinearLayout legend;
	final TextView[] tabs = new TextView[3];
	TextView flashView;
	FrameLayout viewer;
	ImageView viewerImage;
	TextView viewerName, viewerDetails, viewerText;
	ScrollView viewerScroll;
	int viewerWanted = 0; // card asked for with a long press, shown when its data arrives
	String lastKey = null;
	int pendingDeck = -1; // deck the user tapped while having unsaved changes
	boolean pendingExit = false; // Back pressed in the deck editor with unsaved changes
	TextView toast;
	// card lists (searches, materials, Extra Deck, piles)
	LinearLayout cardsPanel;
	TextView cardsTitle, cardsDetail, debugLine;
	String bindError = "";
	ViewGroup cardsFlow;
	ScrollView choiceCardsScroll, choiceTextScroll;
	TextView choiceText, choiceSub;
	LinearLayout choiceOptions;
	boolean choiceActive = false;
	boolean cardsDetailOn = false;
	LinearLayout cardsButtons;
	final List<View> cardAnswers = new ArrayList<>(); // Cancel, OK... under the open list
	int shownFieldPick = -1;
	int pickedCard = -1; // card of the open list whose actions are showing
	View chatBar;
	boolean pilesOpponent = false;
	// controller navigation of this screen
	boolean navOn = false;
	View navRing, navFocus;
	FrameLayout navFrame;
	final Rect navLast = new Rect();
	final Rect navReturn = new Rect(); // where the focus was before a question took the screen
	boolean navRestore = false;
	long lastTabStep = 0;

	/* ---- on-screen keyboard (replaces Android's popup while this screen is up) ---- */

	FrameLayout kb;
	TextView kbText;
	KeyHive kbKeys;
	final StringBuilder kbValue = new StringBuilder();
	int kbCursor = 0;
	boolean kbShift = false, kbCaps = false, kbNumber = false, kbSymbols = false, kbPassword = false, kbAccepting = false;
	String kbOriginal = "";

	long kbToggleAt = 0, kbShiftAt = 0;
	boolean deckMoreOpen = false;
	int pickerKind = 0; // 0 none, 1 decks, 2 banlists (opened from the deck header)
	ScrollView gridScroll;
	LinearLayout gridBox;
	LinearLayout deckChips, findSection, toolsSection, cardActions;

	/* ---- small view factories ---- */

	int dp(float v) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
	}

	TextView label(float sp, int color) {
		final var tv = new TextView(getContext());
		tv.setTypeface(uiRegular());
		tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
		tv.setTextColor(color);
		return tv;
	}

	TextView heading(String s) {
		final var t = label(12, ds.T.subtle);
		t.setTypeface(uiBold());
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
			t.setLetterSpacing(0.14f);
		t.setText(s.toUpperCase(Locale.ROOT));
		return t;
	}

	HudDrawable panelBg() {
		final var d = new HudDrawable();
		d.setColor(ds.T.panel);
		d.setCornerRadius(dp(5));
		d.setStroke(dp(1), ds.T.border);
		// a short bar in the theme's accent on the top edge
		d.setAccentBar(Color.argb(170, Color.red(ds.T.highlight), Color.green(ds.T.highlight), Color.blue(ds.T.highlight)));
		return d;
	}

	LinearLayout panel() {
		final var p = new LinearLayout(getContext());
		p.setOrientation(LinearLayout.VERTICAL);
		p.setBackground(panelBg());
		p.setPadding(dp(10), dp(8), dp(10), dp(10));
		return p;
	}

	Drawable buttonBg(boolean highlight) {
		final var normal = new HudDrawable();
		normal.setColor(ds.T.btnBottom);
		normal.setCornerRadius(dp(4));
		normal.setStroke(dp(highlight ? 2 : 1), highlight ? ds.T.highlight : ds.T.btnEdge);
		final var pressed = new HudDrawable();
		pressed.setColor(ds.T.btnPressed);
		pressed.setCornerRadius(dp(4));
		pressed.setStroke(dp(2), ds.T.highlight);
		final var states = new StateListDrawable();
		states.addState(new int[]{android.R.attr.state_pressed}, pressed);
		states.addState(new int[]{}, normal);
		return states;
	}

	LinearLayout.LayoutParams matchWrap(int topMargin) {
		final var lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.topMargin = topMargin;
		return lp;
	}

	/** A controller glyph, coloured like the Duo's face buttons. */
	TextView glyph(String which) {
		final var g = label(12, Color.WHITE);
		if (which.equals("\u271A")) { // the D-pad: drawn, not a character
			g.setBackground(new DpadDrawable());
			g.setContentDescription("D-pad");
			g.setLayoutParams(new LinearLayout.LayoutParams(dp(26), dp(26)));
			return g;
		}
		g.setTypeface(uiBold());
		g.setGravity(Gravity.CENTER);
		which = ds.boundName(which); // the button the player put this on
		g.setText(which);
		final var bg = new HudDrawable();
		int color = Color.rgb(90, 90, 110);
		final boolean nin = ds.nintendoLayout();
		// Nintendo: red A, yellow B, blue X, green Y. Xbox: green A, red B, blue X, yellow Y.
		switch (which) {
			// Xbox: green A, red B, blue X, yellow Y (the controller\'s own letter colours)
			case "A": color = nin ? Color.rgb(220, 38, 38) : Color.rgb(84, 184, 72); break;
			case "B": color = nin ? Color.rgb(234, 179, 8) : Color.rgb(226, 64, 58); break;
			case "X": color = nin ? Color.rgb(37, 99, 235) : Color.rgb(44, 123, 213); break;
			case "Y": color = nin ? Color.rgb(22, 163, 74) : Color.rgb(242, 193, 31); break;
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
	View button(String text, float sp, boolean compact, boolean highlight, boolean enabled, String hint, Runnable onTap) {
		final var row = new LinearLayout(getContext());
		row.setOrientation(LinearLayout.HORIZONTAL);
		row.setGravity(Gravity.CENTER);
		row.setBackground(buttonBg(highlight));
		row.setPadding(dp(compact ? 12 : 18), dp(compact ? 8 : 12), dp(compact ? 12 : 18), dp(compact ? 8 : 12));
		row.setMinimumWidth(dp(compact ? 56 : 96));
		if (hint != null && ds.controller) {
			final var g = glyph(hint);
			((LinearLayout.LayoutParams) g.getLayoutParams()).rightMargin = dp(8);
			row.addView(g);
		}
		// one line, always: if the label is too long for the button it gets a little smaller instead
		final var t = new FitText(getContext());
		t.setTypeface(uiBold());
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
		t.setTextColor(ds.T.btnText);
		t.setSingleLine(true);
		t.setText(withIcon(t, text, ds.T.btnText));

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

	/* ---- monochrome icons: a leading symbol in a label becomes a vector icon in the text colour ---- */
	private static final String[][] ICONS = {
			{"\uD83D\uDCC2", "open"}, {"\uD83D\uDCCB", "banlist"}, {"\u270E", "rename"}, {"\uD83D\uDCBE", "save"},
			{"\uD83D\uDD0D", "search"}, {"\u21BA", "reset"}, {"\u2699", "menu"}, {"\u26D3", "chain"},
			{"\u25A4", "category"}, {"\u2605", "star"}, {"\u2715", "close"}, {"\uFF0B", "plus"}, {"\uFF0D", "minus"},
			{"\u270A", "rock"}, {"\u270B", "paper"}, {"\u270C", "scissors"}, {"\uD83C\uDF10", "globe"},
			{"\u22EF", "more"}, {"\u2190", "back"},
	};

	private int iconRes(String name) {
		switch (name) {
			case "open": return R.drawable.ic_ds_open;
			case "banlist": return R.drawable.ic_ds_banlist;
			case "rename": return R.drawable.ic_ds_rename;
			case "save": return R.drawable.ic_ds_save;
			case "search": return R.drawable.ic_ds_search;
			case "reset": return R.drawable.ic_ds_reset;
			case "menu": return R.drawable.ic_ds_menu;
			case "chain": return R.drawable.ic_ds_chain;
			case "category": return R.drawable.ic_ds_category;
			case "star": return R.drawable.ic_ds_star;
			case "close": return R.drawable.ic_ds_close;
			case "plus": return R.drawable.ic_ds_plus;
			case "minus": return R.drawable.ic_ds_minus;
			case "rock": return R.drawable.ic_ds_rock;
			case "paper": return R.drawable.ic_ds_paper;
			case "scissors": return R.drawable.ic_ds_scissors;
			case "globe": return R.drawable.ic_ds_globe;
			case "more": return R.drawable.ic_ds_more;
			default: return R.drawable.ic_ds_back;
		}
	}

	/** Swaps a leading emoji/symbol for a tinted icon on the left of the text; returns the rest. */
	String withIcon(TextView t, String text, int color) {
		if (text == null)
			return "";
		for (String[] icon : ICONS) {
			if (!text.startsWith(icon[0]))
				continue;
			String rest = text.substring(icon[0].length());
			if (rest.startsWith("\uFE0F"))
				rest = rest.substring(1);
			try {
				final var d = getContext().getResources().getDrawable(iconRes(icon[1])).mutate();
				d.setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN);
				final int h = Math.round(t.getTextSize() * 1.1f);
				final int w = Math.round(h * d.getIntrinsicWidth() / (float) Math.max(1, d.getIntrinsicHeight()));
				d.setBounds(0, 0, w, h);
				t.setCompoundDrawables(d, null, null, null);
				t.setCompoundDrawablePadding(rest.trim().isEmpty() ? 0 : dp(6));
				return rest.trim();
			} catch (RuntimeException e) {
				return text; // keep the symbol if the icon can't be drawn
			}
		}
		return text;
	}

	/** A one-line label that shrinks its text (down to 70%) rather than wrap or grow its button. */
	static final class FitText extends TextView {
		private float base = -1;
		private boolean fitting = false;
		private final android.graphics.Paint probe = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

		FitText(Context c) {
			super(c);
		}

		@Override
		public void setTextSize(int unit, float size) {
			super.setTextSize(unit, size);
			if (!fitting)
				base = getTextSize();
		}

		@Override
		protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
			if (base > 0 && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
				final Drawable[] d = getCompoundDrawables();
				final int icon = d[0] != null ? d[0].getBounds().width() + getCompoundDrawablePadding() : 0;
				final float room = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight() - icon;
				final String text = getText().toString();
				probe.set(getPaint());
				float size = base;
				probe.setTextSize(size);
				while (room > 0 && size > base * 0.7f && probe.measureText(text) > room) {
					size -= base * 0.05f;
					probe.setTextSize(size);
				}
				if (Math.abs(size - getTextSize()) > 0.5f) {
					fitting = true;
					super.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
					fitting = false;
				}
			}
			super.onMeasure(widthMeasureSpec, heightMeasureSpec);
		}
	}

	/** A button that presses the matching button in the game. */
	View button(Control c, float sp, boolean compact) {
		return button(c, sp, compact, false);
	}

	/** {@code inList}: under a grid of cards, where A picks the card under the cursor and Y confirms. */
	View button(Control c, float sp, boolean compact, boolean inList) {
		String hint = null;
		final boolean question = c.group == G_PROMPT; // answers: A says yes, B says no
		final boolean action = c.group == G_ACTION;   // card actions: A the first, X the second
		switch (c.role) {
			case R_PRIMARY: hint = (question && !inList) || action ? "A" : "Y"; break;
			case R_SECONDARY: hint = question ? "B" : "X"; break;
			case R_PHASE_L: hint = "L"; break;
			case R_PHASE_R: hint = "R"; break;
			default: break;
		}
		final boolean highlight = c.role == R_PRIMARY || (c.has(F_TOGGLE) && c.has(F_PRESSED));
		return button(c.label, sp, compact, highlight, c.has(F_ENABLED), hint, () -> click(c.index));
	}

	void show(View v, boolean visible) {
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

	/** Search results or the deck itself as picture grids. */
	String gridKey = null;

	/* ---- list adapters ---- */

	final class LineAdapter extends BaseAdapter {
		List<String> lines = new ArrayList<>();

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
			final TextView v = convertView instanceof TextView ? (TextView) convertView : label(14, ds.T.text);
			v.setPadding(dp(4), dp(3), dp(4), dp(3));
			v.setText(getItem(position));
			return v;
		}
	}

	final class ItemAdapter extends BaseAdapter {
		List<Item> items = new ArrayList<>();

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
			final TextView v = convertView instanceof TextView ? (TextView) convertView : label(16, ds.T.text);
			final Item it = items.get(position);
			v.setPadding(dp(12), dp(10), dp(12), dp(10));
			v.setText(it.selected ? "\u2713  " + it.name : it.name);
			v.setTypeface(it.selected ? uiBold() : Typeface.DEFAULT);
			v.setTextColor(it.selected ? ds.T.highlight : ds.T.text);
			if (it.selected) {
				final var bg = new HudDrawable();
				bg.setCornerRadius(dp(3));
				bg.setColor(Color.argb(40, Color.red(ds.T.highlight), Color.green(ds.T.highlight), Color.blue(ds.T.highlight)));
				v.setBackground(bg);
			} else {
				v.setBackground(null);
			}
			return v;
		}
	}
}

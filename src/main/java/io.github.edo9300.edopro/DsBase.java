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
	TextView name, details, text, placeholder;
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
	FlowLayout homeFlow;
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
	TextView deckName, deckStats, deckDirty, cardCount, confirmText;
	FlowLayout cardFlow, filterFlow, deckFlow;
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
	View chatBar;
	boolean pilesOpponent = false;
	// controller navigation of this screen
	boolean navOn = false;
	View navRing, navFocus;
	FrameLayout navFrame;
	final Rect navLast = new Rect();
	long lastTabStep = 0;

	/* ---- on-screen keyboard (replaces Android's popup while this screen is up) ---- */

	FrameLayout kb;
	TextView kbText;
	LinearLayout kbRows;
	final StringBuilder kbValue = new StringBuilder();
	int kbCursor = 0;
	boolean kbShift = false, kbSymbols = false, kbPassword = false, kbAccepting = false;
	String kbOriginal = "";

	long kbToggleAt = 0;
	boolean deckMoreOpen = false;
	int pickerKind = 0; // 0 none, 1 decks, 2 banlists (opened from the deck header)
	ScrollView gridScroll;
	LinearLayout gridBox;
	LinearLayout deckChips, findSection, toolsSection;

	/* ---- small view factories ---- */

	int dp(float v) {
		return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
	}

	TextView label(float sp, int color) {
		final var tv = new TextView(getContext());
		tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
		tv.setTextColor(color);
		return tv;
	}

	TextView heading(String s) {
		final var t = label(12, ds.T.subtle);
		t.setTypeface(Typeface.DEFAULT_BOLD);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
			t.setLetterSpacing(0.14f);
		t.setText(s.toUpperCase(Locale.ROOT));
		return t;
	}

	GradientDrawable panelBg() {
		final var d = new GradientDrawable();
		d.setColor(ds.T.panel);
		d.setCornerRadius(dp(4));
		d.setStroke(dp(1), ds.T.border);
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
		final var normal = new GradientDrawable();
		normal.setColor(ds.T.btnBottom);
		normal.setCornerRadius(dp(4));
		normal.setStroke(dp(highlight ? 2 : 1), highlight ? ds.T.highlight : ds.T.btnEdge);
		final var pressed = new GradientDrawable();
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
		g.setTypeface(Typeface.DEFAULT_BOLD);
		g.setGravity(Gravity.CENTER);
		g.setText(which);
		final var bg = new GradientDrawable();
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
		final var t = label(sp, ds.T.btnText);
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
	View button(Control c, float sp, boolean compact) {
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
			v.setTypeface(it.selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
			v.setTextColor(it.selected ? ds.T.highlight : ds.T.text);
			if (it.selected) {
				final var bg = new GradientDrawable();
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

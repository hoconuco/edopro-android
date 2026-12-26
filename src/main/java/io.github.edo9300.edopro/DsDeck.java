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

/** Deck editor views: header chips, add/remove strip, search filters, result and deck grids. */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
abstract class DsDeck extends DsDuel {
	DsDeck(DualScreen ds, Context outer, Display display) {
		super(ds, outer, display);
	}


	/** B in the main menu's Settings: ds.tab was changed, show it. */
	void showTab() {
		pickerKind = 0;
		lastKey = null;
		bindControls();
	}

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

	void buildDeckHeader(LinearLayout root) {
		deckHeader = panel();
		deckHeader.setBackground(null); // the game screen already shows the deck's name and counts
		deckHeader.setPadding(0, 0, 0, 0);
		final var top = new LinearLayout(getContext());
		top.setOrientation(LinearLayout.HORIZONTAL);
		top.setGravity(Gravity.CENTER_VERTICAL);
		deckName = label(18, ds.T.text);
		deckName.setTypeface(uiBold());
		deckName.setSingleLine(true);
		deckName.setEllipsize(TextUtils.TruncateAt.END);
		top.addView(deckName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		deckDirty = label(12, ds.T.onHighlight);
		deckDirty.setTypeface(uiBold());
		deckDirty.setText("\u25CF UNSAVED");
		deckDirty.setPadding(dp(8), dp(3), dp(8), dp(3));
		final var badge = new HudDrawable();
		badge.setColor(ds.T.highlight);
		badge.setCornerRadius(dp(3));
		deckDirty.setBackground(badge);
		top.addView(deckDirty);
		deckHeader.addView(top);
		deckStats = label(13, ds.T.subtle);
		deckStats.setPadding(0, dp(3), 0, 0);
		deckHeader.addView(deckStats);
		deckChips = new LinearLayout(getContext());
		deckChips.setOrientation(LinearLayout.HORIZONTAL);
		deckHeader.addView(deckChips, matchWrap(0));
		confirmRow = new LinearLayout(getContext());
		confirmRow.setOrientation(LinearLayout.VERTICAL);
		confirmText = label(14, ds.T.highlight);
		confirmText.setTypeface(uiBold());
		confirmRow.addView(confirmText, matchWrap(dp(6)));
		deckHeader.addView(confirmRow);
		root.addView(deckHeader, matchWrap(0));
	}

	void buildDeckPanel(LinearLayout root) {
		deckPanel = panel();
		deckPanel.setPadding(dp(8), dp(6), dp(8), dp(6));
		// one strip: the card's name and where its copies are, then - copies + and Side
		final var strip = new LinearLayout(getContext());
		strip.setOrientation(LinearLayout.HORIZONTAL);
		strip.setGravity(Gravity.CENTER_VERTICAL);
		final var about = new LinearLayout(getContext());
		about.setOrientation(LinearLayout.VERTICAL);
		cardCount = label(17, ds.T.text);
		cardCount.setTypeface(uiBold());
		cardCount.setMaxLines(2);
		cardCount.setEllipsize(TextUtils.TruncateAt.END);
		about.addView(cardCount);
		cardWhere = label(12, ds.T.subtle);
		cardWhere.setSingleLine(true);
		about.addView(cardWhere);
		strip.addView(about, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		cardActions = new LinearLayout(getContext());
		cardActions.setOrientation(LinearLayout.HORIZONTAL);
		cardActions.setGravity(Gravity.CENTER_VERTICAL);
		cardActions.setPadding(dp(10), 0, 0, 0);
		strip.addView(cardActions);
		deckPanel.addView(strip);
		// Search tab: the filters get a row of their own
		findSection = new LinearLayout(getContext());
		findSection.setOrientation(LinearLayout.VERTICAL);
		filterFlow = new FlowLayout(getContext(), dp(6));
		filterFlow.align = -1;
		findSection.addView(filterFlow);
		deckPanel.addView(findSection, matchWrap(dp(6)));
		toolsSection = new LinearLayout(getContext());
		toolsSection.setOrientation(LinearLayout.VERTICAL);
		toolsSection.addView(heading("Deck"), matchWrap(dp(6)));
		deckFlow = new FlowLayout(getContext(), dp(6));
		toolsSection.addView(deckFlow, matchWrap(dp(6)));
		deckPanel.addView(toolsSection);
		root.addView(deckPanel, matchWrap(dp(6)));
	}

	void bindDeck(boolean building, List<Control> tools) {
		show(deckHeader, building && ds.deckInfo != null);
		// the picker takes the screen; the grids keep only the add/remove strip
		show(deckPanel, building && pickerKind == 0);
		if (!building)
			return;
		final boolean editing = ds.mode.equals("deck");
		// filters live with the results, the deck tools with the card view
		findSection.setVisibility(editing && ds.tab == 1 ? View.VISIBLE : View.GONE);
		toolsSection.setVisibility(ds.tab == 0 || !editing ? View.VISIBLE : View.GONE);
		bindDeckChips(editing);
		if (editing && ds.tab != 0)
			bindGrid();
		((View) deckName.getParent()).setVisibility(View.GONE);
		deckStats.setVisibility(View.GONE);
		if (ds.deckInfo != null) {
			deckName.setText(ds.deckInfo.name.isEmpty() ? "Untitled deck" : ds.deckInfo.name);
			deckDirty.setVisibility(ds.deckInfo.dirty ? View.VISIBLE : View.GONE);
			final var sb = new SpannableStringBuilder();
			stat(sb, "Main", ds.deckInfo.main, ds.deckInfo.main < 40 || ds.deckInfo.main > 60);
			sb.append(String.format(Locale.ROOT, " (%dM %dS %dT)", ds.deckInfo.monsters, ds.deckInfo.spells, ds.deckInfo.traps));
			sb.append("   ");
			stat(sb, "Extra", ds.deckInfo.extra, ds.deckInfo.extra > 15);
			sb.append("   ");
			stat(sb, "Side", ds.deckInfo.side, ds.deckInfo.side > 15);
			if (!ds.deckInfo.banlist.isEmpty())
				sb.append("   \u2022 ").append(ds.deckInfo.banlist);
			deckStats.setText(sb);
		}
		// Switching decks with unsaved edits silently drops them in the game: ask first
		confirmRow.removeAllViews();
		if (pendingExit) {
			confirmText.setText("This deck has unsaved changes. Save before exiting?");
			confirmRow.addView(confirmText, matchWrap(dp(6)));
			final var buttons = new FlowLayout(getContext(), dp(8));
			Control save = null, exit = null;
			for (Control c : tools) {
				if (c.role == R_SAVE) save = c;
				if (c.role == R_EXIT) exit = c;
			}
			final Control fs = save, fe = exit;
			buttons.addView(button("Save and exit", 14, true, true, fs != null && fe != null, null, () -> {
				// queued in order: the save finishes before the editor closes
				click(fs.index);
				click(fe.index);
				cancelConfirm();
			}));
			buttons.addView(button("Exit without saving", 14, true, false, fe != null, null, () -> {
				click(fe.index);
				cancelConfirm();
			}));
			buttons.addView(button("Cancel", 14, true, false, true, null, this::cancelConfirm));
			confirmRow.addView(buttons, matchWrap(dp(6)));
		} else if (pendingDeck >= 0) {
			confirmText.setText("This deck has unsaved changes. Save before switching decks?");
			confirmRow.addView(confirmText, matchWrap(dp(6)));
			final var buttons = new FlowLayout(getContext(), dp(8));
			buttons.addView(button("Save and switch", 14, true, true, true, null, () -> {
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
			buttons.addView(button("Switch without saving", 14, true, false, true, null, () -> {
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
		cardActions.removeAllViews();
		cardWhere.setVisibility(View.GONE);
		if (ds.cardState != null && ds.mode.equals("deck")) {
			final var cs = ds.cardState;
			final int copies = cs.inMain + cs.inExtra + cs.inSide;
			cardCount.setText(ds.cardName);
			final var where = new ArrayList<String>();
			if (cs.inMain > 0)
				where.add("Main " + cs.inMain);
			if (cs.inExtra > 0)
				where.add("Extra " + cs.inExtra);
			if (cs.inSide > 0)
				where.add("Side " + cs.inSide);
			cardWhere.setText(cs.limit == 0 ? "Forbidden" : where.isEmpty() ? "Not in this deck" : TextUtils.join("  \u2022  ", where));
			cardWhere.setTextColor(cs.limit == 0 ? ds.T.lpOpp : ds.T.subtle);
			cardWhere.setVisibility(View.VISIBLE);
			// the count sits between the two buttons that change it
			final View less = button("\uFF0D", 18, true, false, copies > 0, null,
					() -> callNative(() -> EpNativeActivity.dualScreenDeckCard(2, 0)));
			less.setContentDescription("Remove");
			cardActions.addView(less);
			final var n = label(18, cs.limit == 0 ? ds.T.lpOpp : ds.T.highlight);
			n.setTypeface(uiBold());
			n.setGravity(Gravity.CENTER);
			n.setMinWidth(dp(50));
			n.setText(copies + "/" + cs.limit);
			cardActions.addView(n);
			final View more = button("\uFF0B", 18, true, true, cs.canAdd, null,
					() -> callNative(() -> EpNativeActivity.dualScreenDeckCard(0, 0)));
			more.setContentDescription("Add");
			cardActions.addView(more);
			final View side = button("\uFF0B Side", 15, true, false, cs.canAdd, null,
					() -> callNative(() -> EpNativeActivity.dualScreenDeckCard(1, 0)));
			final var sideLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
			sideLp.leftMargin = dp(12);
			cardActions.addView(side, sideLp);
		} else {
			cardCount.setText(ds.mode.equals("side") ? "Select cards on the top screen to move them to or from the Side Deck" : "");
		}
		cardCount.setTextColor(ds.T.text);
		cardCount.setVisibility(cardCount.getText().length() == 0 ? View.GONE : View.VISIBLE);

		/* quick type filters + search */
		filterFlow.removeAllViews();
		if (ds.mode.equals("deck")) {
			// one "Category" button instead of a row of types; the list skips "(All)"
			String cat = null;
			for (Item it : ds.cardTypes)
				if (it.selected && it.index > 0)
					cat = it.name;
			filterFlow.addView(button("\u25A4 " + (cat == null ? "Category" : cat) + " \u25BE", 15, true, cat != null, true, null, () -> {
				pickerKind = pickerKind == 3 ? 0 : 3;
				lastKey = null;
				bindControls();
			}));
			// finer filters for that category, each one a list to pick from
			addFilterChip("Kind", ds.subTypes, 4);
			addFilterChip("Attribute", ds.attributes, 6);
			addFilterChip("Type", ds.races, 5);
			if (ds.starValue != null && !ds.races.isEmpty()) {
				final boolean set = !ds.starValue.isEmpty();
				filterFlow.addView(button("\u2605 " + (set ? ds.starValue : "Level") + " \u25BE", 15, true, set, true, null, () -> {
					pickerKind = pickerKind == 7 ? 0 : 7;
					lastKey = null;
					bindControls();
				}));
			}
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
					final boolean hl = c.role == R_SAVE && ds.deckInfo != null && ds.deckInfo.dirty;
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
						tintLabel(b, ds.T.lpOpp);
					deckFlow.addView(b);
				}
			}
		}
		if (exit != null) {
			final Control ex = exit;
			deckFlow.addView(button("\u2190 " + ex.label, 13, true, false, ex.has(F_ENABLED), null, () -> {
				if (ds.deckInfo != null && ds.deckInfo.dirty)
					confirmExit(); // the game would drop unsaved edits without asking
				else
					click(ex.index);
			}));
		}
		filterFlow.setVisibility(filterFlow.getChildCount() == 0 ? View.GONE : View.VISIBLE);
	}

	void tintLabel(View button, int color) {
		if (button instanceof ViewGroup) {
			final ViewGroup g = (ViewGroup) button;
			final View last = g.getChildAt(g.getChildCount() - 1);
			if (last instanceof TextView)
				((TextView) last).setTextColor(color);
		}
	}

	View chip(String text, boolean on, Runnable onTap) {
		final var t = label(13, on ? ds.T.onHighlight : ds.T.text);
		t.setTypeface(uiBold());
		t.setText(withIcon(t, text, on ? ds.T.onHighlight : ds.T.text));
		t.setSingleLine(true);
		t.setEllipsize(TextUtils.TruncateAt.END);
		t.setPadding(dp(10), dp(5), dp(10), dp(5));
		final var bg = new HudDrawable();
		bg.setCornerRadius(dp(4));
		if (on)
			bg.setColor(ds.T.highlight);
		bg.setStroke(dp(1), on ? ds.T.highlight : ds.T.btnEdge);
		t.setBackground(bg);
		t.setOnClickListener(v -> onTap.run());
		final var lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.rightMargin = dp(6);
		t.setLayoutParams(lp);
		return t;
	}

	/** Header shortcuts: switch deck, banlist, and the name used by Save as / Rename. */
	void bindDeckChips(boolean editing) {
		deckChips.removeAllViews();
		if (!editing || ds.deckInfo == null) {
			deckChips.setVisibility(View.GONE);
			return;
		}
		deckChips.setVisibility(View.VISIBLE);
		deckChips.addView(chip("\uD83D\uDCC2 Open \u25BE", pickerKind == 1, () -> {
			pickerKind = pickerKind == 1 ? 0 : 1;
			lastKey = null;
			bindControls();
		}));
		deckChips.addView(chip("\uD83D\uDCCB " + (ds.deckInfo.banlist.isEmpty() ? "Banlist" : ds.deckInfo.banlist) + " \u25BE", pickerKind == 2, () -> {
			pickerKind = pickerKind == 2 ? 0 : 2;
			lastKey = null;
			bindControls();
		}));
		deckChips.addView(chip("\u270E " + (ds.deckInfo.editName.isEmpty() ? "Deck name" : ds.deckInfo.editName), false,
				() -> callNative(EpNativeActivity::dualScreenEditDeckName)));
		if (ds.deckInfo.dirty) {
			final var badge = label(12, ds.T.onHighlight);
			badge.setTypeface(uiBold());
			badge.setText("\u25CF UNSAVED");
			badge.setPadding(dp(8), dp(5), dp(8), dp(5));
			final var bb = new HudDrawable();
			bb.setColor(ds.T.highlight);
			bb.setCornerRadius(dp(3));
			badge.setBackground(bb);
			deckChips.addView(badge);
		}
	}

	/** A card picture tile with an optional count badge. */
	View tile(int code, String caption, int count, boolean selected, Runnable onTap, Runnable onHold) {
		final int w = dp(80), h = dp(116);
		final var tile = new LinearLayout(getContext());
		tile.setOrientation(LinearLayout.VERTICAL);
		tile.setGravity(Gravity.CENTER_HORIZONTAL);
		tile.setTag(code);
		final var frame = new FrameLayout(getContext());
		final var bg = new HudDrawable();
		bg.setCornerRadius(dp(2));
		bg.setColor(Color.argb(80, 0, 0, 0));
		bg.setStroke(dp(selected ? 3 : 1), selected ? ds.T.highlight : ds.T.border);
		frame.setBackground(bg);
		frame.setPadding(dp(3), dp(3), dp(3), dp(3));
		final var iv = new ImageView(getContext());
		iv.setTag("img");
		iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
		final Bitmap b = ds.thumb(code);
		if (b != null)
			iv.setImageBitmap(b);
		frame.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		final var loading = label(18, ds.T.subtle);
		loading.setTag("ph");
		loading.setText("\u2026");
		loading.setGravity(Gravity.CENTER);
		loading.setVisibility(b == null ? View.VISIBLE : View.GONE);
		frame.addView(loading, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		if (count > 1) {
			final var badge = label(12, ds.T.onHighlight);
			badge.setTypeface(uiBold());
			badge.setText("\u00D7" + count);
			badge.setPadding(dp(5), dp(1), dp(5), dp(1));
			final var bb = new HudDrawable();
			bb.setCornerRadius(dp(3));
			bb.setColor(ds.T.highlight);
			badge.setBackground(bb);
			frame.addView(badge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END));
		}
		tile.addView(frame, new LinearLayout.LayoutParams(w, h));
		if (caption != null) {
			final var cap = label(11, ds.T.subtle);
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
	void fillImages(ViewGroup group) {
		for (int i = 0; i < group.getChildCount(); i++) {
			final View v = group.getChildAt(i);
			if (v.getTag() instanceof Integer) {
				final ImageView iv = v.findViewWithTag("img");
				if (iv != null && iv.getDrawable() == null) {
					final Bitmap b = ds.thumbs.get((Integer) v.getTag());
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
	void fullView(int code) {
		callNative(() -> EpNativeActivity.dualScreenDeckCard(3, code));
		openViewerFor(code);
	}

	void bindGrid() {
		final int shown = ds.cardState != null ? ds.cardState.code : 0;
		final var gk = new StringBuilder().append(ds.tab).append('|').append(shown).append('|').append(ds.resultCount);
		if (ds.tab == 1)
			for (Integer r : ds.results)
				gk.append(',').append(r);
		else
			for (int[] dc : ds.deckCards)
				gk.append(',').append(dc[0]).append(':').append(dc[1]);
		if (gk.toString().equals(gridKey) && gridBox.getChildCount() > 0)
			return; // same cards: keep the tiles (and their pictures and scroll position)
		gridKey = gk.toString();
		gridBox.removeAllViews();
		if (ds.tab == 1) {
			gridBox.addView(heading(ds.resultCount > ds.results.size()
					? "Results: " + ds.resultCount + " (showing the first " + ds.results.size() + ")"
					: "Results: " + ds.resultCount));
			final var flow = new FlowLayout(getContext(), dp(8));
			for (Integer code : ds.results) {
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
			for (int[] dc : ds.deckCards) {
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
	String saveLabel(List<Control> tools) {
		for (Control c : tools)
			if (c.role == R_SAVE)
				return c.label;
		return "";
	}

	void stat(SpannableStringBuilder sb, String what, int n, boolean bad) {
		sb.append(what).append(' ');
		final int s = sb.length();
		sb.append(String.valueOf(n));
		sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), 0);
		sb.setSpan(new ForegroundColorSpan(bad ? ds.T.lpOpp : ds.T.text), s, sb.length(), 0);
	}

	void onPick(Item it) {
		if (it == null || it.selected)
			return;
		final int kind = pickerKind;
		pickerKind = 0;
		lastKey = null;
		if (kind == 1) {
			if (ds.deckInfo != null && ds.deckInfo.dirty) {
				pendingDeck = it.index;
				lastKey = null;
				bindControls();
				return;
			}
			callNative(() -> EpNativeActivity.dualScreenCombo(0, it.index));
		} else if (kind == 3) {
			callNative(() -> EpNativeActivity.dualScreenCombo(2, it.index));
		} else if (kind >= 4 && kind <= 7) {
			// 4 kind, 5 monster type, 6 attribute -> the game's lists; 7 level/rank number
			final int which = kind == 4 ? 3 : kind == 5 ? 4 : kind == 6 ? 5 : 6;
			callNative(() -> EpNativeActivity.dualScreenCombo(which, it.index));
		} else {
			callNative(() -> EpNativeActivity.dualScreenCombo(1, it.index));
		}
		bindControls();
	}

	/** One filter button: shows the chosen value, opens its list. Hidden if the category has none. */
	void addFilterChip(String name, List<Item> items, int kind) {
		if (items.size() < 2)
			return;
		String chosen = null;
		for (Item it : items)
			if (it.selected && it.index > 0)
				chosen = it.name;
		filterFlow.addView(button((chosen == null ? name : chosen) + " \u25BE", 15, true, chosen != null, true, null, () -> {
			pickerKind = pickerKind == kind ? 0 : kind;
			lastKey = null;
			bindControls();
		}));
	}
}

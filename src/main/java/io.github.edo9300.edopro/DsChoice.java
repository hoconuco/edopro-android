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

/** The question screen: whatever the game asks (card picks, yes/no, options) fills the main area. */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
abstract class DsChoice extends DsNav {
	DsChoice(DualScreen ds, Context outer, Display display) {
		super(ds, outer, display);
	}


	String locationName(CardEntry c) {
		final String where;
		switch (c.location & 0xff) {
			case 0x01: where = "Deck"; break;
			case 0x02: where = "Hand"; break;
			case 0x04: where = "Monster"; break;
			case 0x08: where = "Spell/Trap"; break;
			case 0x10: where = "GY"; break;
			case 0x20: where = "Banished"; break;
			case 0x40: where = "Extra Deck"; break;
			case 0x80: where = "Material"; break;
			default: where = ""; break;
		}
		return c.controller == 1 ? "Opp. " + where : where;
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
					final Bitmap b = ds.thumbs.get(c.code);
					if (b != null)
						iv.setImageBitmap(b);
				}
			}
		}
	}

	/** Card choices as a grid of pictures, e.g. Synchro/Xyz/Fusion/Link targets, searches, materials. */
	void bindChoice(List<Control> asks) {
		cardsFlow.removeAllViews();
		cardsButtons.removeAllViews();
		choiceOptions.removeAllViews();
		final boolean hasCards = !ds.cardList.isEmpty();
		choiceActive = hasCards || !ds.prompts.isEmpty() || !asks.isEmpty() || ds.fieldCancel || ds.zones != null;
		final boolean viewing = ds.cardListKind.equals("view"); // a pile to look at: no answers, B or Back closes it
		if (!hasCards)
			cardsDetailOn = false;
		refreshCardsDetail();
		if (!choiceActive) {
			pickedCard = shownFieldPick = -1;
			ds.pickOpen = false;
			if (wasChoosing) {
				navFocus = null;
				navRestore = true; // back to what was selected before, once laid out again
			}
			wasChoosing = false;
			lastChoiceKey = "";
			return;
		}
		// animate only when a new question arrives, not on every refresh of the same one
		final var keyB = new StringBuilder(ds.cardListKind).append('|').append(ds.cardListTitle);
		for (String p : ds.prompts)
			keyB.append('|').append(p);
		for (Control c : asks)
			keyB.append('|').append(c.label);
		for (CardEntry c : ds.cardList)
			keyB.append('|').append(c.code);
		if (ds.sorting)
			keyB.append("|sort");
		if (ds.zones != null)
			keyB.append("|Z").append(ds.zones[0]);
		final String choiceKey = keyB.toString();
		final boolean fresh = !choiceKey.equals(lastChoiceKey);
		final boolean entering = !wasChoosing;
		lastChoiceKey = choiceKey;
		if (fresh) {
			cardsDetailOn = false; // the previous question's card text doesn't belong here
			pickedCard = -1;
		}
		// a card clicked on the game screen is picked here too, and let go of when it is there
		if (ds.fieldPick != shownFieldPick) {
			shownFieldPick = ds.fieldPick;
			pickedCard = ds.fieldPick;
			cardsDetailOn = ds.fieldPick >= 0;
		}
		if (entering && !navRestore) // (still set: one question right after another)
			navReturn.set(usable(navFocus) ? rectOf(navFocus) : navLast);
		refreshCardsDetail();
		navRestore = false;
		wasChoosing = true;
		if (entering)
			Fx.rise(cardsPanel);
		final var promptLines = new ArrayList<String>();
		for (String p : ds.prompts)
			if (!p.trim().isEmpty())
				promptLines.add(p.trim());
		final String question = TextUtils.join("\n", promptLines);
		// answer buttons: the game's own, plus "Don't activate" for optional effects on the field
		final List<View> answers = new ArrayList<>();
		for (Control c : asks)
			answers.add(button(c, 17, false, hasCards));
		if (ds.fieldCancel)
			answers.add(button("\u2715 Don't activate", 17, false, false, true, null,
					() -> callNative(() -> EpNativeActivity.dualScreenPickCard(-1, false))));
		cardAnswers.clear();
		if (hasCards)
			cardAnswers.addAll(answers);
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
				final int tall = dp(answers.size() == 1 ? 64 : 110); // a lone OK or Cancel needs no giant target
				v.setMinimumHeight(tall);
				final var lp = new LinearLayout.LayoutParams(0, tall, 1f);
				if (bigLine.getChildCount() > 0)
					lp.leftMargin = dp(12);
				bigLine.addView(v, lp);
			} else if (stacked) {
				v.setMinimumHeight(dp(52));
				choiceOptions.addView(v, matchWrap(dp(6)));
			} else {
				addCardsButton(v);
			}
		}
		cardsButtons.setVisibility(cardsButtons.getChildCount() > 0 ? View.VISIBLE : View.GONE);
		choiceCardsScroll.setVisibility(hasCards ? View.VISIBLE : View.GONE);
		choiceTextScroll.setVisibility(hasCards ? View.GONE : View.VISIBLE);
		if (!hasCards) {
			cardsTitle.setVisibility(View.GONE);
			choiceSub.setVisibility(View.GONE);
			choiceText.setText(question.isEmpty() ? "Choose an option" : question);
			choiceText.setTextSize(TypedValue.COMPLEX_UNIT_SP, question.length() > 140 ? 18 : 23);
			if (ds.zones != null)
				choiceOptions.addView(zoneGrid(ds.zones[0], ds.zones[1]), 0, matchWrap(dp(16)));
			if (fresh) {
				Fx.shine(choiceText);
				if (!answers.isEmpty())
					navFocus = answers.get(0);
			}
			return;
		}
		int selected = 0, ordered = 0;
		for (CardEntry c : ds.cardList) {
			if (c.selected)
				selected++;
			if (c.order > 0)
				ordered++;
		}
		final boolean picking = ds.cardListKind.equals("select") || ds.cardListKind.equals("field");
		String title = !ds.cardListTitle.trim().isEmpty() ? ds.cardListTitle.trim() : !question.isEmpty() ? question
				: picking ? "Choose a card" : "Cards";
		if (ds.sorting)
			title += "  \u2022  " + ordered + " of " + ds.cardList.size() + " ordered";
		else if (selected > 0)
			title += "  \u2022  " + selected + " selected";
		cardsTitle.setText(title);
		cardsTitle.setVisibility(View.VISIBLE);
		boolean anyOps = false;
		for (CardEntry c : ds.cardList)
			anyOps |= c.ops != 0;
		// each card brings its own action: pick one, then use it
		final boolean choosingEffect = anyOps && !viewing;
		choiceSub.setText(choosingEffect ? "Select a card to activate its effect \u2022 Hold for details" : anyOps ? "Flashing cards can be used now \u2022 Hold a card for details" : ds.cardListKind.equals("field") ? "Select a card on the field \u2022 Hold a card for details"
				: picking ? "Select a card \u2022 Hold for details" : "Hold a card for details");
		choiceSub.setVisibility(View.VISIBLE);
		View first = null, firstUsable = null;
		for (CardEntry c : ds.cardList) {
			final var tile = new LinearLayout(getContext());
			tile.setOrientation(LinearLayout.VERTICAL);
			tile.setGravity(Gravity.CENTER_HORIZONTAL);
			tile.setTag(c);
			final var frame = new AspectFrame(getContext());
			final var bg = new HudDrawable();
			bg.setCornerRadius(dp(2));
			bg.setColor(c.code == 0 ? ds.T.btnBottom : Color.argb(80, 0, 0, 0));
			final boolean marked = c.selected || (ds.sorting && c.order > 0);
			bg.setStroke(dp(marked ? 3 : 1), marked ? ds.T.highlight : ds.T.border);
			frame.setBackground(bg);
			frame.setPadding(dp(2), dp(2), dp(2), dp(2));
			final var iv = new ImageView(getContext());
			iv.setTag("img");
			iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
			final Bitmap b = ds.thumb(c.code);
			if (b != null)
				iv.setImageBitmap(b);
			frame.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			final boolean numbered = ds.sorting && c.order > 0;
			if (c.selected || numbered) {
				// ordering: the card's number in gold; otherwise a tick
				final var tick = label(numbered ? 16 : 14, ds.T.onHighlight);
				tick.setTypeface(uiBold());
				tick.setText(numbered ? String.valueOf(c.order) : "\u2713");
				tick.setGravity(Gravity.CENTER);
				final var tb = new HudDrawable();
				tb.setShape(GradientDrawable.OVAL);
				tb.setColor(ds.T.highlight);
				tb.setStroke(dp(2), Color.argb(200, 0, 0, 0));
				tick.setBackground(tb);
				final int size = dp(numbered ? 30 : 22);
				frame.addView(tick, new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.END));
				if (numbered && c.order == ordered)
					Fx.pulse(tick); // the number just given pops
			}
			if (viewing && c.ops != 0) {
				final var flash = new View(getContext());
				final var fb = new HudDrawable();
				fb.setCornerRadius(dp(2));
				fb.setStroke(dp(4), ds.flashColor());
				flash.setBackground(fb);
				frame.addView(flash, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
				Fx.blink(flash);
			}
			tile.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			final var cap = label(11, viewing && c.ops != 0 ? ds.flashColor() : ds.T.subtle);
			cap.setText(locationName(c));
			cap.setGravity(Gravity.CENTER);
			cap.setSingleLine(true);
			tile.addView(cap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
			tile.setClickable(true);
			Fx.pressable(tile);
			tile.setOnClickListener(v -> {
				cardsDetailOn = true;
				callNative(() -> EpNativeActivity.dualScreenPickCard(c.index, !picking || c.ops != 0));
				if (viewing || c.ops != 0)
					pickCard(c.ops != 0 ? c.index : -1);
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
			if (first == null)
				first = tile;
			if (firstUsable == null && c.ops != 0)
				firstUsable = tile;
		}
		if (fresh) {
			// the controller starts on the first card, or the first one that can do something
			navFocus = firstUsable != null ? firstUsable : first;
			if (firstUsable != null) {
				final View goal = firstUsable;
				choiceCardsScroll.post(() -> choiceCardsScroll.post(() -> goal.requestRectangleOnScreen(
						new Rect(0, 0, goal.getWidth(), goal.getHeight()), false)));
			}
		}
		if (viewing || choosingEffect)
			bindPicked(false);
		// the grid sizes its tiles from the visible height, known once laid out
		choiceCardsScroll.post(cardsFlow::requestLayout);
	}

	/** Shows what can be done with a card of the open list (-1: nothing picked). */
	void pickCard(int index) {
		pickedCard = index;
		bindPicked(true);
	}

	/** B: back from a card's actions to the list. */
	void dropPick() {
		final int index = pickedCard;
		pickCard(-1);
		if (ds.cardListKind.equals("field"))
			callNative(() -> EpNativeActivity.dualScreenPickCard(-2, true)); // on the game screen too
		for (int i = 0; i < cardsFlow.getChildCount(); i++) {
			final View v = cardsFlow.getChildAt(i);
			if (v.getTag() instanceof CardEntry && ((CardEntry) v.getTag()).index == index)
				navFocus = v;
		}
		updateRing();
	}

	private void addCardsButton(View v) {
		final var lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
		if (cardsButtons.getChildCount() > 0)
			lp.leftMargin = dp(6);
		cardsButtons.addView(v, lp);
	}

	private void bindPicked(boolean moveFocus) {
		cardsButtons.removeAllViews();
		CardEntry card = null;
		for (CardEntry c : ds.cardList)
			if (c.index == pickedCard && c.ops != 0)
				card = c;
		if (card == null)
			pickedCard = -1;
		else {
			final int index = card.index;
			for (var op : ds.cardOps.entrySet()) {
				final int bit = op.getKey();
				if ((card.ops & bit) == 0)
					continue;
				final boolean lead = cardsButtons.getChildCount() == 0;
				final View b = button(op.getValue(), 17, false, true, true, lead ? "A" : null,
						() -> callNative(() -> EpNativeActivity.dualScreenCardOp(index, bit)));
				addCardsButton(b);
			}
			if (moveFocus && cardsButtons.getChildCount() > 0) {
				navFocus = cardsButtons.getChildAt(0);
				Fx.flipIn(navFocus, 0);
			}
		}
		if (pickedCard < 0)
			for (View v : cardAnswers)
				addCardsButton(v); // nothing picked: the question's own answers
		for (int i = 0; i < cardsFlow.getChildCount(); i++) {
			final View tile = cardsFlow.getChildAt(i);
			if (!(tile.getTag() instanceof CardEntry) || !(tile instanceof ViewGroup))
				continue;
			final CardEntry c = (CardEntry) tile.getTag();
			final var bg = ((ViewGroup) tile).getChildAt(0).getBackground();
			final boolean marked = c.selected || c.index == pickedCard;
			if (bg instanceof HudDrawable)
				((HudDrawable) bg).setStroke(dp(marked ? 3 : 1), marked ? ds.T.highlight : ds.T.border);
		}
		ds.pickOpen = pickedCard >= 0;
		bindLegend();
		cardsButtons.setVisibility(cardsButtons.getChildCount() > 0 ? View.VISIBLE : View.GONE);
		choiceCardsScroll.post(cardsFlow::requestLayout); // the row takes or gives back some height
	}

	/** The field as a small grid: the zones the game offers light up and can be tapped. */
	View zoneGrid(long selectable, long selected) {
		final var grid = new LinearLayout(getContext());
		grid.setOrientation(LinearLayout.VERTICAL);
		if ((selectable & 0xFFFF0000L) != 0) { // the opponent's side, as seen from across the table
			grid.addView(zoneRow(selectable, selected, new int[]{28, 27, 26, 25, 24}, "S"), matchWrap(0));
			grid.addView(zoneRow(selectable, selected, new int[]{20, 19, 18, 17, 16}, "M"), matchWrap(dp(4)));
		}
		// Extra Monster Zones sit between the two sides (the opponent's are the same two, mirrored)
		final var emz = new LinearLayout(getContext());
		emz.setOrientation(LinearLayout.HORIZONTAL);
		final int left = (selectable & (1L << 22)) != 0 && (selectable & (1L << 5)) == 0 ? 22 : 5;
		final int right = (selectable & (1L << 21)) != 0 && (selectable & (1L << 6)) == 0 ? 21 : 6;
		emz.addView(new View(getContext()), zoneLp());
		emz.addView(zoneCell(selectable, selected, left, "EMZ"), zoneLp());
		emz.addView(new View(getContext()), zoneLp());
		emz.addView(zoneCell(selectable, selected, right, "EMZ"), zoneLp());
		emz.addView(new View(getContext()), zoneLp());
		grid.addView(emz, matchWrap(dp(4)));
		grid.addView(zoneRow(selectable, selected, new int[]{0, 1, 2, 3, 4}, "M"), matchWrap(dp(4)));
		grid.addView(zoneRow(selectable, selected, new int[]{8, 9, 10, 11, 12}, "S"), matchWrap(dp(4)));
		// Field and Pendulum Zones only when offered
		final var extra = new LinearLayout(getContext());
		extra.setOrientation(LinearLayout.HORIZONTAL);
		final String[] names = {"Field", "Left PZ", "Right PZ"};
		for (int i = 0; i < 3; i++)
			if ((selectable & (1L << (13 + i))) != 0)
				extra.addView(zoneCell(selectable, selected, 13 + i, names[i]), zoneLp());
		if (extra.getChildCount() > 0)
			grid.addView(extra, matchWrap(dp(4)));
		return grid;
	}

	private LinearLayout.LayoutParams zoneLp() {
		final var lp = new LinearLayout.LayoutParams(0, dp(58), 1f);
		lp.leftMargin = dp(3);
		lp.rightMargin = dp(3);
		return lp;
	}

	private View zoneRow(long selectable, long selected, int[] bits, String kind) {
		final var row = new LinearLayout(getContext());
		row.setOrientation(LinearLayout.HORIZONTAL);
		for (int bit : bits)
			row.addView(zoneCell(selectable, selected, bit, kind + (bit % 8 + 1)), zoneLp());
		return row;
	}

	private View zoneCell(long selectable, long selected, int bit, String name) {
		final boolean can = (selectable & (1L << bit)) != 0, on = (selected & (1L << bit)) != 0;
		final var cell = label(13, on ? ds.T.onHighlight : can ? ds.T.btnText : ds.T.subtle);
		cell.setTypeface(uiBold());
		cell.setGravity(Gravity.CENTER);
		cell.setText(name);
		final var bg = new HudDrawable();
		bg.setCornerRadius(dp(3));
		if (on) {
			bg.setColor(ds.T.highlight);
		} else if (can) {
			bg.setColor(ds.T.btnBottom);
			bg.setStroke(dp(2), ds.T.highlight);
		} else {
			bg.setStroke(dp(1), ds.T.border);
		}
		cell.setBackground(bg);
		if (can) {
			cell.setClickable(true);
			cell.setOnClickListener(v -> callNative(() -> EpNativeActivity.dualScreenPickZone(bit)));
			Fx.pressable(cell);
		} else {
			cell.setAlpha(0.45f);
		}
		return cell;
	}
}

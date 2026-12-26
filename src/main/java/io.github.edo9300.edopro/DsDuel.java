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

/** Duel views: life points, phases, duel tools, card actions and the pile row. */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
abstract class DsDuel extends DsChoice {
	DsDuel(DualScreen ds, Context outer, Display display) {
		super(ds, outer, display);
	}


	/**
	 * The game's three chain buttons as one: each press moves to the next mode
	 * (Chain: OFF -> Always pause -> Chain: ON -> normal again).
	 */
	View chainToggle(List<Control> options) {
		int on = -1;
		for (int i = 0; i < options.size(); i++)
			if (options.get(i).has(F_PRESSED))
				on = i;
		final String label = on < 0 ? "\u26D3 Chain: Normal" : "\u26D3 " + options.get(on).label;
		final int current = on;
		// as wide as its longest setting, so the button keeps one size as it cycles
		final var paint = label(13, ds.T.text).getPaint();
		paint.setTypeface(uiBold());
		float widest = paint.measureText("\u26D3 Chain: Normal");
		for (Control c : options)
			widest = Math.max(widest, paint.measureText("\u26D3 " + c.label));
		final View b = button(label, 13, true, on >= 0, true, null, () -> {
			// pressing the active one releases it; the game keeps them exclusive
			final Control next = current < 0 ? options.get(0)
					: current < options.size() - 1 ? options.get(current + 1) : options.get(current);
			click(next.index);
		});
		b.setMinimumWidth(Math.round(widest) + dp(28));
		return b;
	}

	/** Mutually exclusive game toggles (chain options) drawn as one pill switch. */
	View segmented(List<Control> options) {
		final var row = new LinearLayout(getContext());
		row.setOrientation(LinearLayout.HORIZONTAL);
		final var bg = new HudDrawable();
		bg.setCornerRadius(dp(4));
		bg.setStroke(dp(1), ds.T.btnEdge);
		row.setBackground(bg);
		row.setPadding(dp(2), dp(2), dp(2), dp(2));
		for (Control c : options) {
			final boolean on = c.has(F_PRESSED);
			final var t = label(13, on ? ds.T.onHighlight : ds.T.text);
			t.setTypeface(uiBold());
			t.setText(c.label);
			t.setPadding(dp(10), dp(6), dp(10), dp(6));
			if (on) {
				final var ob = new HudDrawable();
				ob.setCornerRadius(dp(3));
				ob.setColor(ds.T.highlight);
				t.setBackground(ob);
			}
			if (c.has(F_ENABLED))
				t.setOnClickListener(v -> click(c.index));
			row.addView(t);
		}
		return row;
	}

	void buildStatus(LinearLayout root) {
		status = panel();
		status.setPadding(dp(14), dp(8), dp(14), dp(8));
		final var lpRow = new LinearLayout(getContext());
		lpRow.setOrientation(LinearLayout.HORIZONTAL);
		lpRow.setGravity(Gravity.CENTER_VERTICAL);
		statusSelf = label(15, ds.T.text);
		statusOpp = label(15, ds.T.text);
		statusOpp.setGravity(Gravity.END);
		statusTurn = label(12, ds.T.highlight);
		statusTurn.setTypeface(uiBold());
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

	void buildActions(LinearLayout root) {
		actionsPanel = panel();
		actionsFlow = new FlowLayout(getContext(), dp(8));
		actionsPanel.addView(actionsFlow, matchWrap(dp(6)));
		pilesRow = new LinearLayout(getContext());
		pilesRow.setOrientation(LinearLayout.HORIZONTAL);
		actionsPanel.addView(pilesRow, matchWrap(dp(2)));
		root.addView(actionsPanel, matchWrap(dp(6)));
	}

	void bindDuel(boolean duel, boolean choosing, boolean asking, List<Control> phases, List<Control> actions,
						  List<Control> asks, List<Control> duelExtras) {
		// Duel log / Chat get the whole screen (questions still show on top)
		final boolean fullList = duel && ds.tab != 0 && !choosing;
		show(status, duel && !fullList);
		if (duel) {
			statusSelf.setText(lpLine(ds.nameSelf.isEmpty() ? "You" : ds.nameSelf, ds.lpSelf, ds.T.lpSelf, false));
			statusOpp.setText(lpLine(ds.nameOpp.isEmpty() ? "Opponent" : ds.nameOpp, ds.lpOpp, ds.T.lpOpp, true));
			statusTurn.setText(ds.turn > 0 ? "TURN " + ds.turn : "DUEL");
			markTurn();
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
		// card actions: the first one on Confirm (A), the second on Second action (X)
		int nth = 0;
		for (Control c : actions) {
			if (!hasPrimary && c.has(F_ENABLED)) {
				if (nth == 0)
					c.role = R_PRIMARY;
				else if (nth == 1)
					c.role = R_SECONDARY;
				nth++;
			}
			actionsFlow.addView(button(c, 16, false));
		}
		actionsFlow.setVisibility(actions.isEmpty() ? View.GONE : View.VISIBLE);
		// Duel tools: one even row under the life points
		toolsRow.removeAllViews();
		final List<Control> chain = new ArrayList<>(), more = new ArrayList<>();
		for (Control c : duelExtras)
			(c.has(F_TOGGLE) ? chain : more).add(c);
		final List<View> tools = new ArrayList<>();
		if (!chain.isEmpty())
			tools.add(chainToggle(chain));
		for (Control c : more)
			tools.add(c.role == R_SHUFFLE ? shuffleButton(c) : button(c, 13, true));
		if (duel)
			tools.add(button("\u2699 Menu", 13, true, ds.panelShown, true, null,
					() -> callNative(EpNativeActivity::dualScreenTogglePanel)));
		for (View v : tools) {
			final var lp = v instanceof ImageView ? new LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.MATCH_PARENT)
					: new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
			if (toolsRow.getChildCount() > 0)
				lp.leftMargin = dp(5);
			toolsRow.addView(v, lp);
		}
		toolsRow.setVisibility(!tools.isEmpty() && !asking ? View.VISIBLE : View.GONE);
		pilesRow.removeAllViews();
		if (duel) {
			// whose cards, then which pile: each one opens straight away
			final var who = new LinearLayout(getContext());
			who.setOrientation(LinearLayout.VERTICAL);
			final var whoBg = new HudDrawable();
			whoBg.setCornerRadius(dp(4));
			whoBg.setStroke(dp(1), ds.T.btnEdge);
			who.setBackground(whoBg);
			who.setPadding(dp(2), dp(2), dp(2), dp(2));
			for (int i = 0; i < 2; i++) {
				final boolean opp = i == 1;
				final var t = label(13, pilesOpponent == opp ? ds.T.btnText : ds.T.subtle);
				t.setTypeface(uiBold());
				t.setText(opp ? "Opponent" : "You");
				t.setGravity(Gravity.CENTER);
				t.setPadding(dp(12), dp(5), dp(12), dp(5));
				if (pilesOpponent == opp) {
					final var on = new HudDrawable();
					on.setColor(ds.T.highlight);
					on.setCornerRadius(dp(3));
					t.setBackground(on);
					t.setTextColor(ds.T.onHighlight);
				}
				t.setOnClickListener(v -> {
					pilesOpponent = opp;
					lastKey = null;
					bindControls();
				});
				who.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			}
			pilesRow.addView(who, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
			final String[] names = pilesOpponent ? new String[]{"Extra Deck", "Graveyard", "Banished"}
					: new String[]{"Extra Deck", "Graveyard", "Banished", "Deck"};
			for (int i = 0; i < names.length; i++) {
				final Runnable open;
				if (pilesOpponent) {
					final int which = new int[]{6, 4, 5}[i];
					open = () -> callNative(() -> EpNativeActivity.dualScreenPile(which));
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
		show(actionsPanel, !fullList && (!actions.isEmpty() || (duel && !asking)));
	}

	CharSequence lpLine(String who, int lp, int color, boolean right) {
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

	View phasePill(Control c) {
		final boolean current = c.has(F_CURRENT);
		final boolean pressable = !c.has(F_INERT) && c.has(F_ENABLED);
		final var row = new LinearLayout(getContext());
		row.setOrientation(LinearLayout.HORIZONTAL);
		row.setGravity(Gravity.CENTER);
		row.setPadding(dp(12), dp(6), dp(12), dp(6));
		final var bg = new HudDrawable();
		bg.setCornerRadius(dp(6));
		if (current) {
			bg.setColor(ds.T.highlight);
		} else if (pressable) {
			bg.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
			bg.setColors(new int[]{ds.T.btnTop, ds.T.btnBottom});
			bg.setStroke(dp(1), ds.T.btnEdge);
		} else {
			bg.setColor(Color.argb(60, 255, 255, 255));
		}
		row.setBackground(bg);
		if (ds.controller && pressable && (c.role == R_PHASE_L || c.role == R_PHASE_R)) {
			final var g = glyph(c.role == R_PHASE_L ? "L" : "R");
			((LinearLayout.LayoutParams) g.getLayoutParams()).rightMargin = dp(6);
			row.addView(g);
		}
		final var t = label(14, current ? ds.T.onHighlight : ds.T.btnText);
		t.setTypeface(uiBold());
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

	/** Shuffles the hand: just an icon. Used once per phase, it stays in place, dimmed. */
	private View shuffleButton(Control c) {
		final boolean on = c.has(F_ENABLED);
		final var v = new ImageView(getContext());
		v.setBackground(buttonBg(false));
		v.setImageResource(R.drawable.ic_ds_shuffle);
		v.setColorFilter(ds.T.btnText, android.graphics.PorterDuff.Mode.SRC_IN);
		v.setScaleType(ImageView.ScaleType.FIT_CENTER);
		v.setPadding(dp(6), dp(6), dp(6), dp(6));
		v.setContentDescription(c.label);
		v.setEnabled(on);
		v.setAlpha(on ? 1f : 0.35f);
		if (on) {
			Fx.pressable(v);
			v.setOnClickListener(x -> click(c.index));
		}
		return v;
	}

	private int shownTurnKey = -1;

	/** Whose turn it is: a small lit bar at that side's edge; the other side is dimmed. */
	void markTurn() {
		final boolean mine = ds.turnPlayer == 0;
		final boolean live = ds.turn > 0;
		for (int side = 0; side < 2; side++) {
			final TextView v = side == 0 ? statusSelf : statusOpp;
			final boolean active = live && (side == 0) == mine;
			v.setBackground(active ? new TurnMark(side == 0 ? ds.T.lpSelf : ds.T.lpOpp, side == 0, dp(1)) : null);
			v.setPadding(dp(side == 0 ? 10 : 0), dp(3), dp(side == 0 ? 0 : 10), dp(3));
			v.setAlpha(!live || active ? 1f : 0.6f);
		}
		if (live) {
			statusTurn.setText((mine ? "YOUR TURN" : "OPPONENT'S TURN") + "  \u2022  " + ds.turn);
			statusTurn.setTextColor(mine ? ds.T.lpSelf : ds.T.lpOpp);
		} else {
			statusTurn.setTextColor(ds.T.highlight);
		}
		// a new turn: the lit side pops once
		final int key = ds.turn * 2 + ds.turnPlayer;
		if (live && key != shownTurnKey) {
			shownTurnKey = key;
			Fx.pulse(mine ? statusSelf : statusOpp);
			Fx.pulse(statusTurn);
		}
	}

	/** The bar itself, with a faint glow around it. */
	private static final class TurnMark extends android.graphics.drawable.Drawable {
		private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
		private final android.graphics.RectF bar = new android.graphics.RectF();
		private final int color;
		private final boolean left;
		private final float unit;

		TurnMark(int color, boolean left, float unit) {
			this.color = color;
			this.left = left;
			this.unit = unit;
		}

		@Override
		public void draw(android.graphics.Canvas canvas) {
			final var b = getBounds();
			final float half = b.height() * 0.32f, x = left ? b.left + 2.5f * unit : b.right - 2.5f * unit;
			for (int i = 2; i >= 0; i--) {
				final float grow = i * unit;
				paint.setColor(Color.argb(i == 0 ? 255 : 90 / (i + 1), Color.red(color), Color.green(color), Color.blue(color)));
				bar.set(x - 1.5f * unit - grow, b.exactCenterY() - half - grow, x + 1.5f * unit + grow, b.exactCenterY() + half + grow);
				canvas.drawRoundRect(bar, 1.5f * unit + grow, 1.5f * unit + grow, paint);
			}
		}

		@Override
		public void setAlpha(int alpha) {
		}

		@Override
		public void setColorFilter(android.graphics.ColorFilter cf) {
		}

		@Override
		public int getOpacity() {
			return android.graphics.PixelFormat.TRANSLUCENT;
		}
	}
}

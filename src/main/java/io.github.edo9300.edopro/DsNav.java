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

/** Controller navigation of the companion screen: focus ring, D-pad moves, presses and scrolling. */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
abstract class DsNav extends DsKeyboard {
	DsNav(DualScreen ds, Context outer, Display display) {
		super(ds, outer, display);
	}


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
				final int n = ds.tabCount();
				ds.tab = (ds.tab + (cmd.equals("tabnext") ? 1 : n - 1)) % n;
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

	/** Start: the most useful thing for the current screen. */
	void startShortcut() {
		if (ds.mode.equals("duel")) {
			callNative(() -> EpNativeActivity.dualScreenOpenPile(0x40)); // Extra Deck
		} else if (ds.mode.equals("deck")) {
			for (Control c : ds.controls)
				if (c.role == R_SAVE && c.has(F_ENABLED))
					click(c.index);
		}
	}

	boolean usable(View v) {
		return v != null && v.getWindowToken() != null && v.isShown() && v.isEnabled();
	}

	void press(View v, boolean hold) {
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

	void collect(View v, List<View> out) {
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

	List<View> candidates() {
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

	Rect rectOf(View v) {
		final int[] at = new int[2];
		v.getLocationOnScreen(at);
		return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
	}

	View nearest(Rect to) {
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

	void move(String dir) {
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
	View wrapAround(String dir, Rect cur) {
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
	void scrollContent(int px) {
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

	/** The focus ring is drawn as the focused view's own foreground, so it scrolls, animates and
	 *  clips together with it and stays underneath overlays like the full card view. */
	private View ringOn;
	private CursorDrawable ringDrawable;

	private void ringTo(View v) {
		if (ringOn == v)
			return;
		if (ringOn != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
			ringOn.setForeground(null);
		ringOn = v;
		if (v == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
			return;
		if (ringDrawable == null) {
			ringDrawable = new CursorDrawable(ds.T.highlight);
		}
		v.setForeground(ringDrawable);
		ringDrawable.land();
	}

	/** After a layout pass: a closed question gives the focus back to what had it before. */
	void onLaidOut() {
		if (navRestore) {
			navRestore = false;
			if (!choiceActive && !navReturn.isEmpty())
				navFocus = nearest(navReturn);
		}
		updateRing();
	}

	void updateRing() {
		if (navRing == null)
			return;
		navRing.setVisibility(View.GONE);
		if (!navOn || !ds.controller) {
			ringTo(null);
			return;
		}
		if (!usable(navFocus))
			navFocus = nearest(navLast.isEmpty() ? null : navLast);
		if (navFocus == null) {
			ringTo(null);
			return;
		}
		navLast.set(rectOf(navFocus));
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
			ringTo(navFocus);
			return;
		}
		// very old Android: the separate ring view as before
		final Rect r = navLast;
		final int[] base = new int[2];
		navFrame.getLocationOnScreen(base);
		final int grow = dp(3);
		final var lp = (FrameLayout.LayoutParams) navRing.getLayoutParams();
		lp.width = r.width() + 2 * grow;
		lp.height = r.height() + 2 * grow;
		lp.leftMargin = r.left - base[0] - grow;
		lp.topMargin = r.top - base[1] - grow;
		navRing.setLayoutParams(lp);
		navRing.setVisibility(View.VISIBLE);
	}
}

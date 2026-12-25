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

/** The on-screen keyboard that replaces Android's text popup while the companion screen is up. */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
abstract class DsKeyboard extends DsBase {
	DsKeyboard(DualScreen ds, Context outer, Display display) {
		super(ds, outer, display);
	}


	private static final String SHIFT = "\u21E7", DELETE = "\u232B", GLOBE = "\uD83C\uDF10", LEFT = "\u25C0", RIGHT = "\u25B6",
			PAGE = "page", SPACE = "space", ENTER = "enter";
	private static final String[][] LETTERS = {
			{"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
			{"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
			{"a", "s", "d", "f", "g", "h", "j", "k", "l", "-"},
			{SHIFT, "z", "x", "c", "v", "b", "n", "m", "'", DELETE}};
	private static final String[][] SYMBOLS = {
			{"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
			{"@", "#", "$", "%", "&", "*", "+", "=", "(", ")"},
			{"!", "?", "\"", ":", ";", "/", "_", "<", ">", "~"},
			{"[", "]", "{", "}", "\\", "|", "^", "`", ".", DELETE}};
	private static final String[] BOTTOM = {PAGE, GLOBE, ",", SPACE, ".", LEFT, RIGHT, ENTER};

	private TextView kbHint;
	private int kbBadges = -1; // the controller state the badges were made for

	void buildKeyboard(FrameLayout frame) {
		kb = new FrameLayout(getContext());
		// a calm backdrop of its own: the keys already are a hexagon pattern
		kb.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
				new int[]{opaque(ds.T.bgTop), opaque(ds.T.bgBottom)}));
		kb.setClickable(true); // nothing underneath reacts while typing
		kb.setVisibility(View.GONE);
		final var col = new LinearLayout(getContext());
		col.setOrientation(LinearLayout.VERTICAL);
		col.setPadding(dp(8), dp(8), dp(8), dp(6));

		final var field = new LinearLayout(getContext());
		field.setOrientation(LinearLayout.HORIZONTAL);
		field.setGravity(Gravity.CENTER_VERTICAL);
		final var fieldBg = panelBg();
		fieldBg.setStroke(dp(1.5f), ds.T.highlight);
		field.setBackground(fieldBg);
		field.setPadding(dp(16), dp(10), dp(10), dp(10));
		final var box = new FrameLayout(getContext());
		kbHint = label(20, ds.T.subtle);
		kbHint.setSingleLine(true);
		kbHint.setAlpha(0.7f);
		kbHint.setPadding(dp(8), 0, 0, 0);
		final var middle = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
		box.addView(kbHint, middle);
		kbText = label(24, ds.T.text);
		kbText.setSingleLine(true);
		kbText.setIncludeFontPadding(true);
		kbText.setGravity(Gravity.CENTER_VERTICAL);
		// one line tall whether empty or not
		kbText.setMinHeight((int) (kbText.getPaint().getFontMetrics().bottom - kbText.getPaint().getFontMetrics().top) + dp(4));
		kbText.setEllipsize(TextUtils.TruncateAt.START);
		box.addView(kbText, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL));
		field.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		kbCancel = new FrameLayout(getContext());
		final var cancelLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		cancelLp.leftMargin = dp(8);
		field.addView(kbCancel, cancelLp);
		col.addView(field);

		kbKeys = new KeyHive(getContext());
		for (int row = 0; row < LETTERS.length; row++)
			for (int c = 0; c < LETTERS[row].length; c++)
				addKey(row, c);
		for (int c = 0; c < BOTTOM.length; c++)
			addKey(LETTERS.length, c);
		final var keysLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
		keysLp.topMargin = dp(8);
		col.addView(kbKeys, keysLp);
		kb.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		frame.addView(kb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
	}

	private static int opaque(int c) {
		return Color.rgb(Color.red(c), Color.green(c), Color.blue(c));
	}

	private void addKey(int row, int col) {
		final var k = new KeyHive.Key(getContext(), row, col, new KeyDrawable(row == LETTERS.length,
				getResources().getDisplayMetrics().density, ds.T.btnTop, ds.T.btnBottom, ds.T.btnEdge, ds.T.highlight));
		k.setTypeface(uiBold());
		k.setTextColor(ds.T.btnText);
		k.setOnClickListener(v -> pressKey(k));
		kbKeys.addView(k);
	}

	void openKeyboard(String current, int flags) {
		kbOriginal = current;
		kbValue.setLength(0);
		kbValue.append(current);
		kbCursor = kbValue.length();
		kbPassword = (flags & 1) != 0;
		kbNumber = (flags & 2) != 0;
		kbSymbols = kbNumber; // number boxes open on the page with the digits
		kbShift = kbCaps = false;
		kbAccepting = true;
		viewer.setVisibility(View.GONE);
		kb.setVisibility(View.VISIBLE);
		kb.bringToFront();
		navRing.bringToFront();
		kbHint.setText(kbPassword ? "Enter password" : kbNumber ? "Enter a number" : "Enter text");
		kbBadges = -1;
		refreshBadges();
		renderKeyboard();
		callNative(() -> EpNativeActivity.dualScreenSetKeyboard(true));
		// the controller starts in the middle of the keys: nothing is far away
		navOn = true;
		navFocus = kbNumber ? kbKeys.key(0, 4) : kbKeys.key(2, 4);
		ds.ui.post(() -> {
			kbKeys.assemble();
			updateRing();
		});
	}

	/** The controller's buttons, shown on the keys that do the same (not for touch only). */
	void refreshBadges() {
		if (kbKeys == null || kb.getVisibility() != View.VISIBLE)
			return;
		final int state = ds.controller ? ds.nintendoLayout() ? 2 : 1 : 0;
		if (state == kbBadges)
			return;
		kbBadges = state;
		final boolean on = state != 0;
		final String[] bottom = {"L2", null, null, "Select", null, "L", "R", "Y"};
		for (int i = 0; i < bottom.length; i++)
			kbKeys.key(LETTERS.length, i).setBadge(on && bottom[i] != null ? glyph("=" + bottom[i]) : null);
		kbKeys.key(3, 0).setBadge(on && !kbSymbols ? glyph("=R2") : null);
		kbKeys.key(3, 9).setBadge(on ? glyph("=B") : null);
		kbCancel.removeAllViews();
		kbCancel.addView(button("Cancel", 14, true, false, true, on ? "=X" : null, () -> kbCommand("cancel")));
	}

	void closeKeyboard(boolean accept) {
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

	/** The key a controller button stands for lights up as if it was pressed itself. */
	private void lightUp(String c) {
		final KeyHive.Key k;
		switch (c) {
			case "backspace": k = kbKeys.key(3, 9); break;
			case "shift": k = kbSymbols ? null : kbKeys.key(3, 0); break;
			case "page": k = kbKeys.key(4, 0); break;
			case "space": k = kbKeys.key(4, 3); break;
			case "left": k = kbKeys.key(4, 5); break;
			case "right": k = kbKeys.key(4, 6); break;
			default: k = null; break;
		}
		if (k != null)
			kbKeys.ripple(k, c.equals("page") ? 12 : 2.2f, c.equals("page") ? 0.6f : 0.35f);
	}

	void kbCommand(String c) {
		if (kb == null || kb.getVisibility() != View.VISIBLE)
			return;
		if (c.equals("page") || c.equals("shift")) {
			// L2/R2 can arrive twice (as a button and as a trigger): toggle once
			final long now = android.os.SystemClock.uptimeMillis();
			if (now - kbToggleAt < 250)
				return;
			kbToggleAt = now;
		}
		lightUp(c);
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
			case "page":
				kbSymbols = !kbSymbols;
				renderKeyboard();
				kbBadges = -1; // the shift key is only on the letters
				refreshBadges();
				break;
			case "shift": {
				final long at = android.os.SystemClock.uptimeMillis();
				if (kbSymbols)
					break; // no capitals here
				if (!kbShift)
					kbShift = true;
				else if (!kbCaps && at - kbShiftAt < 700)
					kbCaps = true; // twice in a row: stays on
				else
					kbShift = kbCaps = false;
				kbShiftAt = at;
				renderKeyboard();
				break;
			}
			case "space": kbType(" "); return;
			default: break;
		}
		updateKbText();
	}

	void kbType(String s) {
		kbValue.insert(kbCursor, s);
		kbCursor += s.length();
		if (kbShift && !kbCaps && !kbSymbols) {
			kbShift = false; // one capital, like a phone keyboard
			renderKeyboard();
		}
		updateKbText();
	}

	void updateKbText() {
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
		sb.setSpan(new CaretSpan(ds.T.highlight, dp(2)), caret, caret + 1, 0);
		sb.append(shown.substring(kbCursor));
		kbText.setText(sb);
		kbHint.setVisibility(kbValue.length() == 0 ? View.VISIBLE : View.GONE);
	}

	/** Puts the current page (letters, capitals or symbols) on the keys; the keys themselves stay. */
	void renderKeyboard() {
		for (int i = 0; i < kbKeys.getChildCount(); i++) {
			final KeyHive.Key k = (KeyHive.Key) kbKeys.getChildAt(i);
			k.id = k.row == LETTERS.length ? BOTTOM[k.col] : (kbSymbols ? SYMBOLS : LETTERS)[k.row][k.col];
			final String text;
			int look = k.id.length() > 1 || k.id.equals(SHIFT) || k.id.equals(DELETE) || k.id.equals(LEFT) || k.id.equals(RIGHT)
					? KeyDrawable.SPECIAL : KeyDrawable.NORMAL;
			switch (k.id) {
				case PAGE: text = kbSymbols ? "ABC" : "?123"; break;
				case SPACE: text = "Space"; break;
				case ENTER: text = "Enter"; look = KeyDrawable.ENTER; break;
				case SHIFT:
					text = kbCaps ? "\u21EA" : SHIFT; // caps lock has its own sign
					if (kbShift)
						look = KeyDrawable.ACTIVE;
					break;
				case GLOBE: text = GLOBE; break;
				default: text = kbShift && !kbSymbols ? k.id.toUpperCase(Locale.ROOT) : k.id; break;
			}
			k.shape.setLook(look);
			if (k.id.equals(GLOBE)) { // system keyboard key: a monochrome globe, centred
				if (k.getCompoundDrawables()[1] == null) {
					k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
					k.setText(withIcon(k, GLOBE, ds.T.btnText));
					final var d = k.getCompoundDrawables()[0];
					if (d != null) {
						k.setCompoundDrawables(null, d, null, null);
						k.setCompoundDrawablePadding(0);
						k.setIconOnly();
					}
				}
			} else if (!text.contentEquals(k.getText()))
				k.setText(text);
			k.setContentDescription(k.id.equals(GLOBE) ? "System keyboard" : k.id.equals(DELETE) ? "Delete" : k.id.equals(SHIFT) ? "Shift"
					: k.id.equals(LEFT) ? "Cursor left" : k.id.equals(RIGHT) ? "Cursor right" : text);
		}
		updateKbText();
	}

	private void pressKey(KeyHive.Key k) {
		switch (k.id) {
			case SHIFT:
				kbToggleAt = 0; // a finger can tap twice quickly for caps lock
				kbCommand("shift");
				break;
			case DELETE: kbCommand("backspace"); break;
			case PAGE: kbCommand("page"); break;
			case SPACE: kbCommand("space"); break;
			case LEFT: kbCommand("left"); break;
			case RIGHT: kbCommand("right"); break;
			case ENTER: kbCommand("enter"); break;
			case GLOBE: {
				// Android's keyboard (other languages, voice): hand the text over
				final String text = kbValue.toString();
				kbAccepting = false;
				kb.setVisibility(View.GONE);
				callNative(() -> EpNativeActivity.dualScreenSetKeyboard(false));
				((EpNativeActivity) ds.activity).showSystemDialog(text);
				updateRing();
				break;
			}
			default:
				kbKeys.ripple(k, 2.2f, 0.35f);
				kbType(kbShift && !kbSymbols ? k.id.toUpperCase(Locale.ROOT) : k.id);
				break;
		}
	}
}

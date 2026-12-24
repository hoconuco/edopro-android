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


	void buildKeyboard(FrameLayout frame) {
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
		fieldBg.setColor(ds.T.panel);
		fieldBg.setStroke(dp(2), ds.T.highlight);
		fieldBg.setCornerRadius(dp(3));
		field.setBackground(fieldBg);
		field.setPadding(dp(12), dp(10), dp(12), dp(10));
		kbText = label(22, ds.T.text);
		kbText.setSingleLine(true);
		kbText.setIncludeFontPadding(true);
		kbText.setGravity(Gravity.CENTER_VERTICAL);
		// one line tall whether empty or not
		kbText.setMinHeight((int) (kbText.getPaint().getFontMetrics().bottom - kbText.getPaint().getFontMetrics().top) + dp(4));
		kbText.setEllipsize(TextUtils.TruncateAt.START);
		field.addView(kbText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		col.addView(field);
		final var help = label(12, ds.T.subtle);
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
		ds.ui.post(() -> {
			navFocus = nearest(null);
			updateRing();
		});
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

	void kbType(String s) {
		kbValue.insert(kbCursor, s);
		kbCursor += s.length();
		if (kbShift && !kbSymbols) {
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
	}

	void renderKeyboard() {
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
			ds.ui.post(() -> {
				for (View v : candidates())
					if (v instanceof TextView && String.valueOf(((TextView) v).getText()).equalsIgnoreCase(focused)) {
						navFocus = v;
						break;
					}
				updateRing();
			});
		}
	}

	LinearLayout.LayoutParams keyLp(float weight) {
		final var lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
		lp.setMargins(dp(2), dp(2), dp(2), dp(2));
		return lp;
	}

	View key(String k) {
		final boolean upper = kbShift && !kbSymbols && k.length() == 1 && Character.isLetter(k.charAt(0));
		final String label = upper ? k.toUpperCase(Locale.ROOT) : k;
		final var t = label(k.length() > 2 ? 14 : 19, ds.T.btnText);
		t.setTypeface(uiBold());
		t.setGravity(Gravity.CENTER);
		t.setText(label);
		if (k.equals("\uD83C\uDF10")) { // system keyboard key: a monochrome globe, centred
			t.setText(withIcon(t, k, ds.T.btnText));
			final var d = t.getCompoundDrawables()[0];
			t.setCompoundDrawables(null, d, null, null);
			t.setCompoundDrawablePadding(0);
		}
		final boolean special = k.length() > 1 || k.equals("\u21E7") || k.equals("\u232B");
		final var bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
				special ? new int[]{ds.T.btnBottom, ds.T.btnBottom} : new int[]{ds.T.btnTop, ds.T.btnBottom});
		bg.setCornerRadius(dp(3));
		bg.setStroke(dp(1), k.equals("\u23CE") || (k.equals("\u21E7") && kbShift) ? ds.T.highlight : ds.T.btnEdge);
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
					((EpNativeActivity) ds.activity).showSystemDialog(text);
					updateRing();
					break;
				}
				default: kbType(label); break;
			}
		});
		return t;
	}
}

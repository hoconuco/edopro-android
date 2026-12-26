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

/** Main menu views: home buttons, the theme picker and the mirrored game settings. */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
abstract class DsMenu extends DsDeck {
	DsMenu(DualScreen ds, Context outer, Display display) {
		super(ds, outer, display);
	}


	void buildThemes() {
		themesList.removeAllViews();
		themesList.addView(heading("Appearance"));
		final boolean match = ds.matchGameBackground();
		final var matchRow = new LinearLayout(getContext());
		matchRow.setOrientation(LinearLayout.HORIZONTAL);
		matchRow.setGravity(Gravity.CENTER_VERTICAL);
		matchRow.setPadding(dp(12), dp(10), dp(12), dp(10));
		final var mbg = new HudDrawable();
		mbg.setCornerRadius(dp(4));
		mbg.setColor(ds.T.panel);
		mbg.setStroke(dp(1), ds.T.border);
		matchRow.setBackground(mbg);
		final var mcol = new LinearLayout(getContext());
		mcol.setOrientation(LinearLayout.VERTICAL);
		final var mt = label(16, ds.T.text);
		mt.setTypeface(uiBold());
		mt.setText("Match the game screen");
		mcol.addView(mt);
		final var ms = label(12, ds.T.subtle);
		ms.setText("Use this theme's background on both screens");
		mcol.addView(ms);
		matchRow.addView(mcol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		// a small pill switch
		final var sw = new FrameLayout(getContext());
		final var track = new HudDrawable();
		track.setCornerRadius(dp(4));
		track.setColor(match ? ds.T.highlight : Color.argb(70, 255, 255, 255));
		sw.setBackground(track);
		final var knob = new View(getContext());
		final var kb = new HudDrawable();
		kb.setShape(GradientDrawable.OVAL);
		kb.setColor(match ? ds.T.onHighlight : Color.WHITE);
		knob.setBackground(kb);
		sw.addView(knob, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER_VERTICAL | (match ? Gravity.END : Gravity.START)));
		sw.setPadding(dp(3), dp(3), dp(3), dp(3));
		matchRow.addView(sw, new LinearLayout.LayoutParams(dp(52), dp(28)));
		matchRow.setOnClickListener(v -> {
			ds.setMatchGameBackground(!match);
			buildThemes();
		});
		themesList.addView(matchRow, matchWrap(dp(8)));
		final boolean nin = ds.nintendoLayout();
		final var layoutRow = new LinearLayout(getContext());
		layoutRow.setOrientation(LinearLayout.HORIZONTAL);
		layoutRow.setGravity(Gravity.CENTER_VERTICAL);
		layoutRow.setPadding(dp(12), dp(10), dp(12), dp(10));
		layoutRow.setBackground(mbg.getConstantState().newDrawable().mutate());
		final var lcol = new LinearLayout(getContext());
		lcol.setOrientation(LinearLayout.VERTICAL);
		final var lt = label(16, ds.T.text);
		lt.setTypeface(uiBold());
		lt.setText("Button layout");
		lcol.addView(lt);
		final var ls = label(12, ds.T.subtle);
		ls.setText(nin ? "Nintendo: A on the right, B at the bottom" : "Xbox: A at the bottom, B on the right");
		lcol.addView(ls);
		layoutRow.addView(lcol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		layoutRow.addView(button(nin ? "Nintendo" : "Xbox", 13, true, false, true, null, () -> {
			ds.setNintendoLayout(!nin);
			buildThemes();
		}));
		themesList.addView(layoutRow, matchWrap(dp(8)));
		themesList.addView(heading("Fonts"), matchWrap(dp(14)));
		themesList.addView(fontCard("Interface", "Text on this screen", DsFonts.UI, ds.uiFont(), c -> ds.setUiFont(c)), matchWrap(dp(6)));
		themesList.addView(fontCard("Title", match ? "Main menu title on the top screen"
				: "Main menu title; needs \u201CMatch the game screen\u201D on", DsFonts.TITLE, ds.titleFont(), c -> {
			ds.setTitleFont(c);
			buildThemes();
		}), matchWrap(dp(8)));
		buildControls();
		themesList.addView(heading("Theme"), matchWrap(dp(14)));
		for (Theme theme : THEMES) {
			final var row = new LinearLayout(getContext());
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(dp(10), dp(10), dp(10), dp(10));
			final var bg = new HudDrawable();
			bg.setCornerRadius(dp(4));
			bg.setColor(theme.panel);
			bg.setStroke(dp(theme == ds.T ? 2 : 1), theme == ds.T ? theme.highlight : theme.border);
			row.setBackground(bg);
			final var swatch = new View(getContext());
			swatch.setBackground(new HexBackground(theme, dp(9)));
			row.addView(swatch, new LinearLayout.LayoutParams(dp(96), dp(54)));
			final var col = new LinearLayout(getContext());
			col.setOrientation(LinearLayout.VERTICAL);
			col.setPadding(dp(14), 0, 0, 0);
			final var n = label(17, theme.text);
			n.setTypeface(uiBold());
			n.setText(theme.name);
			col.addView(n);
			final var dots = new LinearLayout(getContext());
			dots.setOrientation(LinearLayout.HORIZONTAL);
			for (int c : new int[]{theme.btnTop, theme.accent, theme.highlight, theme.border}) {
				final var d = new View(getContext());
				final var dd = new HudDrawable();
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
			if (theme == ds.T) {
				final var check = label(20, theme.highlight);
				check.setText("\u2713");
				row.addView(check);
			}
			row.setOnClickListener(v -> ds.setTheme(theme));
			themesList.addView(row, matchWrap(dp(8)));
		}
	}

	void buildSettings() {
		settingsBuilt = ds.settingsRaw;
		settingsList.removeAllViews();
		if (ds.settingsRaw.isEmpty()) {
			final var t = label(15, ds.T.subtle);
			t.setText("Settings are not available right now");
			settingsList.addView(t, matchWrap(dp(12)));
			return;
		}
		String group = null;
		for (String line : ds.settingsRaw.split("\n")) {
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

	void setSetting(int idx, int value) {
		callNative(() -> EpNativeActivity.dualScreenSetting(idx, value));
	}

	View settingRow(int idx, String kind, String name, String value, String extra) {
		final var row = new LinearLayout(getContext());
		row.setOrientation(LinearLayout.VERTICAL);
		final var bg = new HudDrawable();
		bg.setColor(ds.T.btnBottom);
		bg.setCornerRadius(dp(4));
		bg.setStroke(dp(1), ds.T.border);
		row.setBackground(bg);
		row.setPadding(dp(12), dp(8), dp(12), dp(8));
		row.setMinimumHeight(dp(50));
		final var top = new LinearLayout(getContext());
		top.setOrientation(LinearLayout.HORIZONTAL);
		top.setGravity(Gravity.CENTER_VERTICAL);
		final var label = label(15, ds.T.text);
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
				final var pill = label(13, cur != 0 ? ds.T.onHighlight : ds.T.subtle);
				pill.setTypeface(uiBold());
				pill.setText(cur != 0 ? "ON" : "OFF");
				pill.setGravity(Gravity.CENTER);
				pill.setPadding(dp(14), dp(5), dp(14), dp(5));
				final var pb = new HudDrawable();
				pb.setCornerRadius(dp(20));
				if (cur != 0)
					pb.setColor(ds.T.highlight);
				else
					pb.setStroke(dp(1), ds.T.btnEdge);
				pill.setBackground(pb);
				top.addView(pill);
				row.setOnClickListener(x -> setSetting(idx, cur != 0 ? 0 : 1));
				break;
			}
			case "combo": {
				final String[] items = extra.split("\u001f", -1);
				final var now = label(14, ds.T.highlight);
				now.setTypeface(uiBold());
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
				final var shown = label(14, ds.T.highlight);
				shown.setTypeface(uiBold());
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
				label.setTextColor(ds.T.btnText);
				label.setTypeface(uiBold());
				label.setGravity(Gravity.CENTER);
				row.setOnClickListener(x -> setSetting(idx, 0));
				break;
			}
		}
		Fx.pressable(row);
		return row;
	}

	void bindMenu(List<Control> menu) {
		homeGrid.removeAllViews();
		LinearLayout row = null;
		for (Control c : menu) { // two to a row, sharing the whole panel
			if (row == null || row.getChildCount() == 2) {
				row = new LinearLayout(getContext());
				row.setOrientation(LinearLayout.HORIZONTAL);
				final var rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
				rowLp.topMargin = dp(10);
				homeGrid.addView(row, rowLp);
			}
			final View b = button(c.label, 24, false, false, c.has(F_ENABLED), null, () -> click(c.index));
			b.setMinimumHeight(dp(76));
			final var lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
			if (row.getChildCount() > 0)
				lp.leftMargin = dp(10);
			row.addView(b, lp);
		}
	}

	/* ---------------- Settings > Controls ---------------- */

	interface IntPick {
		void pick(int value);
	}

	interface IntText {
		String text(int value);
	}

	private interface FontPick {
		void pick(DsFonts.Choice c);
	}

	/** A choice of fonts, each name written in its own font. */
	private View fontCard(String title, String help, DsFonts.Choice[] fonts, DsFonts.Choice current, FontPick pick) {
		final var card = settingCard();
		titled(card, title, help);
		final var row = new FlowLayout(getContext(), dp(6));
		row.align = -1;
		for (DsFonts.Choice c : fonts) {
			final View b = button(c.name, 15, true, c == current, true, null, () -> pick.pick(c));
			final TextView t = (TextView) ((ViewGroup) b).getChildAt(0);
			t.setTypeface(c.bold(getContext().getAssets()));
			row.addView(b);
		}
		card.addView(row, matchWrap(dp(8)));
		return card;
	}

	private LinearLayout settingCard() {
		final var row = new LinearLayout(getContext());
		row.setOrientation(LinearLayout.VERTICAL);
		final var bg = new HudDrawable();
		bg.setColor(ds.T.btnBottom);
		bg.setCornerRadius(dp(4));
		bg.setStroke(dp(1), ds.T.border);
		row.setBackground(bg);
		row.setPadding(dp(12), dp(8), dp(12), dp(8));
		row.setMinimumHeight(dp(50));
		return row;
	}

	private LinearLayout titled(LinearLayout card, String title, String help) {
		final var top = new LinearLayout(getContext());
		top.setOrientation(LinearLayout.HORIZONTAL);
		top.setGravity(Gravity.CENTER_VERTICAL);
		final var col = new LinearLayout(getContext());
		col.setOrientation(LinearLayout.VERTICAL);
		final var t = label(15, ds.T.text);
		t.setTypeface(uiBold());
		t.setText(title);
		col.addView(t);
		if (help != null) {
			final var h = label(12, ds.T.subtle);
			h.setText(help);
			col.addView(h);
		}
		top.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		card.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		return top;
	}

	/** A row of choices where one is lit (segmented control). */
	private View segments(String[] names, int current, IntPick pick) {
		final var row = new LinearLayout(getContext());
		row.setOrientation(LinearLayout.HORIZONTAL);
		for (int i = 0; i < names.length; i++) {
			final int which = i;
			final var lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
			if (i > 0)
				lp.leftMargin = dp(6);
			row.addView(button(names[i], 13, true, i == current, true, null, () -> pick.pick(which)), lp);
		}
		return row;
	}

	private View slider(int min, int max, int value, String unit, IntPick done, TextView shown,
						IntText text) {
		final var bar = new android.widget.SeekBar(getContext());
		bar.setMax(max - min);
		bar.setProgress(value - min);
		shown.setText(text.text(value));
		bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
			@Override
			public void onProgressChanged(android.widget.SeekBar s, int p, boolean user) {
				shown.setText(text.text(p + min));
			}

			@Override
			public void onStartTrackingTouch(android.widget.SeekBar s) {
			}

			@Override
			public void onStopTrackingTouch(android.widget.SeekBar s) {
				done.pick(s.getProgress() + min);
			}
		});
		return bar;
	}

	void buildControls() {
		final boolean nin = ds.nintendoLayout();
		final int[] codes = ds.bindings.codes(nin);
		themesList.addView(heading("Button assignments"), matchWrap(dp(14)));
		final var note = label(12, ds.T.subtle);
		note.setText("Select an action, then press the button to assign. If that button is already in use, the two are swapped. Press and hold an additional action to clear it.");
		themesList.addView(note, matchWrap(dp(2)));
		for (int i = 0; i < PadBindings.ACTIONS.length; i++) {
			final int action = i;
			final var a = PadBindings.ACTIONS[i];
			if (a.extra && i > 0 && !PadBindings.ACTIONS[i - 1].extra)
				themesList.addView(heading("Additional actions"), matchWrap(dp(12)));
			final var card = settingCard();
			final var top = titled(card, a.title, a.help);
			final boolean waiting = ds.capturing == action;
			final var key = label(waiting ? 13 : 15, waiting ? ds.T.onHighlight : ds.T.btnText);
			key.setTypeface(uiBold());
			key.setGravity(Gravity.CENTER);
			key.setText(waiting ? "Press a button\u2026" : PadBindings.name(codes[i], nin));
			key.setMinWidth(dp(72));
			key.setPadding(dp(10), dp(6), dp(10), dp(6));
			final var kb = new HudDrawable();
			kb.setCornerRadius(dp(4));
			kb.setColor(waiting ? ds.T.highlight : ds.T.panel);
			kb.setStroke(dp(waiting ? 2 : 1), waiting ? ds.T.highlight : ds.T.btnEdge);
			key.setBackground(kb);
			if (waiting)
				Fx.pulse(key);
			top.addView(key);
			card.setOnClickListener(v -> {
				if (ds.capturing == action)
					ds.stopCapture();
				else {
					ds.startCapture(action);
					buildThemes();
				}
			});
			if (a.extra)
				card.setOnLongClickListener(v -> {
					ds.bindings.unbind(action);
					ds.sendControls();
					buildThemes();
					return true;
				});
			Fx.pressable(card);
			themesList.addView(card, matchWrap(dp(6)));
		}

		themesList.addView(heading("Cursor and sticks"), matchWrap(dp(14)));
		// speed
		var card = settingCard();
		var top = titled(card, "Cursor speed", "Movement speed while a stick is held");
		final var speedShown = label(14, ds.T.highlight);
		speedShown.setTypeface(uiBold());
		top.addView(speedShown);
		card.addView(slider(25, 300, ds.bindings.speed(), "%", v -> {
			ds.bindings.set("pad_speed", v);
			ds.sendControls();
		}, speedShown, v -> v + "%"), matchWrap(dp(6)));
		themesList.addView(card, matchWrap(dp(6)));
		// snap
		card = settingCard();
		titled(card, "Left stick in duels", "Moves from card to card, or freely across the screen");
		card.addView(segments(new String[]{"Card to card", "Free"}, ds.bindings.snap() == 0 ? 1 : 0, v -> {
			ds.bindings.set("pad_snap", v == 0 ? 2 : 0);
			ds.sendControls();
			buildThemes();
		}), matchWrap(dp(8)));
		themesList.addView(card, matchWrap(dp(6)));
		// auto-hide
		card = settingCard();
		top = titled(card, "Hide cursor when idle", "In card-to-card mode, the cursor dims instead");
		final var hideShown = label(14, ds.T.highlight);
		hideShown.setTypeface(uiBold());
		top.addView(hideShown);
		card.addView(slider(0, 15, ds.bindings.hideSeconds(), "s", v -> {
			ds.bindings.set("pad_hide", v);
			ds.sendControls();
		}, hideShown, v -> v == 0 ? "Never" : v + " s"), matchWrap(dp(6)));
		themesList.addView(card, matchWrap(dp(6)));
		// dead zone
		card = settingCard();
		top = titled(card, "Stick dead zone", "Increase this if the cursor drifts");
		final var dzShown = label(14, ds.T.highlight);
		dzShown.setTypeface(uiBold());
		top.addView(dzShown);
		card.addView(slider(2, 40, ds.bindings.deadzone(), "%", v -> {
			ds.bindings.set("pad_deadzone", v);
			ds.sendControls();
		}, dzShown, v -> v + "%"), matchWrap(dp(6)));
		themesList.addView(card, matchWrap(dp(6)));
		// scroll direction
		card = settingCard();
		top = titled(card, "Right stick scrolling", ds.bindings.invertScroll() ? "Push up to scroll down" : "Push up to scroll up");
		final boolean inv = ds.bindings.invertScroll();
		top.addView(button(inv ? "Inverted" : "Normal", 13, true, inv, true, null, () -> {
			ds.bindings.setInvert(!inv);
			ds.sendControls();
			buildThemes();
		}));
		themesList.addView(card, matchWrap(dp(6)));
		// reset
		themesList.addView(button("\u21BA Restore default controls", 14, false, false, true, null, () -> {
			ds.bindings.reset();
			ds.sendControls();
			buildThemes();
		}), matchWrap(dp(10)));
	}
}

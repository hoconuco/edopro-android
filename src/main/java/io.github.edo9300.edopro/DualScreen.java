package io.github.edo9300.edopro;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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

/**
 * Companion UI for devices with a second built-in screen (Retroid Pocket Duo, AYN Thor, ...).
 * <p>
 * The game itself keeps rendering on the activity's display. This class mirrors the card
 * currently being inspected (art + full text), the duel log and the chat onto the other
 * display using a {@link Presentation}. The native side pushes updates through
 * {@link EpNativeActivity}'s dualScreen* methods, which may be called from any thread.
 * <p>
 * State lives here rather than in the Presentation so that it survives the secondary
 * screen being turned off and on again (the Duo lets you do that with the function key).
 */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
final class DualScreen implements DisplayManager.DisplayListener {
	private static final String TAG = "EDOProDualScreen";
	private static final int MAX_LINES = 500;

	private static final int BG = Color.rgb(14, 17, 23);
	private static final int PANEL = Color.rgb(24, 29, 38);
	private static final int TEXT = Color.rgb(230, 232, 236);
	private static final int SUBTLE = Color.rgb(150, 160, 175);
	private static final int ACCENT = Color.rgb(99, 179, 237);

	private final Activity activity;
	private final DisplayManager displayManager;
	private final Handler ui = new Handler(Looper.getMainLooper());

	// Mirrored state (UI thread only)
	private int cardCode = 0;
	private String cardName = "", cardInfo = "", cardData = "", cardSet = "", cardPasscode = "", cardText = "";
	private Bitmap cardImage = null;
	private final ArrayList<String> log = new ArrayList<>();
	private final ArrayList<String> chat = new ArrayList<>();
	private boolean showingChat = false;

	private CompanionPresentation presentation = null;
	private boolean started = false;

	static boolean isSupported() {
		return Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1;
	}

	DualScreen(Activity activity) {
		this.activity = activity;
		this.displayManager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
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
			Log.i(TAG, "Showing companion screen on display " + target.getDisplayId() + " (" + target.getName() + ")");
		} catch (RuntimeException e) {
			Log.w(TAG, "Couldn't show companion screen: " + e.getMessage());
			presentation = null;
		}
	}

	private void dismiss() {
		if (presentation != null) {
			try {
				presentation.dismiss();
			} catch (Exception ignored) {
			}
			presentation = null;
		}
	}

	/* ---------------- updates from native (any thread) ---------------- */

	void showCard(int code, String name, String info, String data, String set, String passcode, String text, byte[] image) {
		// Decode off the UI thread, sized for a ~1280x960 panel.
		final Bitmap bmp = image != null ? decode(image, 900) : null;
		ui.post(() -> {
			// Same card re-sent without a picture (still downloading): keep what we have.
			if (bmp != null || code != cardCode)
				cardImage = bmp;
			cardCode = code;
			cardName = nz(name);
			cardInfo = nz(info);
			cardData = nz(data);
			cardSet = nz(set);
			cardPasscode = nz(passcode);
			cardText = nz(text);
			if (presentation != null)
				presentation.bindCard();
		});
	}

	void clearCard() {
		ui.post(() -> {
			cardCode = 0;
			cardName = cardInfo = cardData = cardSet = cardPasscode = cardText = "";
			cardImage = null;
			if (presentation != null)
				presentation.bindCard();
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

	/* ---------------- the actual secondary-screen UI ---------------- */

	private final class CompanionPresentation extends Presentation {
		private ImageView image;
		private TextView name, details, text, tabLog, tabChat, placeholder;
		private ScrollView textScroll;
		private ListView list;
		private ArrayAdapter<String> adapter;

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

		private GradientDrawable rounded(int color) {
			final var d = new GradientDrawable();
			d.setColor(color);
			d.setCornerRadius(dp(10));
			return d;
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
			root.setBackgroundColor(BG);
			root.setPadding(pad, pad, pad, pad);

			/* --- card panel --- */
			final var card = new LinearLayout(getContext());
			card.setOrientation(LinearLayout.HORIZONTAL);
			card.setBackground(rounded(PANEL));
			card.setPadding(pad, pad, pad, pad);

			final var imageFrame = new FrameLayout(getContext());
			image = new ImageView(getContext());
			image.setScaleType(ImageView.ScaleType.FIT_CENTER);
			image.setAdjustViewBounds(true);
			imageFrame.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			placeholder = label(14, SUBTLE);
			placeholder.setGravity(Gravity.CENTER);
			placeholder.setText("Tap or hover a card");
			imageFrame.addView(placeholder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
			card.addView(imageFrame, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.36f));

			final var info = new LinearLayout(getContext());
			info.setOrientation(LinearLayout.VERTICAL);
			info.setPadding(pad, 0, 0, 0);
			name = label(20, TEXT);
			name.setTypeface(Typeface.DEFAULT_BOLD);
			details = label(13, ACCENT);
			details.setPadding(0, dp(4), 0, dp(6));
			text = label(15, TEXT);
			text.setLineSpacing(dp(2), 1f);
			textScroll = new ScrollView(getContext());
			textScroll.addView(text);
			info.addView(name);
			info.addView(details);
			info.addView(textScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			card.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.64f));

			root.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.58f));

			/* --- log / chat panel --- */
			final var bottom = new LinearLayout(getContext());
			bottom.setOrientation(LinearLayout.VERTICAL);
			bottom.setBackground(rounded(PANEL));
			bottom.setPadding(pad, dp(4), pad, pad);
			final var bottomLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.42f);
			bottomLp.topMargin = pad;

			final var tabs = new LinearLayout(getContext());
			tabs.setOrientation(LinearLayout.HORIZONTAL);
			tabLog = label(15, TEXT);
			tabChat = label(15, TEXT);
			tabLog.setText("Duel log");
			tabChat.setText("Chat");
			for (TextView t : new TextView[]{tabLog, tabChat}) {
				t.setPadding(dp(12), dp(8), dp(12), dp(8));
				t.setTypeface(Typeface.DEFAULT_BOLD);
				tabs.addView(t);
			}
			tabLog.setOnClickListener(v -> {
				showingChat = false;
				bindLists();
			});
			tabChat.setOnClickListener(v -> {
				showingChat = true;
				bindLists();
			});
			bottom.addView(tabs);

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
			bottom.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
			root.addView(bottom, bottomLp);

			setContentView(root);
			bindCard();
			bindLists();
		}

		void bindCard() {
			if (image == null)
				return;
			image.setImageBitmap(cardImage);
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
			textScroll.scrollTo(0, 0);
		}

		void bindLists() {
			if (adapter == null)
				return;
			tabLog.setTextColor(showingChat ? SUBTLE : ACCENT);
			tabChat.setTextColor(showingChat ? ACCENT : SUBTLE);
			adapter.setNotifyOnChange(false);
			adapter.clear();
			adapter.addAll(showingChat ? chat : log);
			adapter.notifyDataSetChanged();
		}
	}
}

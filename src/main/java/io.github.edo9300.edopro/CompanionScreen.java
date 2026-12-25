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

/** Puts the companion screen together: layout, tabs, overlays and binding the latest game state. */
@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
final class CompanionScreen extends DsMenu {
	private LinearLayout cardInfoColumn;

	CompanionScreen(DualScreen ds, Context outer, Display display) {
		super(ds, outer, display);
	}


	void showToast(String text) {
		if (toast == null)
			return;
		toast.setText(text);
		toast.animate().cancel();
		toast.setVisibility(View.VISIBLE);
		toast.setAlpha(1f);
		toast.animate().alpha(0f).setStartDelay(1400).setDuration(400)
				.withEndAction(() -> toast.setVisibility(View.GONE)).start();
	}

	/* ---- layout ---- */

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		// Keep keyboard/gamepad focus on the game window; touches still reach this screen.
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
				| WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

		final int pad = dp(6);
		final var root = new LinearLayout(getContext());
		root.setOrientation(LinearLayout.VERTICAL);
		root.setBackground(new HexBackground(ds.T, dp(34)));
		root.setPadding(pad, pad, pad, pad);

		buildStatus(root);
		buildDeckHeader(root); // right under the status bar, where the eye lands when looking down
		buildContent(root);
		buildActions(root);
		buildDeckPanel(root);
		buildBottomBar(root);

		final var frame = new FrameLayout(getContext());
		frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		buildOverlays(frame);
		navRing = new View(getContext());
		final var ring = new HudDrawable();
		ring.setCornerRadius(dp(4));
		ring.setStroke(dp(3), ds.T.highlight);
		navRing.setBackground(ring);
		navRing.setVisibility(View.GONE);
		frame.addView(navRing, new FrameLayout.LayoutParams(0, 0));
		navFrame = frame;
		buildKeyboard(frame);
		frame.getViewTreeObserver().addOnGlobalLayoutListener(this::onLaidOut);
		frame.getViewTreeObserver().addOnScrollChangedListener(this::updateRing);
		setContentView(frame);

		bindCard(true);
		bindControls();
		bindTabs();
	}

	void buildContent(LinearLayout root) {
		final int pad = dp(10);
		final var content = new FrameLayout(getContext());
		contentFrame = content;
		content.setBackground(panelBg());
		content.setPadding(pad, pad, pad, pad);
		final var fill = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);

		/* card */
		final var card = new LinearLayout(getContext());
		card.setOrientation(LinearLayout.HORIZONTAL);
		final var imageFrame = new FrameLayout(getContext());
		image = new ImageView(getContext());
		image.setScaleType(ImageView.ScaleType.FIT_CENTER);
		image.setAdjustViewBounds(true);
		// Long press the art for the full resolution picture
		image.setOnLongClickListener(v -> {
			openViewer();
			return true;
		});
		image.setOnClickListener(v -> openViewer());
		imageFrame.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		placeholder = label(16, ds.T.text);
		placeholder.setTypeface(uiBold());
		placeholder.setGravity(Gravity.CENTER);
		placeholder.setText("Select a card to see its details");
		imageFrame.addView(placeholder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		card.addView(imageFrame, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.42f));
		final var info = new LinearLayout(getContext());
		cardInfoColumn = info;
		info.setOrientation(LinearLayout.VERTICAL);
		info.setPadding(dp(14), 0, 0, 0);
		name = label(21, ds.T.text);
		name.setTypeface(uiBold());
		name.setShadowLayer(dp(3), 0, dp(1), Color.argb(200, 0, 0, 0));
		details = label(13, ds.T.accent);
		details.setPadding(0, dp(4), 0, dp(8));
		text = label(15, ds.T.text);
		text.setLineSpacing(dp(2), 1f);
		// Xyz materials, above the effect text and scrolling with it
		materials = label(14, ds.T.highlight);
		materials.setTypeface(uiBold());
		materials.setPadding(0, 0, 0, dp(6));
		materials.setVisibility(View.GONE);
		cardTextColumn = new LinearLayout(getContext());
		cardTextColumn.setOrientation(LinearLayout.VERTICAL);
		cardTextColumn.addView(materials);
		cardTextColumn.addView(text);
		textScroll = new ScrollView(getContext());
		textScroll.setVerticalFadingEdgeEnabled(true); // a cut line fades out: there is more to scroll to
		textScroll.setFadingEdgeLength(dp(18));
		textScroll.addView(cardTextColumn);
		textScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
			if (r - l != or - ol || b - t != ob - ot)
				textScroll.post(this::fitCardText); // e.g. the card's action buttons took some room
		});
		info.addView(name);
		info.addView(details);
		info.addView(textScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		card.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.58f));
		cardView = card;
		content.addView(card, fill);

		/* log / chat */
		list = new ListView(getContext());
		list.setDivider(null);
		list.setStackFromBottom(true);
		list.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
		lineAdapter = new LineAdapter();
		list.setAdapter(lineAdapter);
		content.addView(list, new FrameLayout.LayoutParams(fill));
		chatBar = button("\u270E  Write a message", 15, false, false, true, null,
				() -> callNative(EpNativeActivity::dualScreenChat));
		content.addView(chatBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

		/* deck / banlist picker */
		picker = new ListView(getContext());
		picker.setDivider(null);
		itemAdapter = new ItemAdapter();
		picker.setAdapter(itemAdapter);
		picker.setOnItemClickListener((parent, view, position, id) -> onPick(itemAdapter.getItem(position)));
		content.addView(picker, new FrameLayout.LayoutParams(fill));

		/* deck editor grids: search results and the deck itself */
		gridScroll = new ScrollView(getContext());
		gridBox = new LinearLayout(getContext());
		gridBox.setOrientation(LinearLayout.VERTICAL);
		gridScroll.addView(gridBox);
		content.addView(gridScroll, new FrameLayout.LayoutParams(fill));

		/* the question screen: whatever the game asks (card picks, yes/no, options) takes the whole area */
		cardsPanel = new LinearLayout(getContext());
		cardsPanel.setOrientation(LinearLayout.VERTICAL);
		cardsTitle = label(17, ds.T.highlight);
		cardsTitle.setTypeface(uiBold());
		cardsTitle.setMaxLines(3);
		cardsTitle.setEllipsize(TextUtils.TruncateAt.END);
		final var cardsHeader = new LinearLayout(getContext());
		cardsHeader.setOrientation(LinearLayout.HORIZONTAL);
		cardsHeader.setGravity(Gravity.CENTER_VERTICAL);
		cardsHeader.addView(cardsTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		cardsClose = new FrameLayout(getContext());
		cardsHeader.addView(cardsClose, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
		cardsPanel.addView(cardsHeader, matchWrap(0));
		choiceSub = label(12, ds.T.subtle);
		cardsPanel.addView(choiceSub, matchWrap(dp(2)));
		// card pictures, filling the width
		choiceCardsScroll = new ScrollView(getContext());
		choiceCardsScroll.setFillViewport(true);
		cardsFlow = new TileGrid(getContext(), dp(6), dp(84));
		cardsFlow.setPadding(0, dp(6), 0, dp(6));
		choiceCardsScroll.addView(cardsFlow);
		cardsPanel.addView(choiceCardsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		// or the question itself, big, with long option lists stacked under it
		choiceTextScroll = new ScrollView(getContext());
		choiceTextScroll.setFillViewport(true);
		final var choiceBody = new LinearLayout(getContext());
		choiceBody.setOrientation(LinearLayout.VERTICAL);
		choiceBody.setGravity(Gravity.CENTER_VERTICAL);
		choiceText = label(20, ds.T.text);
		choiceText.setTypeface(uiBold());
		choiceText.setGravity(Gravity.CENTER);
		choiceText.setLineSpacing(dp(2), 1f);
		choiceBody.addView(choiceText, matchWrap(0));
		choiceOptions = new LinearLayout(getContext());
		choiceOptions.setOrientation(LinearLayout.VERTICAL);
		choiceBody.addView(choiceOptions, matchWrap(dp(10)));
		choiceTextScroll.addView(choiceBody, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT));
		cardsPanel.addView(choiceTextScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		cardsDetail = label(13, ds.T.text);
		cardsDetail.setMaxLines(4);
		cardsDetail.setEllipsize(TextUtils.TruncateAt.END);
		cardsDetail.setVisibility(View.GONE);
		cardsPanel.addView(cardsDetail, matchWrap(dp(4)));
		// answers: one row of equal, wide buttons along the bottom
		cardsButtons = new LinearLayout(getContext());
		cardsButtons.setOrientation(LinearLayout.HORIZONTAL);
		cardsPanel.addView(cardsButtons, matchWrap(dp(6)));
		content.addView(cardsPanel, new FrameLayout.LayoutParams(fill));

		/* main menu home */
		homeView = new ScrollView(getContext());
		final var home = new LinearLayout(getContext());
		home.setOrientation(LinearLayout.VERTICAL);
		home.setGravity(Gravity.CENTER_HORIZONTAL);
		home.setPadding(0, dp(8), 0, dp(8));
		final var title = label(30, ds.T.highlight);
		title.setTypeface(uiBold());
		title.setText("EDOPro DS");
		title.setGravity(Gravity.CENTER);
		title.setShadowLayer(dp(6), 0, 0, ds.T.glowA);
		home.addView(title);
		final var subtitle = label(13, ds.T.subtle);
		subtitle.setText("Choose a mode to begin");
		subtitle.setGravity(Gravity.CENTER);
		home.addView(subtitle, matchWrap(dp(2)));
		homeFlow = new FlowLayout(getContext(), dp(10));
		home.addView(homeFlow, matchWrap(dp(16)));
		final var tips = label(13, ds.T.subtle);
		tips.setGravity(Gravity.CENTER);
		tips.setLineSpacing(dp(3), 1f);
		tips.setText("Press and hold a card's artwork to view it full size.\n"
				+ "When playing older decks against the AI, set the banlist to N/A.\n"
				+ "Deck edits can't be undone. Save often; unsaved decks are marked UNSAVED.");
		home.addView(tips, matchWrap(dp(18)));
		homeView.addView(home);
		content.addView(homeView, new FrameLayout.LayoutParams(fill));

		/* Settings: this screen's look (theme, buttons) first, then the game's own settings */
		themesView = new ScrollView(getContext()); // kept for older references, never shown
		themesList = new LinearLayout(getContext());
		themesList.setOrientation(LinearLayout.VERTICAL);
		settingsView = new ScrollView(getContext());
		final var settingsBody = new LinearLayout(getContext());
		settingsBody.setOrientation(LinearLayout.VERTICAL);
		settingsBody.addView(themesList);
		settingsList = new LinearLayout(getContext());
		settingsList.setOrientation(LinearLayout.VERTICAL);
		settingsList.setPadding(dp(2), 0, dp(2), dp(12));
		settingsBody.addView(settingsList, matchWrap(dp(10)));
		settingsView.addView(settingsBody);
		content.addView(settingsView, new FrameLayout.LayoutParams(fill));
		buildThemes();

		// tiny line saying what the game waits for: lets a photo of a stuck screen explain itself
		debugLine = label(10, ds.T.subtle);
		debugLine.setVisibility(View.GONE);
		content.addView(debugLine, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

		final var contentLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
		contentLp.topMargin = dp(6);
		root.addView(content, contentLp);
	}

	void buildBottomBar(LinearLayout root) {
		final var bottom = new LinearLayout(getContext());
		bottom.setOrientation(LinearLayout.HORIZONTAL);
		bottom.setGravity(Gravity.CENTER_VERTICAL);
		final var segment = new LinearLayout(getContext());
		segment.setOrientation(LinearLayout.HORIZONTAL);
		segment.setBackground(panelBg());
		segment.setPadding(dp(3), dp(3), dp(3), dp(3));
		for (int i = 0; i < 3; i++) {
			final int which = i;
			final var t = label(14, ds.T.subtle);
			t.setTypeface(uiBold());
			t.setGravity(Gravity.CENTER);
			t.setPadding(dp(8), dp(7), dp(8), dp(7));
			t.setOnClickListener(v -> {
				final boolean right = which > ds.tab;
				ds.tab = which;
				pickerKind = 0;
				lastKey = null;
				bindControls();
				for (int k = 0; k < contentFrame.getChildCount(); k++) {
					final View child = contentFrame.getChildAt(k);
					if (child.getVisibility() == View.VISIBLE && child != debugLine)
						Fx.slideIn(child, right);
				}
			});
			tabs[i] = t;
			segment.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		}
		// the button hints sit inside the same bar, after the tabs
		legend = new LinearLayout(getContext());
		legend.setOrientation(LinearLayout.HORIZONTAL);
		legend.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
		legend.setPadding(dp(4), 0, dp(6), 0);
		segment.addView(legend, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
		segment.setGravity(Gravity.CENTER_VERTICAL);
		bottom.addView(segment, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		root.addView(bottom, matchWrap(dp(6)));
	}

	void buildOverlays(FrameLayout frame) {
		final int pad = dp(10);
		flashView = label(40, Color.WHITE);
		flashView.setTypeface(uiBold());
		flashView.setGravity(Gravity.CENTER);
		flashView.setVisibility(View.GONE);
		frame.addView(flashView, new FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER));
		toast = label(15, ds.T.onHighlight);
		toast.setTypeface(uiBold());
		toast.setPadding(dp(14), dp(8), dp(14), dp(8));
		final var tb = new HudDrawable();
		tb.setColor(ds.T.highlight);
		tb.setCornerRadius(dp(3));
		toast.setBackground(tb);
		toast.setVisibility(View.GONE);
		frame.addView(toast, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
		// full view: the picture at its own resolution on the left, the whole text on the right
		viewer = new FrameLayout(getContext());
		viewer.setBackgroundColor(Color.argb(245, 0, 0, 0));
		viewer.setVisibility(View.GONE);
		viewer.setPadding(pad, pad, pad, pad);
		viewer.setOnClickListener(v -> closeViewer());
		final var viewerRow = new LinearLayout(getContext());
		viewerRow.setOrientation(LinearLayout.HORIZONTAL);
		viewerImage = new ImageView(getContext());
		viewerImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
		viewerImage.setOnClickListener(v -> closeViewer());
		viewerRow.addView(viewerImage, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.47f));
		final var textCol = new LinearLayout(getContext());
		textCol.setOrientation(LinearLayout.VERTICAL);
		textCol.setPadding(dp(14), dp(4), dp(4), dp(4));
		viewerName = label(22, ds.T.text);
		viewerName.setTypeface(uiBold());
		textCol.addView(viewerName);
		viewerDetails = label(14, ds.T.accent);
		viewerDetails.setPadding(0, dp(4), 0, dp(10));
		textCol.addView(viewerDetails);
		viewerScroll = new ScrollView(getContext());
		viewerText = label(17, ds.T.text);
		viewerText.setLineSpacing(dp(3), 1f);
		viewerScroll.addView(viewerText);
		textCol.addView(viewerScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		final var hint = label(12, ds.T.subtle);
		hint.setText("Tap the card to close");
		textCol.addView(hint, matchWrap(dp(6)));
		viewerRow.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.53f));
		viewer.addView(viewerRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		frame.addView(viewer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
	}

	/* ---- overlays ---- */

	/** Long press on any card: full view of the card currently shown. */
	void openViewerFor(int code) {
		if (code == ds.cardCode && ds.cardCode != 0) {
			openViewer();
		} else {
			viewerWanted = code; // the game sends its data first, see bindCard
		}
	}

	void openViewer() {
		viewerWanted = 0;
		if (ds.cardCode == 0)
			return;
		final byte[] data = ds.cardImageBytes;
		viewerImage.setImageBitmap(ds.cardImage);
		if (data != null) {
			// the downloaded file at its own resolution, decoded off the UI thread
			final int code = ds.cardCode;
			ds.decoder.execute(() -> {
				final Bitmap full = decode(data, 4096);
				ds.ui.post(() -> {
					if (full != null && code == ds.cardCode && viewer.getVisibility() == View.VISIBLE)
						viewerImage.setImageBitmap(full);
				});
			});
		}
		fillViewerText();
		viewerScroll.scrollTo(0, 0);
		if (viewer.getVisibility() == View.VISIBLE)
			return;
		ds.viewerOpen = true;
		viewer.setVisibility(View.VISIBLE);
		viewer.setAlpha(0f);
		viewerImage.setScaleX(0.9f);
		viewerImage.setScaleY(0.9f);
		viewer.animate().alpha(1f).setDuration(150).start();
		viewerImage.animate().scaleX(1f).scaleY(1f).setDuration(180).start();
	}

	void fillViewerText() {
		viewerName.setText(ds.cardName);
		final var sb = new StringBuilder();
		// type line and stats only: the archetype and passcode lines are left out
		for (String s : new String[]{ds.cardInfo, ds.cardData}) {
			if (s.isEmpty())
				continue;
			if (sb.length() > 0)
				sb.append('\n');
			sb.append(s);
		}
		viewerDetails.setText(sb);
		viewerDetails.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
		final String mats = ds.materialsLine();
		viewerText.setText(mats.isEmpty() ? ds.cardText : mats + "\n\n" + ds.cardText);
	}

	void closeViewer() {
		ds.viewerOpen = false;
		viewer.animate().alpha(0f).setDuration(120).withEndAction(() -> {
			viewer.setVisibility(View.GONE);
			viewerImage.setImageBitmap(null);
		}).start();
	}

	/** Briefly shows which controller button the game received. */
	void flash(String which) {
		if (flashView == null)
			return;
		flashView.setText(which);
		flashView.setTextSize(TypedValue.COMPLEX_UNIT_SP, which.length() > 1 ? 16 : 40);
		flashView.setBackground(glyph(which).getBackground());
		flashView.animate().cancel();
		flashView.setVisibility(View.VISIBLE);
		flashView.setAlpha(0.95f);
		flashView.setScaleX(1f);
		flashView.setScaleY(1f);
		flashView.animate().alpha(0f).scaleX(1.4f).scaleY(1.4f).setStartDelay(150).setDuration(350)
				.withEndAction(() -> flashView.setVisibility(View.GONE)).start();
	}

	/* ---- binding ---- */

	void bindCard(boolean changed) {
		if (image == null)
			return;
		image.setImageBitmap(ds.cardImage);
		if (changed && ds.cardImage != null) {
			image.setAlpha(0f);
			image.animate().alpha(1f).setDuration(160).start();
		}
		final boolean empty = ds.cardImage == null && ds.cardCode == 0;
		placeholder.setVisibility(empty ? View.VISIBLE : View.GONE);
		// no card yet: the hint sits in the middle of the whole panel
		if (cardInfoColumn != null) {
			cardInfoColumn.setVisibility(empty ? View.GONE : View.VISIBLE);
			final var lp = (LinearLayout.LayoutParams) ((View) placeholder.getParent()).getLayoutParams();
			lp.weight = empty ? 1f : 0.42f;
			((View) placeholder.getParent()).setLayoutParams(lp);
		}
		name.setText(ds.cardName);
		final var sb = new StringBuilder();
		// type line and stats only: the archetype and passcode lines are left out
		for (String s : new String[]{ds.cardInfo, ds.cardData}) {
			if (s.isEmpty())
				continue;
			if (sb.length() > 0)
				sb.append('\n');
			sb.append(s);
		}
		details.setText(sb);
		details.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
		text.setText(ds.cardText);
		bindMaterials();
		if (changed)
			textScroll.scrollTo(0, 0);
		if (viewerWanted != 0 && viewerWanted == ds.cardCode) {
			openViewer();
		} else if (viewer != null && viewer.getVisibility() == View.VISIBLE && changed) {
			openViewer(); // another card while the full view is open: follow it
		} else if (viewer != null && viewer.getVisibility() == View.VISIBLE && ds.cardImage != null && viewerImage.getDrawable() == null) {
			viewerImage.setImageBitmap(ds.cardImage);
		}
		if (ds.mode.equals("deck") && status != null) {
			lastKey = null; // the add/remove strip shows the card's name
			bindControls();
		}
		refreshCardsDetail();
	}

	void bindMaterials() {
		if (materials == null)
			return;
		final String line = ds.materialsLine();
		materials.setText(line);
		materials.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
		textScroll.post(this::fitCardText);
	}

	private String fittedFor = "";

	/** Makes the card text a little smaller when that's what it takes to show all of it; longer texts scroll. */
	void fitCardText() {
		final int w = textScroll.getWidth(), h = textScroll.getHeight();
		if (w <= 0 || h <= 0)
			return;
		final String key = w + "x" + h + materials.getText() + "|" + text.getText();
		if (key.equals(fittedFor))
			return;
		fittedFor = key;
		for (float sp = 15f; sp >= 12f; sp -= 0.5f) {
			text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
			cardTextColumn.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
					View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
			if (cardTextColumn.getMeasuredHeight() <= h)
				break;
		}
	}

	String[] tabNames() {
		switch (ds.mode) {
			case "deck": return new String[]{"Main", "Search", "Deck"};
			case "menu": return new String[]{"Home", "Settings", ""};
			default: return new String[]{"Card", "Duel log", "Chat"};
		}
	}

	void bindLists() {
		if (lineAdapter == null)
			return;
		lineAdapter.notifyDataSetChanged();
	}

	void bindTabs() {
		if (cardView == null)
			return;
		final boolean deck = ds.mode.equals("deck"), menu = ds.mode.equals("menu");
		final boolean showPicker = deck && pickerKind != 0;
		final boolean showCard = !menu && ds.tab == 0 && !showPicker;
		final boolean showSettings = menu && ds.tab == 1;
		final boolean showLines = !deck && !menu && ds.tab != 0;
		final boolean showGrid = deck && ds.tab != 0 && !showPicker;
		// (the picker replaces whatever tab is showing)
		final boolean cards = choiceActive;
		cardsPanel.setVisibility(cards ? View.VISIBLE : View.GONE);
		gridScroll.setVisibility(showGrid && !cards ? View.VISIBLE : View.GONE);
		cardView.setVisibility(showCard && !cards ? View.VISIBLE : View.GONE);
		list.setVisibility(showLines && !cards ? View.VISIBLE : View.GONE);
		picker.setVisibility(showPicker && !cards ? View.VISIBLE : View.GONE);
		homeView.setVisibility(menu && ds.tab == 0 && !cards ? View.VISIBLE : View.GONE);
		themesView.setVisibility(View.GONE);
		settingsView.setVisibility(showSettings && !cards ? View.VISIBLE : View.GONE);
		if (showSettings && !ds.settingsRaw.equals(settingsBuilt))
			buildSettings();
		if (showLines)
			lineAdapter.setLines(ds.tab == 2 ? ds.chat : ds.log);
		// chat: a box to type into, pinned under the messages
		final boolean chatting = showLines && ds.tab == 2 && !cards;
		chatBar.setVisibility(chatting ? View.VISIBLE : View.GONE);
		list.setPadding(0, 0, 0, chatting ? dp(56) : 0);
		list.setClipToPadding(false);
		if (showPicker) {
			if (pickerKind == 3) {
				final var types = new ArrayList<Item>();
				for (Item it : ds.cardTypes)
					if (it.index > 0)
						types.add(it);
				itemAdapter.setItems(types);
			} else if (pickerKind >= 4 && pickerKind <= 6) {
				// the game's list as is; its first entry ("All") clears the filter
				final List<Item> src = pickerKind == 4 ? ds.subTypes : pickerKind == 5 ? ds.races : ds.attributes;
				final var items = new ArrayList<Item>();
				for (Item it : src) {
					final var copy = new Item();
					copy.index = it.index;
					copy.selected = it.selected;
					copy.name = it.index == 0 ? "Any" : it.name;
					items.add(copy);
				}
				itemAdapter.setItems(items);
			} else if (pickerKind == 7) {
				final var levels = new ArrayList<Item>();
				for (int lv = 0; lv <= 13; lv++) {
					final var it = new Item();
					it.index = lv;
					it.name = lv == 0 ? "Any level / rank" : "\u2605 " + lv;
					it.selected = String.valueOf(lv).equals(ds.starValue) || (lv == 0 && (ds.starValue == null || ds.starValue.isEmpty()));
					levels.add(it);
				}
				itemAdapter.setItems(levels);
			} else {
				itemAdapter.setItems(pickerKind == 1 ? ds.decks : ds.banlists);
			}
			for (int i = 0; i < itemAdapter.getCount(); i++)
				if (itemAdapter.getItem(i).selected)
					picker.setSelection(Math.max(0, i - 2));
		}
		final String[] names = tabNames();
		if (ds.tab >= ds.tabCount())
			ds.tab = 0;
		for (int i = 0; i < 3; i++) {
			final boolean on = i == ds.tab;
			tabs[i].setVisibility(i < ds.tabCount() ? View.VISIBLE : View.GONE);
			tabs[i].setText(names[i]);
			tabs[i].setTextColor(on ? ds.T.btnText : ds.T.subtle);
			if (on) {
				final var bg = new HudDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ds.T.btnTop, ds.T.btnBottom});
				bg.setCornerRadius(dp(3));
				bg.setStroke(dp(1), ds.T.btnEdge);
				tabs[i].setBackground(bg);
			} else {
				tabs[i].setBackground(null);
			}
		}
	}

	void bindControls() {
		try {
			bindControlsInner();
			bindError = "";
		} catch (RuntimeException e) {
			bindError = e.toString();
			lastKey = "";
		}
		if (debugLine != null) {
			final String d = (ds.debugText + (bindError.isEmpty() ? "" : "  ERR " + bindError)).trim();
			debugLine.setText(d);
			debugLine.setVisibility(d.isEmpty() ? View.GONE : View.VISIBLE);
		}
	}

	void bindControlsInner() {
		if (status == null)
			return;
		// Rebuild only when something visible changed (snapshots repeat a lot).
		final var key = new StringBuilder(ds.mode).append('|').append(ds.controller).append('|').append(ds.panelShown)
				.append('|').append(ds.lpSelf).append('|').append(ds.lpOpp).append('|').append(ds.turn).append('|')
				.append(ds.nameSelf).append('|').append(ds.nameOpp).append('|').append(ds.prompts).append('|').append(pendingDeck).append(pendingExit);
		for (Control c : ds.controls)
			key.append('|').append(c.index).append(',').append(c.role).append(',').append(c.flags).append(',').append(c.label);
		for (List<Item> l : java.util.Arrays.asList(ds.decks, ds.banlists, ds.cardTypes))
			for (Item it : l)
				key.append('|').append(it.selected ? '*' : ' ').append(it.name);
		key.append("|T").append(ds.tab).append(pickerKind).append(deckMoreOpen).append(ds.resultCount);
		for (List<Item> l : List.of(ds.cardTypes, ds.subTypes, ds.races, ds.attributes))
			for (Item it : l)
				if (it.selected)
					key.append('|').append(it.index).append(it.name);
		key.append("|S").append(ds.starValue).append(ds.subTypes.size()).append(ds.races.size());
		for (int[] dc : ds.deckCards)
			key.append(',').append(dc[0]).append(':').append(dc[1]);
		for (Integer r : ds.results)
			key.append(';').append(r);
		key.append("|L").append(ds.cardListKind).append(ds.cardListTitle).append(ds.fieldCancel).append(ds.sorting).append(ds.settingsRaw.hashCode()).append("|P").append(ds.turnPlayer);
		for (CardEntry c : ds.cardList)
			key.append('|').append(c.code).append(c.selected ? '*' : ' ').append(c.order).append('o').append(c.ops);
		key.append("|B").append(ds.backLabel).append(ds.cardOps);
		if (ds.deckInfo != null)
			key.append("|D").append(ds.deckInfo.editName).append(ds.deckInfo.name).append(ds.deckInfo.dirty).append(ds.deckInfo.main).append(',').append(ds.deckInfo.extra)
					.append(',').append(ds.deckInfo.side).append(ds.deckInfo.banlist);
		if (ds.cardState != null)
			key.append("|C").append(ds.cardState.code).append(',').append(ds.cardState.inMain + ds.cardState.inExtra)
					.append(',').append(ds.cardState.inSide).append(',').append(ds.cardState.limit).append(ds.cardState.canAdd);
		ds.pickerOpen = pickerKind != 0;
		ds.confirmOpen = pendingDeck >= 0 || pendingExit;
		ds.dirtyEditing = ds.mode.equals("deck") && ds.deckInfo != null && ds.deckInfo.dirty;
		if (!ds.mode.equals("deck"))
			pendingExit = false;
		if (key.toString().equals(lastKey))
			return;
		lastKey = key.toString();

		final boolean duel = ds.mode.equals("duel"), deck = ds.mode.equals("deck"), side = ds.mode.equals("side");
		final List<Control> phases = new ArrayList<>(), actions = new ArrayList<>(), asks = new ArrayList<>(),
				duelExtras = new ArrayList<>(), deckTools = new ArrayList<>(), menu = new ArrayList<>();
		for (Control c : ds.controls) {
			switch (c.group) {
				case G_PHASE: phases.add(c); break;
				case G_ACTION: actions.add(c); break;
				case G_PROMPT: asks.add(c); break;
				case G_DUEL: duelExtras.add(c); break;
				case G_DECK: deckTools.add(c); break;
				case G_MENU: menu.add(c); break;
				default: break;
			}
		}

		// Priority mode: while the game asks something (a card choice, a yes/no, an option) it gets
		// the whole area and everything else steps aside until it's answered.
		bindChoice(asks);
		final boolean choosing = choiceActive;
		final boolean asking = choiceActive;
		bindDuel(duel, choosing, asking, phases, actions, asks, duelExtras);
		bindDeck(deck || side, deckTools);
		bindMenu(menu);
		legendActions = !actions.isEmpty();
		bindLegend();
		bindTabs();
	}

	private boolean legendActions = false;

	void bindLegend() {
		final boolean cardActions = legendActions;
		legend.removeAllViews();
		if (!ds.controller)
			return;
		if (navOn) {
			addLegend("\u271A", "Move");
			addLegend("A", "Select");
			addLegend("X", "Details");
			addLegend("B", ds.backLabel.isEmpty() ? "Field" : ds.backLabel);
		} else if (choiceActive || cardActions) {
			// a question or card actions are open: A confirms, B cancels
			addLegend("A", "Confirm");
			addLegend("B", "Cancel");
			addLegend("\u271A", "Buttons");
			addLegend("L2 R2", "Tabs");
		} else {
			addLegend("A", "Select");
			addLegend("B", ds.mode.equals("deck") ? "Add/Remove" : "Back");
			addLegend("\u271A", "Buttons");
			addLegend("L2 R2", "Tabs");
		}
	}

	void addLegend(String which, String what) {
		final var g = glyph(which);
		((LinearLayout.LayoutParams) g.getLayoutParams()).leftMargin = dp(8);
		legend.addView(g);
		final var t = label(11, ds.T.subtle);
		t.setText(what);
		t.setPadding(dp(5), 0, 0, 0);
		legend.addView(t);
	}
}

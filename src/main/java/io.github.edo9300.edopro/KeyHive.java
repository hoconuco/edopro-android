package io.github.edo9300.edopro;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

/** The keys of the companion's keyboard: their places, touches, D-pad moves and light effects. */
final class KeyHive extends ViewGroup {
	/** One key. Its place never changes; what it types does (letters, capitals, symbols). */
	static final class Key extends TextView {
		final int row, col;
		final KeyDrawable shape;
		String id = "";
		private View badge = null; // the controller button that does the same

		Key(Context c, int row, int col, KeyDrawable shape) {
			super(c);
			this.row = row;
			this.col = col;
			this.shape = shape;
			setBackground(shape);
			setGravity(Gravity.CENTER);
			setIncludeFontPadding(false);
			setSingleLine(true);
		}

		private boolean iconOnly = false;

		/** Just a picture: drawn in the middle, without the empty text line below it. */
		void setIconOnly() {
			iconOnly = true;
			invalidate();
		}

		void setBadge(View b) {
			badge = b;
			if (b != null) {
				b.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
						MeasureSpec.makeMeasureSpec(b.getLayoutParams().height, MeasureSpec.EXACTLY));
				final int w = Math.max(b.getMeasuredWidth(), b.getMeasuredHeight());
				b.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
						MeasureSpec.makeMeasureSpec(b.getMeasuredHeight(), MeasureSpec.EXACTLY));
				b.layout(0, 0, w, b.getMeasuredHeight());
			}
			place();
			invalidate();
		}

		private static final float SCALE = 0.78f;

		/** The label makes room for the badge: beside it on the long keys, above it on the hexagons. */
		void place() {
			if (badge == null)
				setPadding(0, 0, 0, 0);
			else if (shape.wide)
				setPadding(Math.round(badge.getWidth() * SCALE + getHeight() * 0.12f), 0, 0, 0);
			else
				setPadding(0, 0, 0, Math.round(badge.getHeight() * SCALE));
		}

		@Override
		protected void onSizeChanged(int w, int h, int ow, int oh) {
			super.onSizeChanged(w, h, ow, oh);
			if (badge != null)
				post(this::place);
		}

		@Override
		protected void onDraw(Canvas canvas) {
			final var icon = iconOnly ? getCompoundDrawables()[1] : null;
			if (icon != null) {
				canvas.save();
				canvas.translate((getWidth() - icon.getBounds().width()) / 2f, (getHeight() - icon.getBounds().height()) / 2f);
				icon.draw(canvas);
				canvas.restore();
			} else
				super.onDraw(canvas);
			if (badge == null)
				return;
			final float bw = badge.getWidth() * SCALE, bh = badge.getHeight() * SCALE;
			canvas.save();
			if (shape.wide)
				canvas.translate(getHeight() * 0.21f, (getHeight() - bh) / 2);
			else
				canvas.translate((getWidth() - bw) / 2, getHeight() * 0.71f - bh / 2);
			canvas.scale(SCALE, SCALE);
			badge.draw(canvas);
			canvas.restore();
		}
	}

	private KeyGeometry geometry = null;
	private float wantX = -1; // the column a trip through the wide bottom row started from

	KeyHive(Context c) {
		super(c);
		setClipChildren(false);
	}

	Key key(int row, int col) {
		for (int i = 0; i < getChildCount(); i++) {
			final Key k = (Key) getChildAt(i);
			if (k.row == row && k.col == col)
				return k;
		}
		return null;
	}

	@Override
	protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
		final int w = MeasureSpec.getSize(widthMeasureSpec), h = MeasureSpec.getSize(heightMeasureSpec);
		setMeasuredDimension(w, h);
		if (w <= 0 || h <= 0)
			return;
		geometry = new KeyGeometry(w, h, getResources().getDisplayMetrics().density);
		for (int i = 0; i < getChildCount(); i++) {
			final Key k = (Key) getChildAt(i);
			final float[] r = geometry.rect(k.row, k.col);
			final float size = geometry.keyW * (k.length() > 1 ? 0.24f : k.id.equals("\u25C0") || k.id.equals("\u25B6") ? 0.24f : 0.36f);
			if (Math.abs(k.getTextSize() - size) > 0.5f)
				k.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
			k.measure(MeasureSpec.makeMeasureSpec(Math.round(r[2]) - Math.round(r[0]), MeasureSpec.EXACTLY),
					MeasureSpec.makeMeasureSpec(Math.round(r[3]) - Math.round(r[1]), MeasureSpec.EXACTLY));
		}
	}

	@Override
	protected void onLayout(boolean changed, int l, int t, int r, int b) {
		if (geometry == null)
			return;
		for (int i = 0; i < getChildCount(); i++) {
			final Key k = (Key) getChildAt(i);
			final float[] at = geometry.rect(k.row, k.col);
			k.layout(Math.round(at[0]), Math.round(at[1]), Math.round(at[2]), Math.round(at[3]));
		}
	}

	/* ---- D-pad ---- */

	private static float centerX(View v) {
		return (v.getLeft() + v.getRight()) / 2f;
	}

	/** The next key in a direction. Rows continue at their other end, the top row at the bottom one. */
	Key next(Key from, String dir) {
		final boolean bottom = from.row == KeyGeometry.HEX_ROWS;
		if (dir.equals("left") || dir.equals("right")) {
			wantX = -1;
			final int n = bottom ? KeyGeometry.BOTTOM.length : KeyGeometry.COLS;
			return key(from.row, (from.col + (dir.equals("left") ? n - 1 : 1)) % n);
		}
		final boolean down = dir.equals("down");
		final int col = bottom ? -1 : KeyGeometry.columnFrom(from.row, from.col, down);
		if (col >= 0) {
			wantX = -1;
			return key(from.row + (down ? 1 : -1), col);
		}
		// into or out of the bottom row: the closest key, going back up to the column it came from
		final int row = bottom ? (down ? 0 : KeyGeometry.HEX_ROWS - 1) : KeyGeometry.HEX_ROWS;
		final float x = bottom && wantX >= 0 ? wantX : centerX(from);
		wantX = bottom ? -1 : x;
		Key best = from;
		float bestScore = Float.MAX_VALUE;
		for (int i = 0; i < getChildCount(); i++) {
			final Key k = (Key) getChildAt(i);
			if (k.row != row)
				continue;
			final float score = Math.max(0, Math.abs(centerX(k) - x) - (bottom ? 0 : k.getWidth() / 2f));
			if (score < bestScore) {
				bestScore = score;
				best = k;
			}
		}
		return best;
	}

	/* ---- touch ---- */

	private Key touched = null;
	private int pointer = -1;
	private boolean repeated = false;
	private final Runnable repeat = new Runnable() {
		@Override
		public void run() {
			if (touched == null)
				return;
			repeated = true;
			touched.performClick();
			postDelayed(this, 60);
		}
	};

	/** The key whose hexagon the point is in; between keys and at the edges the closest one. */
	private Key at(float x, float y) {
		Key best = null;
		float bestScore = Float.MAX_VALUE;
		for (int i = 0; i < getChildCount(); i++) {
			final Key k = (Key) getChildAt(i);
			final float dx = Math.abs(x - centerX(k)) / (k.getWidth() / 2f);
			final float dy = Math.abs(y - (k.getTop() + k.getBottom()) / 2f);
			final float half = k.getHeight() / 2f;
			final float score = k.shape.wide || geometry == null ? Math.max(dx, dy / half)
					: Math.max(dx, (dy + geometry.point * Math.min(dx, 1)) / half);
			if (score < bestScore) {
				bestScore = score;
				best = k;
			}
		}
		return bestScore < 1.4f ? best : null;
	}

	private void hold(Key k) {
		if (touched == k)
			return;
		removeCallbacks(repeat);
		if (touched != null)
			touched.shape.setHeld(false);
		touched = k;
		repeated = false;
		if (k == null)
			return;
		k.shape.setHeld(true);
		if (k.id.equals("\u232B") || k.id.equals("\u25C0") || k.id.equals("\u25B6"))
			postDelayed(repeat, 420); // delete and the arrows repeat while held
	}

	private void release(boolean type) {
		final Key k = touched;
		final boolean done = repeated;
		hold(null);
		if (type && k != null && !done)
			k.performClick();
	}

	@Override
	public boolean onInterceptTouchEvent(MotionEvent e) {
		return true; // the keys' corners overlap: this view decides which one is meant
	}

	@SuppressLint("ClickableViewAccessibility")
	@Override
	public boolean onTouchEvent(MotionEvent e) {
		switch (e.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
			case MotionEvent.ACTION_POINTER_DOWN: {
				release(true); // typing fast, the next finger lands before the last one lifts
				final int i = e.getActionIndex();
				pointer = e.getPointerId(i);
				hold(at(e.getX(i), e.getY(i)));
				break;
			}
			case MotionEvent.ACTION_MOVE: {
				final int i = e.findPointerIndex(pointer);
				if (i >= 0 && !repeated)
					hold(at(e.getX(i), e.getY(i)));
				break;
			}
			case MotionEvent.ACTION_UP:
			case MotionEvent.ACTION_POINTER_UP:
				if (e.getPointerId(e.getActionIndex()) == pointer) {
					release(true);
					pointer = -1;
				}
				break;
			case MotionEvent.ACTION_CANCEL:
				release(false);
				pointer = -1;
				break;
			default:
				break;
		}
		return true;
	}

	@Override
	protected void onDetachedFromWindow() {
		release(false);
		super.onDetachedFromWindow();
	}

	/* ---- effects: only looks, keys work from the first moment ---- */

	private float distance(Key a, Key b) {
		return (float) Math.hypot(centerX(a) - centerX(b),
				(a.getTop() + a.getBottom() - b.getTop() - b.getBottom()) / 2f) / Math.max(1, geometry == null ? 1 : geometry.keyW);
	}

	/** Light running out from a key, {@code reach} keys far. */
	void ripple(Key from, float reach, float strength) {
		for (int i = 0; i < getChildCount(); i++) {
			final Key k = (Key) getChildAt(i);
			if (k == from) {
				k.shape.flash(0, 1f);
				continue;
			}
			final float d = distance(from, k);
			if (d <= reach)
				k.shape.flash(Math.round(d * 38), strength * (1 - d / (reach + 1)));
		}
	}

	/** The board assembles itself from the middle outwards. */
	void assemble() {
		final Key middle = key(2, 4);
		if (middle == null)
			return;
		for (int i = 0; i < getChildCount(); i++) {
			final Key k = (Key) getChildAt(i);
			final long delay = Math.round(distance(middle, k) * 22);
			k.animate().cancel();
			k.setAlpha(0f);
			k.setScaleX(0.55f);
			k.setScaleY(0.55f);
			k.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(delay).setDuration(170)
					.setInterpolator(new DecelerateInterpolator(1.6f)).start();
			k.shape.flash(delay + 60, 0.5f);
		}
	}
}

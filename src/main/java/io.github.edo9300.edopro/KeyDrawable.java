package io.github.edo9300.edopro;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * One key of the honeycomb keyboard: a hexagon (or a long key with pointed ends) with a thin
 * outline, a second one inside and a bright cap along the top. It lights up when it is pressed and
 * faintly when a key nearby is, so a press runs over the board like a ripple.
 */
final class KeyDrawable extends Drawable {
	static final int NORMAL = 0, SPECIAL = 1, ENTER = 2, ACTIVE = 3; // ACTIVE: shift is on
	private static final int FLASH_MS = 320;
	private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path path = new Path();
	private final float density;
	final boolean wide;
	private final int top, bottom, edge, highlight;
	private int look = NORMAL;
	private boolean held = false;
	private long flashAt = 0;
	private float flashGain = 0;
	private final Runnable tick = this::invalidateSelf;

	KeyDrawable(boolean wide, float density, int top, int bottom, int edge, int highlight) {
		this.wide = wide;
		this.density = density;
		this.top = top;
		this.bottom = bottom;
		this.edge = edge;
		this.highlight = highlight;
		line.setStyle(Paint.Style.STROKE);
		line.setStrokeJoin(Paint.Join.MITER);
	}

	void setLook(int look) {
		if (this.look == look)
			return;
		this.look = look;
		invalidateSelf();
	}

	void setHeld(boolean held) {
		this.held = held;
		invalidateSelf();
	}

	/** Lights up after a moment and fades out again. */
	void flash(long delay, float gain) {
		flashAt = SystemClock.uptimeMillis() + delay;
		flashGain = gain;
		invalidateSelf();
	}

	/** How far the tips reach. */
	private float point(Rect b) {
		return wide ? b.height() * 0.24f : b.width() * 0.2887f;
	}

	/** The key's outline, moved inwards by some pixels (the cursor frame follows it too). */
	void outline(Path out, Rect b, float inset) {
		final float in = inset + 1.5f * density; // half the gap to the next key
		final float d = point(b);
		out.reset();
		if (wide) {
			final float half = b.height() / 2f, cy = b.top + half;
			final float tip = in * (float) Math.hypot(half, d) / half, run = d * (half - in) / half;
			out.moveTo(b.left + tip, cy);
			out.lineTo(b.left + tip + run, b.top + in);
			out.lineTo(b.right - tip - run, b.top + in);
			out.lineTo(b.right - tip, cy);
			out.lineTo(b.right - tip - run, b.bottom - in);
			out.lineTo(b.left + tip + run, b.bottom - in);
		} else {
			final float half = b.width() / 2f, cx = b.left + half;
			final float tip = in * (float) Math.hypot(half, d) / half, run = d * (half - in) / half;
			out.moveTo(cx, b.top + tip);
			out.lineTo(b.right - in, b.top + tip + run);
			out.lineTo(b.right - in, b.bottom - tip - run);
			out.lineTo(cx, b.bottom - tip);
			out.lineTo(b.left + in, b.bottom - tip - run);
			out.lineTo(b.left + in, b.top + tip + run);
		}
		out.close();
	}

	/** The upper edges of that outline only. */
	private void cap(Path out, Rect b, float inset) {
		final float in = inset + 1.5f * density, d = point(b);
		out.reset();
		if (wide) {
			final float half = b.height() / 2f;
			final float x = in * (float) Math.hypot(half, d) / half + d * (half - in) / half;
			out.moveTo(b.left + x, b.top + in);
			out.lineTo(b.left + x + (b.width() - 2 * x) * 0.4f, b.top + in);
		} else {
			final float half = b.width() / 2f, cx = b.left + half;
			final float tip = in * (float) Math.hypot(half, d) / half, run = d * (half - in) / half;
			out.moveTo(b.left + in, b.top + tip + run);
			out.lineTo(cx, b.top + tip);
			out.lineTo(b.right - in, b.top + tip + run);
		}
	}

	private static int alpha(int color, float a) {
		return Color.argb(Math.round(255 * Math.max(0, Math.min(1, a))), Color.red(color), Color.green(color), Color.blue(color));
	}

	private static int mix(int a, int b, float t) {
		return Color.argb(255, Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
				Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
				Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
	}

	@Override
	public void draw(Canvas canvas) {
		final Rect b = getBounds();
		if (b.width() < 8 * density || b.height() < 8 * density)
			return;
		final long now = SystemClock.uptimeMillis(), age = now - flashAt;
		float glow = 0;
		if (flashGain > 0) {
			if (age >= FLASH_MS)
				flashGain = 0;
			else if (age >= 0) {
				final float t = 1 - age / (float) FLASH_MS;
				glow = flashGain * t * t;
			}
		}
		if (held)
			glow = 1;
		final int rim = look == ENTER || look == ACTIVE ? highlight : edge;

		outline(path, b, 0);
		final int hi, lo;
		switch (look) {
			case SPECIAL: hi = alpha(bottom, 0.62f); lo = alpha(bottom, 0.38f); break;
			case ENTER: hi = alpha(mix(bottom, highlight, 0.45f), 0.9f); lo = alpha(mix(bottom, highlight, 0.12f), 0.8f); break;
			case ACTIVE: hi = alpha(highlight, 0.75f); lo = alpha(highlight, 0.4f); break;
			default: hi = alpha(top, 0.8f); lo = alpha(bottom, 0.62f); break;
		}
		fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, hi, lo, Shader.TileMode.CLAMP));
		canvas.drawPath(path, fill);
		fill.setShader(null);
		if (glow > 0) {
			fill.setColor(alpha(highlight, 0.7f * glow));
			canvas.drawPath(path, fill);
			// light spilling over the edge
			line.setColor(alpha(highlight, 0.35f * glow));
			line.setStrokeWidth(4 * density);
			canvas.drawPath(path, line);
		}
		line.setColor(glow > 0 ? mix(rim, highlight, Math.min(1, glow * 1.5f)) : rim);
		line.setStrokeWidth((look == NORMAL || look == SPECIAL ? 1.1f : 1.8f) * density);
		canvas.drawPath(path, line);
		final float inner = 4 * density;
		outline(path, b, inner);
		line.setColor(alpha(rim, 0.28f));
		line.setStrokeWidth(density);
		canvas.drawPath(path, line);
		cap(path, b, inner);
		line.setColor(alpha(mix(rim, Color.WHITE, 0.55f), look == SPECIAL ? 0.5f : 0.9f));
		line.setStrokeWidth(2 * density);
		canvas.drawPath(path, line);

		unscheduleSelf(tick);
		if (flashGain > 0 && !held)
			scheduleSelf(tick, now + (age < 0 ? -age : 16));
	}

	@Override
	public void setAlpha(int alpha) {
	}

	@Override
	public void setColorFilter(ColorFilter cf) {
	}

	@Override
	public int getOpacity() {
		return PixelFormat.TRANSLUCENT;
	}
}

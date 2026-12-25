package io.github.edo9300.edopro;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * The controller's selection frame on the bottom screen, in the style of the one on the field:
 * a thick bright edge with a glow that breathes. It closes in quickly on whatever it lands on.
 * Only looks: focus and presses never wait for it.
 */
final class CursorDrawable extends Drawable {
	private static final int LAND_MS = 110;
	private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final int color;
	private final float density;
	private long landed = 0;
	private KeyDrawable shape = null; // on a keyboard key: follow its outline
	private final android.graphics.Path path = new android.graphics.Path();
	private final Runnable tick = this::invalidateSelf;

	CursorDrawable(int color) {
		this.color = color;
		density = android.content.res.Resources.getSystem().getDisplayMetrics().density;
		line.setStyle(Paint.Style.STROKE);
	}

	void setShape(Drawable background) {
		shape = background instanceof KeyDrawable ? (KeyDrawable) background : null;
	}

	void land() {
		landed = SystemClock.uptimeMillis();
		invalidateSelf();
	}

	private void frame(Canvas canvas, Rect b, float inset, float width, int c) {
		line.setStrokeWidth(width);
		line.setColor(c);
		final float in = inset + width / 2;
		if (b.width() <= 2 * in || b.height() <= 2 * in)
			return;
		if (shape != null) {
			shape.outline(path, b, in);
			canvas.drawPath(path, line);
		} else
			canvas.drawRect(b.left + in, b.top + in, b.right - in, b.bottom - in, line);
	}

	@Override
	public void draw(Canvas canvas) {
		final Rect b = getBounds();
		final long now = SystemClock.uptimeMillis();
		final float t = Math.min(1f, (now - landed) / (float) LAND_MS);
		final float left = (1 - t) * (1 - t); // 1 to 0, slowing down
		final float pulse = 0.5f + 0.5f * (float) Math.sin(now / 1000.0 * 5.2);
		final float edge = 3.5f * density, inset = left * 9 * density;
		final int r = Color.red(color), g = Color.green(color), blue = Color.blue(color);
		frame(canvas, b, inset, edge, color);
		// a brighter core along the middle of the edge
		final int white = Math.round(60 + 110 * pulse);
		frame(canvas, b, inset + edge * 0.33f, edge * 0.33f, Color.argb(white, 255, 255, 255));
		for (int i = 0; i < 5; i++) {
			final float fade = 1 - i / 5f;
			frame(canvas, b, inset + edge + i * density, density,
					Color.argb(Math.round(150 * fade * fade * (0.4f + 0.6f * pulse)), r, g, blue));
		}
		unscheduleSelf(tick);
		scheduleSelf(tick, now + (t < 1 ? 16 : 40));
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

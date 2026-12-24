package io.github.edo9300.edopro;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/**
 * The bottom screen's frame: a rectangle with cut (chamfered) corners and a thin outline, in the
 * spirit of a duel disk's HUD. It takes the same calls as GradientDrawable (colour, stroke, corner
 * radius, oval shape, vertical gradient), so every panel, button and chip can use it and follow the
 * theme's colours.
 *
 * - The corner radius decides how much of each corner is cut.
 * - A thick stroke (selected / highlighted) adds corner brackets in the stroke colour.
 * - Panels can carry a short accent bar on the top edge.
 */
final class HudDrawable extends Drawable {
	private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
			accent = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path path = new Path();
	private final RectF box = new RectF();
	private int fillColor = 0, strokeColor = 0, strokeWidth = 0, accentBar = 0;
	private int[] gradient = null;
	private float radius = 0;
	private boolean oval = false;
	private final float density;

	HudDrawable() {
		this(null, null);
	}

	/** Vertical gradient fill, like GradientDrawable(TOP_BOTTOM, colors). */
	HudDrawable(GradientDrawable.Orientation orientation, int[] colors) {
		density = android.content.res.Resources.getSystem().getDisplayMetrics().density;
		gradient = colors;
		fill.setStyle(Paint.Style.FILL);
		line.setStyle(Paint.Style.STROKE);
		line.setStrokeJoin(Paint.Join.MITER);
		accent.setStyle(Paint.Style.STROKE);
		accent.setStrokeCap(Paint.Cap.SQUARE);
	}

	void setColor(int color) {
		fillColor = color;
		gradient = null;
		invalidateSelf();
	}

	void setOrientation(GradientDrawable.Orientation orientation) {
		// only top-to-bottom is used
	}

	void setColors(int[] colors) {
		gradient = colors;
		invalidateSelf();
	}

	void setStroke(int width, int color) {
		strokeWidth = width;
		strokeColor = color;
		invalidateSelf();
	}

	void setCornerRadius(float r) {
		radius = r;
		invalidateSelf();
	}

	void setShape(int shape) {
		oval = shape == GradientDrawable.OVAL;
		invalidateSelf();
	}

	/** A short bar in this colour, centred on the top edge (for panels). */
	void setAccentBar(int color) {
		accentBar = color;
		invalidateSelf();
	}

	private float cut(RectF b) {
		// a little more than the old corner radius, never more than a third of the short side
		final float c = Math.max(radius * 1.6f, 3 * density);
		return Math.min(c, Math.min(b.width(), b.height()) / 3f);
	}

	@Override
	public void draw(Canvas canvas) {
		final Rect r = getBounds();
		final float half = strokeWidth / 2f;
		box.set(r.left + half, r.top + half, r.right - half, r.bottom - half);
		if (box.width() <= 0 || box.height() <= 0)
			return;
		if (gradient != null && gradient.length >= 2)
			fill.setShader(new LinearGradient(0, r.top, 0, r.bottom, gradient[0], gradient[gradient.length - 1], Shader.TileMode.CLAMP));
		else {
			fill.setShader(null);
			fill.setColor(fillColor);
		}
		if (oval) {
			canvas.drawOval(box, fill);
			if (strokeWidth > 0) {
				line.setStrokeWidth(strokeWidth);
				line.setColor(strokeColor);
				canvas.drawOval(box, line);
			}
			return;
		}
		final float c = cut(box);
		path.reset();
		path.moveTo(box.left + c, box.top);
		path.lineTo(box.right - c, box.top);
		path.lineTo(box.right, box.top + c);
		path.lineTo(box.right, box.bottom - c);
		path.lineTo(box.right - c, box.bottom);
		path.lineTo(box.left + c, box.bottom);
		path.lineTo(box.left, box.bottom - c);
		path.lineTo(box.left, box.top + c);
		path.close();
		canvas.drawPath(path, fill);
		if (strokeWidth > 0) {
			line.setStrokeWidth(strokeWidth);
			line.setColor(strokeColor);
			canvas.drawPath(path, line);
			// selected / highlighted: corner brackets at top-left and bottom-right
			if (strokeWidth >= 2 * density) {
				accent.setColor(strokeColor);
				accent.setStrokeWidth(strokeWidth * 1.6f);
				final float len = Math.min(box.width(), box.height()) * 0.28f;
				final float in = strokeWidth * 1.8f;
				canvas.drawLine(box.left + in, box.top + c + in, box.left + in, box.top + c + in + len, accent);
				canvas.drawLine(box.left + c + in, box.top + in, box.left + c + in + len, box.top + in, accent);
				canvas.drawLine(box.right - in, box.bottom - c - in, box.right - in, box.bottom - c - in - len, accent);
				canvas.drawLine(box.right - c - in, box.bottom - in, box.right - c - in - len, box.bottom - in, accent);
			}
		}
		if (accentBar != 0 && box.width() > 60 * density) {
			accent.setColor(accentBar);
			accent.setStrokeWidth(2 * density);
			final float w = box.width() * 0.2f;
			canvas.drawLine(box.centerX() - w / 2, box.top + density, box.centerX() + w / 2, box.top + density, accent);
		}
	}

	@Override
	public void setAlpha(int alpha) {
		fill.setAlpha(alpha);
		line.setAlpha(alpha);
		invalidateSelf();
	}

	@Override
	public void setColorFilter(ColorFilter cf) {
		fill.setColorFilter(cf);
		line.setColorFilter(cf);
		invalidateSelf();
	}

	@Override
	public int getOpacity() {
		return PixelFormat.TRANSLUCENT;
	}

	/** So it can be shared like a GradientDrawable (newDrawable() gives an equal copy). */
	@Override
	public ConstantState getConstantState() {
		final HudDrawable self = this;
		return new ConstantState() {
			@Override
			public Drawable newDrawable() {
				final var d = new HudDrawable(null, self.gradient);
				d.fillColor = self.fillColor;
				d.strokeColor = self.strokeColor;
				d.strokeWidth = self.strokeWidth;
				d.radius = self.radius;
				d.oval = self.oval;
				d.accentBar = self.accentBar;
				return d;
			}

			@Override
			public int getChangingConfigurations() {
				return 0;
			}
		};
	}
}

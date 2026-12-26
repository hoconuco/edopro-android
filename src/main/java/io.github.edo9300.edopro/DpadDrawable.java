package io.github.edo9300.edopro;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** The D-pad as a button badge: a light cross with an arrow on each arm. */
final class DpadDrawable extends Drawable {
	private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path path = new Path();

	@Override
	public void draw(Canvas canvas) {
		final Rect b = getBounds();
		final float s = Math.min(b.width(), b.height()), cx = (b.left + b.right) / 2f, cy = (b.top + b.bottom) / 2f;
		final float arm = s * 0.19f, end = s * 0.5f, cut = s * 0.06f; // half an arm's width, its reach, its corners
		path.reset();
		for (int i = 0; i < 4; i++) { // the same outline for each arm, a quarter turn on
			final float[][] arc = {{-arm, -arm}, {-arm, -end + cut}, {-arm + cut, -end}, {arm - cut, -end}, {arm, -end + cut}};
			for (float[] at : arc) {
				final float x = turnX(at[0], at[1], i), y = turnY(at[0], at[1], i);
				if (i == 0 && at == arc[0])
					path.moveTo(cx + x, cy + y);
				else
					path.lineTo(cx + x, cy + y);
			}
		}
		path.close();
		paint.setColor(Color.rgb(232, 240, 250));
		canvas.drawPath(path, paint);
		paint.setColor(Color.rgb(24, 34, 56));
		final float tip = s * 0.42f, foot = s * 0.27f, half = s * 0.115f;
		for (int i = 0; i < 4; i++) {
			path.reset();
			path.moveTo(cx + turnX(0, -tip, i), cy + turnY(0, -tip, i));
			path.lineTo(cx + turnX(half, -foot, i), cy + turnY(half, -foot, i));
			path.lineTo(cx + turnX(-half, -foot, i), cy + turnY(-half, -foot, i));
			path.close();
			canvas.drawPath(path, paint);
		}
	}

	private static float turnX(float x, float y, int quarter) {
		return quarter == 0 ? x : quarter == 1 ? -y : quarter == 2 ? -x : y;
	}

	private static float turnY(float x, float y, int quarter) {
		return quarter == 0 ? y : quarter == 1 ? x : quarter == 2 ? -y : -x;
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

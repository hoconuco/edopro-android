package io.github.edo9300.edopro;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * The "EDOPRO DS" lettering of the main menu. By default no font: every letter is a few thick
 * strokes with cut corners and small gaps between them, like the frames of the interface.
 * Settings can pick a font instead. Letters are drawn on a grid 100 units high either way.
 */
final class TitleArt {
	private static final float THICK = 21, H = 100, SPACE = 20;
	private static final float T = THICK / 2, B = H - THICK / 2; // middle of the top and bottom strokes
	private static final float CUT = 17, SLIT = 6; // corners, and the one gap each letter has

	private TitleArt() {
	}

	private static float width(char c) {
		return c == 'O' || c == 'D' ? 124 : c == 'E' ? 108 : 116;
	}

	/** The strokes of a letter: points x, y, x, y... */
	private static float[][] strokes(char c) {
		final float w = width(c), l = T, r = w - T;
		switch (c) {
			case 'E': return new float[][]{
					{w, T, l + CUT, T, l, T + CUT, l, B - CUT, l + CUT, B, w, B},
					{THICK + SLIT, 50, w - 14, 50}};
			case 'D': return new float[][]{
					{l, H - THICK - SLIT, l, T, r - CUT, T, r, T + CUT, r, B - CUT, r - CUT, B, 0, B}};
			case 'O': return new float[][]{
					{l, 50 + SLIT / 2, l, B - CUT, l + CUT, B, r - CUT, B, r, B - CUT, r, T + CUT, r - CUT, T, l + CUT, T, l, T + CUT, l, 50 - SLIT / 2}};
			case 'P': return new float[][]{
					{l, H, l, T, r - CUT, T, r, T + CUT, r, 62 - CUT, r - CUT, 62, THICK + SLIT, 62}};
			case 'R': return new float[][]{
					{l, H, l, T, r - CUT, T, r, T + CUT, r, 56 - 14, r - 14, 56, THICK + SLIT, 56},
					{r - 40, 56, r - 14, 56, r, 56 + 14, r, H}};
			default: return new float[][]{ // S
					{w, T, l + CUT, T, l, T + CUT, l, 50 - 12, l + 12, 50, r - 12, 50, r, 50 + 12, r, B - CUT, r - CUT, B, 0, B}};
		}
	}

	/** Paint for a font whose capitals are 100 units high at scale 1. */
	private static Paint fontPaint(Typeface face, float scale) {
		final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
		p.setTypeface(face);
		p.setTextSize(1000);
		final Rect box = new Rect(0, 0, 0, 0);
		p.getTextBounds("E", 0, 1, box);
		p.setTextSize(1000 * H * scale / Math.max(1, box.height()));
		return p;
	}

	private static final float TRACK = 10; // extra room between the letters of a font

	private static float measure(String word, Typeface face) {
		if (face == null)
			return measure(word);
		final Paint p = fontPaint(face, 1);
		float w = -TRACK;
		for (int i = 0; i < word.length(); i++)
			w += p.measureText(word.substring(i, i + 1)) + TRACK;
		return w;
	}

	/** The outlines of a word in a font (filled, not stroked). */
	private static Path word(String word, float x, float y, float scale, Typeface face) {
		if (face == null)
			return word(word, x, y, scale);
		final Paint p = fontPaint(face, scale);
		final Path all = new Path(), one = new Path();
		for (int i = 0; i < word.length(); i++) {
			p.getTextPath(word, i, i + 1, x, y + H * scale, one);
			all.addPath(one);
			x += p.measureText(word.substring(i, i + 1)) + TRACK * scale;
		}
		return all;
	}

	private static float measure(String word) {
		float w = -SPACE;
		for (int i = 0; i < word.length(); i++)
			w += width(word.charAt(i)) + SPACE;
		return w;
	}

	private static Path word(String word, float x, float y, float scale) {
		final Path p = new Path();
		for (int i = 0; i < word.length(); i++) {
			for (float[] s : strokes(word.charAt(i))) {
				p.moveTo(x + s[0] * scale, y + s[1] * scale);
				for (int k = 2; k < s.length; k += 2)
					p.lineTo(x + s[k] * scale, y + s[k + 1] * scale);
			}
			x += (width(word.charAt(i)) + SPACE) * scale;
		}
		return p;
	}

	private static int alpha(int c, int a) {
		return Color.argb(a, Color.red(c), Color.green(c), Color.blue(c));
	}

	/** Paints the title in the upper middle of a screen. face: null for the drawn letters. */
	static void paint(Canvas canvas, int w, int h, int text, int highlight, int dark, Typeface face) {
		final boolean font = face != null;
		final String main = "EDOPRO", tag = "DS";
		final float small = 0.62f, padX = 30, gap = 34;
		final float badgeW = measure(tag, face) * small + 2 * padX, total = measure(main, face) + gap + badgeW;
		final float scale = Math.min(w * 0.66f / total, h * 0.17f / H);
		final float x = (w - total * scale) / 2, y = h * 0.42f - H * scale / 2;

		final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
		p.setStyle(Paint.Style.STROKE);
		p.setStrokeJoin(Paint.Join.MITER);
		p.setStrokeCap(Paint.Cap.BUTT);
		final Path letters = word(main, x, y, scale, face);
		// light around the letters, then a dark edge that lifts them off the hexagons
		final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
		light.setStyle(Paint.Style.STROKE);
		light.setStrokeJoin(Paint.Join.ROUND);
		light.setStrokeCap(Paint.Cap.ROUND);
		for (int i = 24; i >= 1; i--) {
			light.setStrokeWidth(((font ? 0 : THICK - 8) + i * 3.4f) * scale);
			light.setColor(alpha(highlight, 3 + (24 - i) / 4));
			canvas.drawPath(letters, light);
		}
		p.setStrokeWidth((font ? 5 : THICK + 5) * scale);
		p.setColor(alpha(dark, 235));
		canvas.drawPath(letters, p);
		p.setStrokeWidth(THICK * scale);
		if (font)
			p.setStyle(Paint.Style.FILL);
		p.setShader(new LinearGradient(0, y + 10 * scale, 0, y + H * scale, text, highlight, Shader.TileMode.CLAMP));
		canvas.drawPath(letters, p);
		p.setShader(null);

		// DS: a filled plate with cut corners, the letters dark on it
		final float bx = x + (measure(main, face) + gap) * scale, bw = badgeW * scale, bh = H * scale, cut = 20 * scale;
		final Path plate = new Path();
		plate.moveTo(bx + cut, y);
		plate.lineTo(bx + bw, y);
		plate.lineTo(bx + bw, y + bh - cut);
		plate.lineTo(bx + bw - cut, y + bh);
		plate.lineTo(bx, y + bh);
		plate.lineTo(bx, y + cut);
		plate.close();
		for (int i = 20; i >= 1; i--) {
			light.setStrokeWidth(i * 3.4f * scale);
			light.setColor(alpha(highlight, 3 + (20 - i) / 4));
			canvas.drawPath(plate, light);
		}
		final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
		fill.setColor(highlight);
		canvas.drawPath(plate, fill);
		p.setStrokeWidth(THICK * small * scale);
		p.setColor(alpha(dark, 255));
		canvas.drawPath(word(tag, bx + padX * scale, y + H * (1 - small) / 2 * scale, small * scale, face), p);
		p.setStyle(Paint.Style.STROKE);

		// a fine line below, fading out to both sides
		final float ry = y + (H + 34) * scale, mid = w / 2f, half = total * scale * 0.5f;
		p.setStrokeWidth(Math.max(2f, 2.5f * scale));
		for (int side = -1; side <= 1; side += 2) {
			final Path rule = new Path();
			rule.moveTo(mid + side * 16 * scale, ry);
			rule.lineTo(mid + side * half, ry);
			p.setShader(new LinearGradient(mid, ry, mid + side * half, ry, highlight, alpha(highlight, 0), Shader.TileMode.CLAMP));
			canvas.drawPath(rule, p);
		}
		p.setShader(null);
		final Path gem = new Path();
		gem.moveTo(mid - 9 * scale, ry);
		gem.lineTo(mid, ry - 6 * scale);
		gem.lineTo(mid + 9 * scale, ry);
		gem.lineTo(mid, ry + 6 * scale);
		gem.close();
		canvas.drawPath(gem, fill);
	}
}

package io.github.edo9300.edopro;

/**
 * Where the keys of the honeycomb keyboard go: four staggered rows of ten hexagons that interlock,
 * and a row of long keys below. Plain numbers only, no Android classes.
 */
final class KeyGeometry {
	static final int COLS = 10, HEX_ROWS = 4;
	/** Relative widths of the bottom row: page, system keyboard, comma, space, period, left, right, enter. */
	static final float[] BOTTOM = {1.5f, 0.95f, 0.85f, 2.3f, 0.85f, 1.15f, 1.15f, 1.75f};

	final float keyW, keyH, point; // a hexagon's size and how far its tips reach into the next row
	final float bottomH;
	private final float pitch, top, width, gap;

	KeyGeometry(int width, int height, float density) {
		this.width = width;
		keyW = width / (COLS + 0.5f);
		point = keyW * 0.2887f; // the slope of a regular hexagon
		gap = 5 * density;
		// 4 rows + the lowest tips + the bottom row, no key taller than about 1.6 times its width
		final float p = Math.min((height - point - gap) / 4.85f, keyW * 1.62f - point);
		pitch = Math.max(1, p);
		keyH = pitch + point;
		bottomH = pitch * 0.85f;
		top = Math.max(0, (height - (4 * pitch + point + gap + bottomH)) / 2);
	}

	/** {left, top, right, bottom} of a key; row HEX_ROWS is the bottom row. */
	float[] rect(int row, int col) {
		if (row < HEX_ROWS) {
			// 1 above Q, A below Q and Z below A lean to the right, as on a real keyboard
			final float x = (col + (row % 2 == 0 ? 0.5f : 0f)) * keyW, y = top + row * pitch;
			return new float[]{x, y, x + keyW, y + keyH};
		}
		float all = 0, before = 0;
		for (int i = 0; i < BOTTOM.length; i++) {
			all += BOTTOM[i];
			if (i < col)
				before += BOTTOM[i];
		}
		final float y = top + 4 * pitch + point + gap;
		return new float[]{width * before / all, y, width * (before + BOTTOM[col]) / all, y + bottomH};
	}

	/** The key above or below, following the columns of a real keyboard; -1: that's the bottom row. */
	static int columnFrom(int row, int col, boolean down) {
		if (down)
			return row == 2 ? Math.min(col + 1, COLS - 1) : row == 3 ? -1 : col;
		return row == 3 ? Math.max(col - 1, 0) : row == 0 ? -1 : col;
	}
}

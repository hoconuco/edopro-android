package io.github.edo9300.edopro;

import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.util.Log;

/** The fonts offered in Settings > Appearance. All bundled ones are under the SIL Open Font License. */
final class DsFonts {
	static final class Choice {
		final String id, name;
		private final String regular, bold; // files in assets/ds_fonts; null: nothing to load

		Choice(String id, String name, String regular, String bold) {
			this.id = id;
			this.name = name;
			this.regular = regular;
			this.bold = bold;
		}

		Typeface regular(AssetManager assets) {
			return load(assets, regular, Typeface.DEFAULT);
		}

		Typeface bold(AssetManager assets) {
			return load(assets, bold, Typeface.DEFAULT_BOLD);
		}
	}

	/** Bottom screen. The first one is the default. */
	static final Choice[] UI = {
			new Choice("system", "Standard", null, null),
			new Choice("oxanium", "Oxanium", "Oxanium-Regular.ttf", "Oxanium-SemiBold.ttf"),
			new Choice("exo2", "Exo 2", "Exo2-Regular.ttf", "Exo2-SemiBold.ttf"),
			new Choice("chakra", "Chakra Petch", "ChakraPetch-Regular.ttf", "ChakraPetch-SemiBold.ttf"),
	};

	/** Main menu title. "Angular" is drawn by TitleArt itself. */
	static final Choice[] TITLE = {
			new Choice("angular", "Angular", null, null),
			new Choice("orbitron", "Orbitron", null, "Orbitron-Bold.ttf"),
			new Choice("oxanium", "Oxanium", null, "Oxanium-SemiBold.ttf"),
			new Choice("exo2", "Exo 2", null, "Exo2-SemiBold.ttf"),
			new Choice("chakra", "Chakra Petch", null, "ChakraPetch-SemiBold.ttf"),
	};

	private DsFonts() {
	}

	static Choice find(Choice[] in, String id) {
		for (Choice c : in)
			if (c.id.equals(id))
				return c;
		return in[0];
	}

	private static final java.util.Map<String, Typeface> loaded = new java.util.HashMap<>();

	private static synchronized Typeface load(AssetManager assets, String file, Typeface fallback) {
		if (file == null)
			return fallback;
		Typeface t = loaded.get(file);
		if (t == null) {
			try {
				t = Typeface.createFromAsset(assets, "ds_fonts/" + file);
			} catch (RuntimeException e) {
				Log.w("DualScreen", "Font not loaded: " + file, e);
				t = fallback;
			}
			loaded.put(file, t);
		}
		return t;
	}
}

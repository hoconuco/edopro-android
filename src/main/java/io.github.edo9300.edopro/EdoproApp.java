package io.github.edo9300.edopro;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.app.Application;
import android.content.ContentValues;
import android.content.Context;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Custom Application: attachBaseContext runs before every ContentProvider (including the
 * WindBot/Mono runtime provider) and before any activity, so it also works when the app
 * dies before showing anything. It asks Android why the previous run of this app ended
 * (ApplicationExitInfo, Android 11+) and, if it was a crash, writes a report to
 * Download/EDOPro-Duo-crash-*.txt and to the app's files dir (shown by CrashReport).
 */
public class EdoproApp extends Application {
	private static final String TAG = "EDOProCrash";
	static final String PENDING_FILE = "crash-pending.txt";
	private static final String SEEN_FILE = "crash-last-seen";

	@Override
	protected void attachBaseContext(Context base) {
		super.attachBaseContext(base);
		try {
			CrashReport.installJavaHandler(base.getFilesDir());
		} catch (Throwable ignored) {
		}
		try {
			collect(base);
		} catch (Throwable t) {
			Log.w(TAG, "Crash collection failed: " + t);
		}
	}

	private static void collect(Context ctx) {
		if (Build.VERSION.SDK_INT < 30)
			return;
		final var am = (ActivityManager) ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE);
		final var infos = am.getHistoricalProcessExitReasons(ctx.getPackageName(), 0, 5);
		if (infos == null || infos.isEmpty())
			return;
		final var seenFile = new File(ctx.getFilesDir(), SEEN_FILE);
		long lastSeen = 0;
		try {
			lastSeen = Long.parseLong(CrashReport.read(seenFile).trim());
		} catch (Exception ignored) {
		}
		ApplicationExitInfo crash = null;
		for (var info : infos) { // newest first
			if (info.getTimestamp() <= lastSeen)
				break;
			if (isCrash(info.getReason())) {
				crash = info;
				break;
			}
		}
		write(seenFile, Long.toString(infos.get(0).getTimestamp()));
		if (crash == null)
			return;

		final var sb = new StringBuilder(CrashReport.header());
		sb.append("When: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(crash.getTimestamp()))).append('\n');
		sb.append("Reason: ").append(reasonName(crash.getReason())).append(" (status ").append(crash.getStatus()).append(")\n");
		sb.append("Process: ").append(crash.getProcessName()).append('\n');
		sb.append("Description: ").append(crash.getDescription()).append("\n\n");
		final var javaFile = new File(ctx.getFilesDir(), CrashReport.JAVA_FILE);
		if (javaFile.exists())
			sb.append(CrashReport.read(javaFile)).append('\n');
		try (InputStream in = crash.getTraceInputStream()) {
			if (in != null) {
				final var bytes = readAll(in);
				sb.append("---- trace ----\n");
				// Native crashes give a binary tombstone; keep its readable parts (frames, libs, signal).
				sb.append(crash.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE ? printable(bytes) : new String(bytes));
			}
		} catch (Exception e) {
			sb.append("(no trace: ").append(e).append(")\n");
		}
		var report = sb.toString();
		if (report.length() > 60000)
			report = report.substring(0, 60000) + "\n…(truncated)";

		write(new File(ctx.getFilesDir(), PENDING_FILE), report);
		saveToDownloads(ctx, report);
	}

	private static boolean isCrash(int reason) {
		return reason == ApplicationExitInfo.REASON_CRASH
				|| reason == ApplicationExitInfo.REASON_CRASH_NATIVE
				|| reason == ApplicationExitInfo.REASON_ANR
				|| reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE
				|| reason == ApplicationExitInfo.REASON_SIGNALED
				|| reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE
				|| reason == ApplicationExitInfo.REASON_LOW_MEMORY;
	}

	private static String reasonName(int r) {
		switch (r) {
			case ApplicationExitInfo.REASON_CRASH: return "Java crash";
			case ApplicationExitInfo.REASON_CRASH_NATIVE: return "Native crash";
			case ApplicationExitInfo.REASON_ANR: return "Not responding (ANR)";
			case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "Initialization failure";
			case ApplicationExitInfo.REASON_SIGNALED: return "Killed by signal";
			case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "Excessive resource usage";
			case ApplicationExitInfo.REASON_LOW_MEMORY: return "Low memory";
			default: return "Reason " + r;
		}
	}

	private static byte[] readAll(InputStream in) throws java.io.IOException {
		final var out = new ByteArrayOutputStream();
		final var buf = new byte[8192];
		int n;
		while ((n = in.read(buf)) > 0 && out.size() < 4_000_000)
			out.write(buf, 0, n);
		return out.toByteArray();
	}

	/** Extract runs of printable ASCII (like the `strings` tool). */
	private static String printable(byte[] data) {
		final var sb = new StringBuilder();
		final var run = new StringBuilder();
		for (byte b : data) {
			final int c = b & 0xff;
			if (c >= 0x20 && c < 0x7f) {
				run.append((char) c);
			} else {
				if (run.length() >= 5)
					sb.append(run).append('\n');
				run.setLength(0);
			}
		}
		if (run.length() >= 5)
			sb.append(run).append('\n');
		return sb.toString();
	}

	private static void write(File f, String s) {
		try (var w = new FileWriter(f)) {
			w.write(s);
		} catch (Exception ignored) {
		}
	}

	private static void saveToDownloads(Context ctx, String report) {
		if (Build.VERSION.SDK_INT < 29)
			return;
		try {
			final var values = new ContentValues();
			final var stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
			values.put(MediaStore.MediaColumns.DISPLAY_NAME, "EDOPro-Duo-crash-" + stamp + ".txt");
			values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
			values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/");
			final var resolver = ctx.getContentResolver();
			final var uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
			if (uri == null)
				return;
			try (var out = resolver.openOutputStream(uri)) {
				out.write(report.getBytes());
			}
		} catch (Exception e) {
			Log.w(TAG, "Couldn't save crash report to Downloads: " + e);
		}
	}
}

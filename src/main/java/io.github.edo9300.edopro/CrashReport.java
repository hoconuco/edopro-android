package io.github.edo9300.edopro;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Lightweight crash reporting for fork builds, where nobody can attach adb.
 * <p>
 * - Java crashes: an uncaught-exception handler saves the stack trace.
 * - Native crashes: on the next launch we read this app's own recent logcat
 *   (apps may read their own log lines) and keep it if it contains a crash.
 * Either way, the next launch shows the report with Copy / Share buttons.
 */
final class CrashReport {
	private static final String TAG = "EDOProCrash";
	static final String JAVA_FILE = "crash-java.txt";
	private static final String MARKER = "session-running";

	private CrashReport() {
	}

	/** Call first thing in MainActivity.onCreate. Returns true if a report dialog is being shown. */
	static boolean install(Activity activity, Runnable continueLaunch) {
		final var dir = activity.getFilesDir();
		installJavaHandler(dir);

		String report = null;
		final var pending = new File(dir, EdoproApp.PENDING_FILE);
		final var javaFile = new File(dir, JAVA_FILE);
		if (pending.exists()) {
			report = read(pending);
			pending.delete();
			javaFile.delete();
		} else if (javaFile.exists()) {
			report = read(javaFile);
			javaFile.delete();
		} else if (new File(dir, MARKER).exists()) {
			// Previous session never finished cleanly: look for a native crash in our own log.
			final var log = readOwnLogcat(lastLaunch(dir));
			if (log != null && (log.contains("Fatal signal") || log.contains("FATAL EXCEPTION")
					|| log.contains("UnsatisfiedLinkError") || log.contains("backtrace:")))
				report = log;
		}
		markRunning(dir, true);
		saveLaunchTime(dir);
		if (report == null)
			return false;
		show(activity, report, continueLaunch);
		return true;
	}

	/** Call when the app is shutting down normally. */
	static void markCleanExit(Context ctx) {
		markRunning(ctx.getFilesDir(), false);
	}

	private static void markRunning(File dir, boolean running) {
		final var f = new File(dir, MARKER);
		try {
			if (running)
				f.createNewFile();
			else
				f.delete();
		} catch (Exception ignored) {
		}
	}

	static void installJavaHandler(File dir) {
		final var previous = Thread.getDefaultUncaughtExceptionHandler();
		if (previous instanceof Handler)
			return;
		Thread.setDefaultUncaughtExceptionHandler(new Handler(dir, previous));
	}

	private static final class Handler implements Thread.UncaughtExceptionHandler {
		private final File dir;
		private final Thread.UncaughtExceptionHandler previous;

		Handler(File dir, Thread.UncaughtExceptionHandler previous) {
			this.dir = dir;
			this.previous = previous;
		}

		@Override
		public void uncaughtException(Thread t, Throwable e) {
			try {
				final var sw = new StringWriter();
				e.printStackTrace(new PrintWriter(sw));
				final var w = new FileWriter(new File(dir, JAVA_FILE));
				w.write(header() + "Java crash in thread " + t.getName() + "\n\n" + sw);
				w.close();
			} catch (Throwable ignored) {
			}
			if (previous != null)
				previous.uncaughtException(t, e);
		}
	}

	static String header() {
		return "EDOPro Duo " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\n"
				+ "Device: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
				+ ", Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")\n"
				+ "ABIs: " + (android.os.Build.VERSION.SDK_INT >= 21
				? android.text.TextUtils.join(",", android.os.Build.SUPPORTED_ABIS) : android.os.Build.CPU_ABI) + "\n\n";
	}

	private static final String LAUNCH_FILE = "last-launch";

	private static String lastLaunch(File dir) {
		final var s = read(new File(dir, LAUNCH_FILE)).trim();
		return s.isEmpty() ? null : s;
	}

	private static void saveLaunchTime(File dir) {
		try {
			final var w = new FileWriter(new File(dir, LAUNCH_FILE));
			w.write(String.format(java.util.Locale.US, "%.3f", System.currentTimeMillis() / 1000.0));
			w.close();
		} catch (Exception ignored) {
		}
	}

	/** Only this app's own log lines are visible; limited to the previous session. */
	private static String readOwnLogcat(String since) {
		try {
			final var cmd = since != null
					? new String[]{"logcat", "-d", "-v", "epoch", "-T", since}
					: new String[]{"logcat", "-d", "-v", "epoch", "-t", "400"};
			final var p = Runtime.getRuntime().exec(cmd);
			final var sb = new StringBuilder(header());
			try (var r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
				String line;
				while ((line = r.readLine()) != null)
					sb.append(line).append('\n');
			}
			final var out = sb.toString();
			return out.length() > 60000 ? header() + "…" + out.substring(out.length() - 60000) : out;
		} catch (Exception e) {
			Log.w(TAG, "Couldn't read logcat: " + e);
			return null;
		}
	}

	static String read(File f) {
		final var sb = new StringBuilder();
		try (var r = new BufferedReader(new FileReader(f))) {
			String line;
			while ((line = r.readLine()) != null)
				sb.append(line).append('\n');
		} catch (Exception ignored) {
		}
		return sb.toString();
	}

	private static void show(Activity activity, String report, Runnable continueLaunch) {
		final var preview = report.length() > 3000 ? "…" + report.substring(report.length() - 3000) : report;
		new AlertDialog.Builder(activity)
				.setTitle("EDOPro Duo closed unexpectedly last time")
				.setMessage("A copy was also saved in your Download folder. Copy this report and paste it to whoever is helping you.\n\n" + preview)
				.setCancelable(false)
				.setPositiveButton("Copy report", (d, w) -> {
					final var cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
					cm.setPrimaryClip(ClipData.newPlainText("EDOPro Duo crash report", report));
					Toast.makeText(activity, "Crash report copied", Toast.LENGTH_SHORT).show();
					continueLaunch.run();
				})
				.setNeutralButton("Share", (d, w) -> {
					final var send = new Intent(Intent.ACTION_SEND).setType("text/plain")
							.putExtra(Intent.EXTRA_SUBJECT, "EDOPro Duo crash report")
							.putExtra(Intent.EXTRA_TEXT, report);
					activity.startActivity(Intent.createChooser(send, "Share crash report"));
					continueLaunch.run();
				})
				.setNegativeButton("Continue", (d, w) -> continueLaunch.run())
				.show();
	}
}

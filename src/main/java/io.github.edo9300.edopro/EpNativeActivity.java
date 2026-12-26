package io.github.edo9300.edopro;

import static android.content.ClipDescription.MIMETYPE_TEXT_PLAIN;

import android.app.AlertDialog;
import android.app.NativeActivity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.RequiresApi;
import androidx.core.content.FileProvider;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.io.File;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.LinkedList;
import java.util.Objects;

import libwindbot.windbot.WindBot;

public class EpNativeActivity extends NativeActivity {

	public static native void putComboBoxResult(int index);

	public static native void putMessageBoxResult(String text, boolean isenter);

	public static native void errorDialogReturn();

	/* Dual screen companion -> game */
	public static native void dualScreenSetActive(boolean active);

	public static native void dualScreenClick(int index);

	public static native void dualScreenSearch();

	public static native void dualScreenSetNintendoLayout(boolean nintendo);

	public static native void dualScreenTogglePanel();

	public static native void dualScreenCombo(int which, int index);

	public static native void dualScreenSetting(int index, int value);

	public static native void dualScreenPickZone(int bit);

	public static native void dualScreenSetAccent(int argb);

	public static native void dualScreenSetBindings(int[] codes);

	public static native void dualScreenCaptureButton(boolean on);

	public static native void dualScreenSetPadOptions(int speedPct, int snap, int hideMs, int deadzonePct, boolean invertScroll);

	public static native void dualScreenDeckCard(int op, int code);

	public static native void dualScreenEditDeckName();

	public static native void dualScreenPile(int which);

	public static native void dualScreenPickCard(int index, boolean infoOnly);

	public static native void dualScreenOpenPile(int location);

	public static native void dualScreenCardOp(int index, int op);

	public static native void dualScreenCloseList();

	public static native void dualScreenRequestImage(int code);

	public static native void dualScreenSetBackground(int[] pixels, int width, int height, boolean menu);

	public static native void dualScreenChat();

	public static native void dualScreenSetKeyboard(boolean open);

	public static native void dualScreenSetScrolling(boolean scrolling);

	private boolean use_windbot;

	private StorageOperations storage;

	private DualScreen dualScreen = null;

	static {
		//on 4.2 libraries aren't properly loaded automatically
		//https://stackoverflow.com/questions/28806373/android-4-2-ndk-library-loading-crash-load-librarylinker-cpp750-soinfo-l/28817942
		/*if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP){
			System.loadLibrary("hidapi");
			System.loadLibrary("SDL2");
			System.loadLibrary("mpg123");
			System.loadLibrary("SDL2_mixer");
		}*/
		System.loadLibrary("EDOProClient");
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		final var ex = Objects.requireNonNull(getIntent().getExtras());
		use_windbot = ex.getBoolean("USE_WINDBOT", true);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			final String scoped_storage_dir = ex.getString("SCOPED_STORAGE_DIR", "");
			storage = new StorageOperations(this, scoped_storage_dir);
		}
		var filter = new IntentFilter();
		filter.addAction("RUN_WINDBOT");
		filter.addAction("ATTACH_WINDBOT_DATABASE");
		filter.addAction("INPUT_TEXT");
		filter.addAction("MAKE_CHOICE");
		filter.addAction("INSTALL_UPDATE");
		filter.addAction("OPEN_SCRIPT");
		filter.addAction("SHOW_ERROR_WINDOW");
		filter.addAction("SHARE_FILE");
		LocalBroadcastManager.getInstance(this).registerReceiver(myReceiver, filter);
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
		if (DualScreen.isSupported())
			dualScreen = new DualScreen(this);
	}

	@Override
	protected void onStart() {
		super.onStart();
		if (dualScreen != null)
			dualScreen.onStart();
	}

	@Override
	protected void onStop() {
		if (dualScreen != null)
			dualScreen.onStop();
		super.onStop();
	}

	@Override
	protected void onResume() {
		super.onResume();
		makeFullScreen();
	}

	@SuppressWarnings("ObsoleteSdkInt")
	private void makeFullScreen() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
			this.getWindow().getDecorView().setSystemUiVisibility(
					View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
		}
	}

	@Override
	public void onWindowFocusChanged(boolean hasFocus) {
		super.onWindowFocusChanged(hasFocus);
		if (hasFocus)
			makeFullScreen();
	}

	@Override
	public boolean onKeyDown(int keyCode, KeyEvent event) {
		if (keyCode == KeyEvent.KEYCODE_BACK) {
			if ((event.getSource() & InputDevice.SOURCE_MOUSE) != InputDevice.SOURCE_MOUSE)
				return true;
		}
		return super.onKeyDown(keyCode, event);
	}

	private final BroadcastReceiver myReceiver = new BroadcastReceiver() {
		@Override
		public void onReceive(Context context, Intent intent) {
			switch (Objects.requireNonNull(intent.getAction())) {
				case "RUN_WINDBOT": {
					final var args = intent.getStringExtra("args");
					Log.i("EDOProWindBotIgnite", "Launching WindBot Ignite with " + args + " as parameters.");
					WindBot.runAndroid(args);
					break;
				}
				case "ATTACH_WINDBOT_DATABASE": {
					final var args = intent.getStringExtra("args");
					Log.i("EDOProWindBotIgnite", "Loading database: " + args + ".");
					WindBot.addDatabase(args);
					break;
				}
				case "INPUT_TEXT": {
					new TextEntry().Show(EpNativeActivity.this, intent.getStringExtra("current"));
					break;
				}
				case "MAKE_CHOICE": {
					final var parameters = intent.getStringArrayExtra("args");
					new AlertDialog.Builder(EpNativeActivity.this)
							//.setCancelable(false)
							.setItems(parameters, (dialog, id) -> putComboBoxResult(id))
							.show();
					break;
				}
				case "INSTALL_UPDATE": {
					final var path = Objects.requireNonNull(intent.getStringExtra("args"));
					Log.i("EDOProUpdater", "Installing update from: \"" + path + "\".");
					final var uri = FileProvider.getUriForFile(context, context.getApplicationContext().getPackageName() + ".provider", new File(path));
					var updateInstallIntent = new Intent(Intent.ACTION_VIEW);
					updateInstallIntent.setDataAndType(uri, "application/vnd.android.package-archive");
					updateInstallIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
					updateInstallIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
					startActivity(updateInstallIntent);
					break;
				}
				case "OPEN_SCRIPT": {
					final var path = Objects.requireNonNull(intent.getStringExtra("args"));
					Log.i("EDOPro", "opening script from: " + path);
					Uri uri;
					if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && path.startsWith("content://")) {
						uri = Uri.parse(storage.normalizeUri(path));
					} else {
						uri = FileProvider.getUriForFile(context, context.getApplicationContext().getPackageName() + ".provider", new File(path));
					}
					var fileIntent = new Intent(Intent.ACTION_VIEW);
					fileIntent.setDataAndType(uri, "text/*");
					fileIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
					fileIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
					startActivity(fileIntent);
					break;
				}
				case "SHOW_ERROR_WINDOW": {
					final var message_context = Objects.requireNonNull(intent.getStringExtra("context"));
					final var message = Objects.requireNonNull(intent.getStringExtra("message"));
					Log.i("EDOPro", "Received show error dialog " + message_context + " " + message);
					new AlertDialog.Builder(EpNativeActivity.this)
							.setTitle(message_context)
							.setMessage(message)
							.setPositiveButton("OK", (dialog, id) -> errorDialogReturn())
							.setCancelable(false)
							.show();
					break;
				}
				case "SHARE_FILE": {
					final var path = Objects.requireNonNull(intent.getStringExtra("args"));
					Uri uri;
					if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && path.startsWith("content://")) {
						uri = Uri.parse(storage.normalizeUri(path));
					} else {
						uri = FileProvider.getUriForFile(context, context.getApplicationContext().getPackageName() + ".provider", new File(path));
					}
					Log.i("EDOPro", "sharing file from: " + path);
					var fileIntent = new Intent(Intent.ACTION_SEND);
					fileIntent.setType("text/plain");
					fileIntent.putExtra(Intent.EXTRA_STREAM, uri);
					fileIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
					startActivity(fileIntent);
					break;
				}
				case "OPEN_WORK_DIRECTORY": {
					if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
						var documentPackage = getDocumentsUiPackage();
						if (documentPackage == null)
							break;
						final var EXTERNAL_STORAGE_PROVIDER_AUTHORITY = "com.android.externalstorage.documents";
						final var DOCUMENT_ID_PRIMARY = "primary";
						final var DOCUMENT_ID_PRIMARY_ANDROID_DATA = "primary:Android/data/" + context.getApplicationContext().getPackageName() + "/files/EDOPro";
						final var TREE_URI_PRIMARY_ANDROID = DocumentsContract.buildTreeDocumentUri(EXTERNAL_STORAGE_PROVIDER_AUTHORITY, DOCUMENT_ID_PRIMARY);
						final var DOCUMENT_URI_ANDROID_DATA = DocumentsContract.buildDocumentUriUsingTree(TREE_URI_PRIMARY_ANDROID, DOCUMENT_ID_PRIMARY_ANDROID_DATA);
						Intent documentViewerIntent = new Intent(Intent.ACTION_VIEW)
								.setDataAndType(DOCUMENT_URI_ANDROID_DATA, DocumentsContract.Document.MIME_TYPE_DIR)
								.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).setPackage(documentPackage);
						if (documentViewerIntent.resolveActivity(getPackageManager()) != null)
							startActivity(documentViewerIntent);
					}
					break;
				}
			}
		}
	};

	@RequiresApi(Build.VERSION_CODES.R)
	private String getDocumentsUiPackage() {
		var packageInfos = getPackageManager().getPackagesHoldingPermissions(new String[]{android.Manifest.permission.MANAGE_DOCUMENTS}, 0);
		for (final var packageinfo : packageInfos) {
			if (packageinfo.packageName.endsWith(".documentsui"))
				return packageinfo.packageName;
		}
		return null;
	}

	@SuppressWarnings({"unused", "deprecation"})
	public void launchWindbot(String parameters) {
		if (!use_windbot)
			return;
		var intent = new Intent();
		intent.putExtra("args", parameters);
		intent.setAction("RUN_WINDBOT");
		LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
	}

	@SuppressWarnings({"unused", "deprecation"})
	public void addWindbotDatabase(String database) {
		if (!use_windbot)
			return;
		var intent = new Intent();
		intent.putExtra("args", database);
		intent.setAction("ATTACH_WINDBOT_DATABASE");
		LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
	}

	@SuppressWarnings({"unused", "deprecation"})
	public void showDialog(String current) {
		// with the second screen up, type on its own keyboard instead of a popup over the game
		if (dualScreen != null && dualScreen.showKeyboard(current))
			return;
		showSystemDialog(current);
	}

	/** Android's own keyboard in a small dialog (also reachable from the companion keyboard). */
	@SuppressWarnings("deprecation")
	void showSystemDialog(String current) {
		var intent = new Intent();
		intent.putExtra("current", current);
		intent.setAction("INPUT_TEXT");
		LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
	}

	@SuppressWarnings({"unused", "deprecation"})
	public void showComboBox(String[] parameters) {
		var intent = new Intent();
		intent.putExtra("args", parameters);
		intent.setAction("MAKE_CHOICE");
		LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
	}

	@SuppressWarnings({"unused", "deprecation"})
	public void installUpdate(String path) {
		try {
			var file = new File(getFilesDir(), "should_copy_update");
			if (!file.createNewFile()) {
				Log.e("EDOPro", "error when creating should_copy_update file:");
			}
		} catch (Exception e) {
			Log.e("EDOPro", "error when creating should_copy_update file: " + e.getMessage());
		}
		var intent = new Intent();
		intent.putExtra("args", path);
		intent.setAction("INSTALL_UPDATE");
		LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
	}

	@SuppressWarnings("unused")
	public void openUrl(String url) {
		Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
		startActivity(browserIntent);
	}

	@SuppressWarnings({"unused", "deprecation"})
	public void openFile(String path) {
		var intent = new Intent();
		intent.putExtra("args", path);
		intent.setAction("OPEN_SCRIPT");
		LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
	}

	@SuppressWarnings({"unused", "deprecation"})
	public void showErrorDialog(String context, String message) {
		var intent = new Intent();
		intent.putExtra("context", context);
		intent.putExtra("message", message);
		intent.setAction("SHOW_ERROR_WINDOW");
		LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
	}

	@SuppressWarnings({"unused", "deprecation"})
	public void shareFile(String path) {
		var intent = new Intent();
		intent.putExtra("args", path);
		intent.setAction("SHARE_FILE");
		LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
	}

	@SuppressWarnings({"unused", "deprecation"})
	public void openWorkdir() {
		var intent = new Intent();
		intent.setAction("OPEN_WORK_DIRECTORY");
		LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
	}

	@SuppressWarnings("unused")
	public float getDensity() {
		return getResources().getDisplayMetrics().density;
	}

	@SuppressWarnings("unused")
	public int getDisplayWidth() {
		return getResources().getDisplayMetrics().widthPixels;
	}

	@SuppressWarnings("unused")
	public int getDisplayHeight() {
		return getResources().getDisplayMetrics().heightPixels;
	}

	@SuppressWarnings("unused")
	public byte[][] getLocalIpAddresses() {
		var ret = new LinkedList<byte[]>();
		try {
			for (var intf : Collections.list(NetworkInterface.getNetworkInterfaces())) {
				if (!intf.isUp() || intf.isLoopback())
					continue;
				for (var addr : Collections.list(intf.getInetAddresses())) {
					if (!(addr instanceof Inet4Address) && !(addr instanceof Inet6Address))
						continue;
					ret.add(addr.getAddress());
				}
			}
		} catch (Exception ignored) {
		}
		return ret.toArray(new byte[ret.size()][]);
	}

	@SuppressWarnings("unused")
	public void setClipboard(final String text) {
		EpNativeActivity.this.runOnUiThread(() -> ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
				.setPrimaryClip(ClipData.newPlainText("", text)));
	}

	final private Object lock = new Object();

	class RunnableObject implements Runnable {
		public String result = "";

		public void run() {
			var clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
			if (!(clipboard.hasPrimaryClip()) || clipboard.getPrimaryClip() == null || (clipboard.getPrimaryClipDescription() == null)
					|| !(clipboard.getPrimaryClipDescription().hasMimeType(MIMETYPE_TEXT_PLAIN))) {
				result = "";
			} else {
				var clip = clipboard.getPrimaryClip();
				result = clip.getItemAt(0).getText().toString();
			}
			synchronized (lock) {
				lock.notify();
			}
		}
	}

	@SuppressWarnings("unused")
	public String getClipboard() {
		var myRunnable = new RunnableObject();
		synchronized (lock) {
			EpNativeActivity.this.runOnUiThread(myRunnable);
			try {
				lock.wait(); // unlocks myRunable while waiting
			} catch (InterruptedException e) {
				return "";
			}
		}
		return myRunnable.result;
	}

	@SuppressWarnings("unused")
	@RequiresApi(Build.VERSION_CODES.R)
	public boolean contentUriRemoveFile(String uriString) {
		return storage.contentUriRemoveFile(uriString);
	}

	@SuppressWarnings("unused")
	@RequiresApi(Build.VERSION_CODES.R)
	public boolean contentUriCreateDirectory(String dirUri) {
		return storage.contentUriCreateDirectory(dirUri);
	}

	@SuppressWarnings("unused")
	@RequiresApi(Build.VERSION_CODES.R)
	public int openContentUri(String uriString, String mode) {
		return storage.openContentUri(uriString, mode);
	}

	@SuppressWarnings("unused")
	@RequiresApi(Build.VERSION_CODES.R)
	public String[] listFolderUri(String uriString) {
		return storage.listFolderUri(uriString);
	}

	/* Dual screen companion: called from native code (porting_android.cpp), any thread. */

	@SuppressWarnings("unused")
	public void dualScreenShowCard(int code, String name, String info, String data, String setName, String passcode, String text, byte[] image) {
		if (dualScreen != null)
			dualScreen.showCard(code, name, info, data, setName, passcode, text, image);
	}

	@SuppressWarnings("unused")
	public void dualScreenClearCard() {
		if (dualScreen != null)
			dualScreen.clearCard();
	}

	@SuppressWarnings("unused")
	public void dualScreenAddLog(String line) {
		if (dualScreen != null)
			dualScreen.addLog(line);
	}

	@SuppressWarnings("unused")
	public void dualScreenClearLog() {
		if (dualScreen != null)
			dualScreen.clearLog();
	}

	@SuppressWarnings("unused")
	public void dualScreenAddChat(String line) {
		if (dualScreen != null)
			dualScreen.addChat(line);
	}

	@SuppressWarnings("unused")
	public void dualScreenClearChat() {
		if (dualScreen != null)
			dualScreen.clearChat();
	}

	@SuppressWarnings("unused")
	public void dualScreenControls(String snapshot) {
		if (dualScreen != null)
			dualScreen.setControls(snapshot);
	}

	@SuppressWarnings("unused")
	public void dualScreenController(boolean active) {
		if (dualScreen != null)
			dualScreen.setController(active);
	}

	@SuppressWarnings("unused")
	public void dualScreenCardImage(int code, byte[] image) {
		if (dualScreen != null)
			dualScreen.cardImage(code, image);
	}

	/** Back button, asked by the game first: true when the second screen handled it. */
	@SuppressWarnings("unused")
	public boolean dualScreenBack(boolean soft) {
		return dualScreen != null && dualScreen.back(soft);
	}

	@SuppressWarnings("unused")
	public void dualScreenKeyboardHint(int flags) {
		if (dualScreen != null)
			dualScreen.keyboardHint(flags);
	}

	@SuppressWarnings("unused")
	/** Settings > Controls: the button pressed while it was waiting for one. */
	public void dualScreenCaptured(String code) {
		if (dualScreen != null)
			dualScreen.onCaptured(code);
	}

	public void dualScreenNav(String cmd) {
		if (dualScreen != null)
			dualScreen.nav(cmd);
	}

	@SuppressWarnings("unused")
	public void dualScreenPadPressed(String which) {
		if (dualScreen != null)
			dualScreen.padPressed(which);
	}

	@SuppressWarnings("unused")
	/** The game's skin was reloaded and dropped our backgrounds: paint them again. */
	public void dualScreenRefreshBackground() {
		if (dualScreen != null)
			dualScreen.applyGameBackground();
	}

	public void dualScreenNextTab() {
		if (dualScreen != null)
			dualScreen.nextTab();
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onDestroy() {
		if (isFinishing())
			CrashReport.markCleanExit(this);
		super.onDestroy();
		LocalBroadcastManager.getInstance(this).unregisterReceiver(myReceiver);
	}
}

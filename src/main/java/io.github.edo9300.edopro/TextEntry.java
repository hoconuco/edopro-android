package io.github.edo9300.edopro;

import android.app.AlertDialog;
import android.text.InputType;
import android.view.KeyEvent;
import android.widget.EditText;

public class TextEntry {

	private AlertDialog mTextInputDialog;
	private EditText mTextInputWidget;

	public void Show(android.content.Context context, String current) {
		mTextInputWidget = new EditText(context);
		mTextInputWidget.setMinWidth(300);
		mTextInputWidget.setInputType(InputType.TYPE_CLASS_TEXT);
		mTextInputWidget.setText(current);

		mTextInputWidget.setOnKeyListener((view, KeyCode, event) -> {
			if (KeyCode == KeyEvent.KEYCODE_ENTER) {
				pushResult(mTextInputWidget.getText().toString(), true);
				return true;
			}
			return false;
		});

		// the keyboard's own Done/Send key confirms too, not only a hardware Enter
		mTextInputWidget.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
		mTextInputWidget.setOnEditorActionListener((view, actionId, event) -> {
			pushResult(mTextInputWidget.getText().toString(), true);
			return true;
		});

		mTextInputDialog = new AlertDialog.Builder(context)
				.setView(mTextInputWidget)
				.setPositiveButton(android.R.string.ok, (dialog, which) -> pushResult(mTextInputWidget.getText().toString(), true))
				.setOnCancelListener(dialog -> pushResult(mTextInputWidget.getText().toString(), false))
				.create();

		mTextInputDialog.show();
	}

	private boolean done = false;

	private void pushResult(String text, boolean isenter) {
		// Enter can arrive both as a key and as the keyboard's action: answer once
		if (done)
			return;
		done = true;
		EpNativeActivity.putMessageBoxResult(text, isenter);
		mTextInputDialog.dismiss();
	}
}

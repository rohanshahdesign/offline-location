package com.rohanshah.towerping;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Receives a text shared or selected in a messages app and hands it to the main screen. Shows nothing itself. */
public class TextActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        CharSequence t = getIntent().getCharSequenceExtra(Intent.ACTION_PROCESS_TEXT.equals(getIntent().getAction()) ? Intent.EXTRA_PROCESS_TEXT : Intent.EXTRA_TEXT);
        startActivity(new Intent(this, MainActivity.class).putExtra("text", t == null ? "" : t.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}

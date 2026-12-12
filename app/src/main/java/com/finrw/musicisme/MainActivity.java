package com.finrw.musicisme;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

// Tahap 1: layar sederhana untuk memastikan APK berhasil dibuat dan terpasang.
public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(Color.parseColor("#0c1424"));
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Music Is Me");
        title.setTextColor(Color.WHITE);
        title.setTextSize(32);
        title.setGravity(Gravity.CENTER);

        TextView info = new TextView(this);
        info.setText("Tahap 1 berhasil ✅\nAplikasi Android sudah terpasang.\n\nAndroid " + Build.VERSION.RELEASE);
        info.setTextColor(Color.parseColor("#c7baff"));
        info.setTextSize(16);
        info.setGravity(Gravity.CENTER);
        info.setPadding(0, pad, 0, pad);

        Button web = new Button(this);
        web.setText("Buka versi web");
        web.setOnClickListener(v -> startActivity(
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://finrw.github.io/MusicIsMe/"))));

        layout.addView(title);
        layout.addView(info);
        layout.addView(web);
        setContentView(layout);
    }
}

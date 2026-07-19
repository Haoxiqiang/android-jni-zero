package com.example.jnizero;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Runs Java -> C++ and C++ -> Java calls when the activity starts. */
public final class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        TextView result = new TextView(this);
        result.setTextSize(20);
        result.setText(
                getString(
                        R.string.result_format,
                        JniZeroDemo.greeting("AGP"),
                        JniZeroDemo.add(20, 22)));

        LinearLayout content = new LinearLayout(this);
        content.setGravity(Gravity.CENTER);
        content.setPadding(48, 48, 48, 48);
        content.addView(result);
        setContentView(content);
    }
}

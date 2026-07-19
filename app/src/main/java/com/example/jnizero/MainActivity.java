package com.example.jnizero;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.InvocationTargetException;

/** Runs Java -> C++ and C++ -> Java calls when the activity starts. */
public final class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        TextView result = new TextView(this);
        result.setTextSize(20);
        String text =
                getString(
                        R.string.result_format,
                        JniZeroDemo.greeting("AGP"),
                        JniZeroDemo.add(20, 22));
        String debugMatrixResult = runDebugTypeMatrix();
        if (!debugMatrixResult.isEmpty()) text += "\n" + debugMatrixResult;
        result.setText(text);

        LinearLayout content = new LinearLayout(this);
        content.setGravity(Gravity.CENTER);
        content.setPadding(48, 48, 48, 48);
        content.addView(result);
        setContentView(content);
    }

    private static String runDebugTypeMatrix() {
        try {
            Class<?> fixture =
                    Class.forName("dev.chromium.jnizero.compiletest.JniStandardTypes");
            return (String) fixture.getMethod("runAll").invoke(null);
        } catch (ClassNotFoundException ignored) {
            // Test fixtures are intentionally absent from release variants.
            return "";
        } catch (IllegalAccessException | NoSuchMethodException e) {
            throw new AssertionError("Invalid JNI standard type fixture", e);
        } catch (InvocationTargetException e) {
            throw new AssertionError("JNI standard type matrix failed", e.getCause());
        }
    }
}

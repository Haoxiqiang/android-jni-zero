package com.example.jnizero;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.chromium.jnizero.alpha.AlphaBridge;
import dev.chromium.jnizero.beta.BetaCoreBridge;
import dev.chromium.jnizero.beta.BetaMediaBridge;
import java.lang.reflect.InvocationTargetException;

/** Runs Java -> C++ and C++ -> Java calls when the activity starts. */
public final class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        JniZeroExtensions.installClassLoader();
        boolean reverseLibraries = getIntent().getBooleanExtra("reverse_libraries", false);
        if (reverseLibraries) {
            BetaMediaBridge.scale(7, 6);
            BetaCoreBridge.subtract(50, 8);
            AlphaBridge.multiply(6, 7);
        }

        TextView result = new TextView(this);
        result.setTextSize(20);
        String text =
                getString(
                        R.string.result_format,
                        JniZeroDemo.greeting("AGP"),
                        JniZeroDemo.add(20, 22),
                        AlphaBridge.multiply(6, 7),
                        AlphaBridge.label("library"),
                        BetaCoreBridge.subtract(50, 8),
                        BetaMediaBridge.scale(7, 6));
        text += "\n" + JniZeroExtensions.runChecks(reverseLibraries);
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

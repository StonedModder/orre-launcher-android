package dev.stonedmodder.execprobe;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

/**
 * Runs the three execution experiments on start and shows the verdict on screen, so the answer is
 * readable on a real handheld as well as from logcat.
 */
public final class MainActivity extends Activity {
    private static final String TAG = "ExecProbe";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView view = new TextView(this);
        view.setTextSize(18f);
        view.setPadding(48, 96, 48, 48);
        setContentView(view);

        String result;
        try {
            result = Probe.run(getFilesDir().getAbsolutePath(),
                               getApplicationInfo().nativeLibraryDir);
        } catch (Throwable t) {
            result = "probe threw: " + t;
        }
        String abi = android.os.Build.SUPPORTED_ABIS.length > 0 ? android.os.Build.SUPPORTED_ABIS[0] : "?";
        String line = "sdk=" + android.os.Build.VERSION.SDK_INT
                + " abi=" + abi + " targetSdk=" + getApplicationInfo().targetSdkVersion
                + "\n\n" + result
                + "\n\n0 = the mapped byte was really called.";
        Log.i(TAG, line);
        view.setText(line);
    }
}

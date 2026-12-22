package com.playstation.runsackboyrun;

import android.app.AlertDialog;
import android.app.NativeActivity;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import java.util.List;

/** The game's activity. The native code runs in it and calls {@link JNI}. */
public class RSBR extends NativeActivity {
    static RSBR instance;

    private JNI jni;
    private SurfaceView view;
    private Point surfaceSize;
    private AlertDialog nameDialog;

    @Override
    protected void onCreate(Bundle state) {
        instance = this;
        jni = new JNI();
        // The save file carries this ID, but the patched game no longer compares it.
        jni.SetUniqueDeviceID("00000000-0000-0000-0000-000000000000");
        jni.SetFilesDir(getFilesDir().getPath(), "ID0");
        JNI.SetPlayerName(prefs().getString("name", PlayerName.DEFAULT));
        super.onCreate(state);

        getWindow().takeSurface(null);
        getWindow().setDecorFitsSystemWindows(false);
        view = new SurfaceView(this);
        view.getHolder().addCallback(this);
        // Keep the Back gesture off the screen edges, a run is played by touches everywhere.
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                v.setSystemGestureExclusionRects(List.of(new Rect(0, 0, r - l, b - t))));
        fitSurface();
        setContentView(view);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideBars();
    }

    /**
     * Gives the game the whole window, lying down, even while the phone still turns: one surface pixel is then one
     * touch pixel. The menus keep a distance from the edges, the same on both sides as the phone can turn around.
     * Returns whether the size is new.
     */
    private boolean fitSurface() {
        WindowMetrics metrics = getWindowManager().getCurrentWindowMetrics();
        Rect window = metrics.getBounds();
        Point size = new Point(Math.max(window.width(), window.height()), Math.min(window.width(), window.height()));
        if (size.equals(surfaceSize)) return false;
        surfaceSize = size;
        Insets cutout = metrics.getWindowInsets().getInsets(WindowInsets.Type.displayCutout());
        int side = Math.max(cutout.left, cutout.right), top = Math.max(cutout.top, cutout.bottom);
        boolean upright = window.width() < window.height();
        float density = getResources().getDisplayMetrics().density;
        JNI.SetEdges(Math.max(Math.round(44 * density), upright ? top : side),
                Math.max(Math.round(14 * density), upright ? side : top));
        view.getHolder().setFixedSize(size.x, size.y);
        return true;
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (!fitSurface()) return;
        // An unfolded phone or another resolution. The game reads its size only from a new surface.
        view.setVisibility(View.GONE);
        view.post(() -> view.setVisibility(View.VISIBLE));
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("player", MODE_PRIVATE);
    }

    private void hideBars() {
        WindowInsetsController bars = getWindow().getInsetsController();
        bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(WindowInsets.Type.systemBars());
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) return;
        hideBars();
        Music.setBackground(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        jni.JNIEnterBackgroundState();
        Music.setBackground(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Music.setBackground(false);
    }

    @Override
    protected void onDestroy() {
        if (nameDialog != null) nameDialog.dismiss();
        Music.stop();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (jni.Back()) moveTaskToBack(true);
    }

    void askName() {
        if (nameDialog != null || isFinishing()) return;
        EditText field = new EditText(this);
        field.setTypeface(Typeface.createFromAsset(getAssets(), "fonts/GloberHeavy.ttf"));
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(PlayerName.MAX),
                (typed, from, to, old, start, end) -> typed.subSequence(from, to).chars()
                        .allMatch(c -> PlayerName.drawable((char) c)) ? null : ""});
        field.setText(prefs().getString("name", PlayerName.DEFAULT));
        field.selectAll();
        FrameLayout box = new FrameLayout(this);
        int side = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(side, 0, side, 0);
        box.addView(field);
        nameDialog = new AlertDialog.Builder(this).setTitle("Player name").setView(box)
                .setPositiveButton("OK", (d, w) -> saveName(field.getText()))
                .setNegativeButton("Cancel", null)
                .setOnDismissListener(d -> nameDialog = null)
                .create();
        field.setOnEditorActionListener((v, action, key) -> {
            saveName(field.getText());
            if (nameDialog != null) nameDialog.dismiss();
            return true;
        });
        nameDialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        nameDialog.show();
        field.requestFocus();
    }

    private void saveName(CharSequence typed) {
        String name = PlayerName.clean(typed);
        prefs().edit().putString("name", name).apply();
        JNI.SetPlayerName(name);
    }
}

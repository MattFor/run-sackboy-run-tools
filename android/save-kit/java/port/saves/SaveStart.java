package port.saves;

import android.content.*;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import java.util.Arrays;

/** A provider only because Android starts it before the game: ends a stopped restore and adds the icon entries. */
public final class SaveStart extends ContentProvider {
    @Override
    public boolean onCreate() {
        Context context = getContext();
        try {
            SaveKit.archive(context).recover();
        } catch (Exception e) {
            Log.e("port.saves", "recovery", e);
        }
        if (Build.VERSION.SDK_INT >= 25) new Thread(() -> {
            try {
                ShortcutManager manager = context.getSystemService(ShortcutManager.class);
                if (manager != null) manager.addDynamicShortcuts(Arrays.asList(entry(SaveActivity.BACK_UP, "Back up save", 0), entry(SaveActivity.RESTORE, "Restore save", 1)));
            } catch (RuntimeException e) {
                Log.w("port.saves", "icon entries", e);
            }
        }, "save-entries").start();
        return true;
    }

    private ShortcutInfo entry(String action, String label, int rank) {
        Intent intent = new Intent(action).setClass(getContext(), SaveActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return new ShortcutInfo.Builder(getContext(), action).setShortLabel(label).setIcon(arrow(rank == 0)).setIntent(intent).setRank(rank).build();
    }

    /** An arrow into a tray, or out of it. */
    private static Icon arrow(boolean down) {
        Bitmap bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xffffffff);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xff303840);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(10);
        Path path = new Path();
        path.moveTo(62, 112);
        path.lineTo(62, 132);
        path.lineTo(130, 132);
        path.lineTo(130, 112);
        path.moveTo(96, 58);
        path.lineTo(96, 112);
        path.moveTo(76, down ? 92 : 78);
        path.lineTo(96, down ? 112 : 58);
        path.lineTo(116, down ? 92 : 78);
        canvas.drawPath(path, paint);
        return Build.VERSION.SDK_INT >= 26 ? Icon.createWithAdaptiveBitmap(bitmap) : Icon.createWithBitmap(bitmap);
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String where, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String where, String[] args) {
        return 0;
    }
}

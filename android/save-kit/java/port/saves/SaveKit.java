package port.saves;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Process;

import java.io.File;
import java.util.*;

/** What the phone entries and the computer door share. */
final class SaveKit {
    private SaveKit() {
    }

    static SaveArchive archive(Context context) {
        Map<String, File> roots = new LinkedHashMap<>();
        roots.put("data", context.getDataDir());
        File external = context.getExternalFilesDir(null);
        if (external != null) roots.put("external", external.getParentFile());
        List<String> skip = new ArrayList<>(Arrays.asList("data/cache", "data/code_cache", "data/no_backup", "data/lib", "external/cache"));
        try {
            Bundle meta = context.getPackageManager().getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA).metaData;
            String more = meta == null ? null : meta.getString("port.saves.skip");
            if (more != null) skip.addAll(Arrays.asList(more.trim().split("\\s*,\\s*")));
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
        return new SaveArchive(context.getPackageName(), roots, skip);
    }

    /** The name under the icon as a file name: "Card Wars" gives "card-wars". */
    static String name(Context context) {
        String label = context.getApplicationInfo().loadLabel(context.getPackageManager()).toString();
        String name = label.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return name.isEmpty() ? context.getPackageName() : name;
    }

    static File file(Context context) {
        return new File(context.getCacheDir(), "save-" + Process.myPid() + "-" + System.nanoTime() + ".zip");
    }

    /** Ends the game, so that it cannot write its old state over the restored save. */
    static void stopGame(Context context) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        List<ActivityManager.RunningAppProcessInfo> running = manager.getRunningAppProcesses();
        if (running != null) {
            for (ActivityManager.RunningAppProcessInfo process : running) {
                if (process.uid != Process.myUid() || process.pid == Process.myPid()) continue;
                Process.killProcess(process.pid);
                for (int i = 0; i < 40 && new File("/proc/" + process.pid).exists(); i++) android.os.SystemClock.sleep(50);
            }
        }
        for (ActivityManager.AppTask task : manager.getAppTasks()) {
            android.content.ComponentName base = task.getTaskInfo().baseActivity;
            if (base == null || !base.getClassName().equals(SaveActivity.class.getName())) task.finishAndRemoveTask();
        }
    }
}

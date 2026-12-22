package port.saves;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import java.io.*;
import java.security.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** "Back up save" and "Restore save": Android's own file picker, so no permission is needed. */
public final class SaveActivity extends Activity {
    static final String BACK_UP = "port.saves.BACK_UP";
    static final String RESTORE = "port.saves.RESTORE";

    private String game;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        game = getApplicationInfo().loadLabel(getPackageManager()).toString();
        if (state != null) return;
        boolean backUp = BACK_UP.equals(getIntent().getAction());
        Intent pick = new Intent(backUp ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        if (backUp) {
            String time = new SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.ROOT).format(new Date());
            pick.setType("application/zip").putExtra(Intent.EXTRA_TITLE, SaveKit.name(this) + "-save-" + time + ".zip");
        } else {
            pick.setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
        }
        try {
            startActivityForResult(pick, backUp ? 1 : 2);
        } catch (ActivityNotFoundException e) {
            tell("This phone has no file picker.");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (uri == null) finish();
        else if (request == 1) work("Backing up…", "Save backed up", () -> backUp(uri));
        else dialog().setTitle("Restore save").setMessage("Replace the save of " + game + " with this backup? The progress in the game now is lost.")
                .setNegativeButton("Cancel", (d, w) -> finish()).setOnCancelListener(d -> finish())
                .setPositiveButton("Restore", (d, w) -> work("Restoring…", "Save restored", () -> restore(uri))).show();
    }

    private void backUp(Uri uri) throws IOException {
        File zip = SaveKit.file(this);
        try {
            SaveKit.archive(this).pack(zip);
            byte[] want;
            try (InputStream in = new FileInputStream(zip); OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                want = copy(in, out);
            }
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (!Arrays.equals(want, copy(in, null))) throw new IOException("The file did not arrive complete.");
            }
        } catch (IOException | RuntimeException e) {
            try {
                android.provider.DocumentsContract.deleteDocument(getContentResolver(), uri);
            } catch (Exception ignored) {
                // The message below matters more
            }
            throw e;
        } finally {
            zip.delete();
        }
    }

    private void restore(Uri uri) throws IOException {
        File zip = SaveKit.file(this);
        try {
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(zip)) {
                copy(in, out);
            }
            SaveKit.archive(this).restore(zip, () -> SaveKit.stopGame(this));
        } finally {
            zip.delete();
        }
    }

    /** Copies when there is a target, and returns the SHA-256. */
    private static byte[] copy(InputStream in, OutputStream out) throws IOException {
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) {
                hash.update(buffer, 0, n);
                if (out != null) out.write(buffer, 0, n);
            }
            return hash.digest();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private interface Job {
        void run() throws IOException;
    }

    private void work(String doing, String done, Job job) {
        AlertDialog busy = dialog().setMessage(doing).setCancelable(false).show();
        new Thread(() -> {
            String error = null;
            try {
                job.run();
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String message = error;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy.dismiss();
                if (message != null) tell(message);
                else {
                    Toast.makeText(this, done, Toast.LENGTH_LONG).show();
                    finish();
                }
            });
        }, "save-work").start();
    }

    private void tell(String message) {
        dialog().setTitle(game).setMessage(message).setPositiveButton("OK", (d, w) -> finish()).setOnCancelListener(d -> finish()).show();
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }
}

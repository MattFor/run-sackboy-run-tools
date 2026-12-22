package port.saves;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;

import java.io.*;

/** The door for a computer over adb. The manifest lets only holders of android.permission.DUMP in: the adb shell. */
public final class SaveProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        return true;
    }

    /** Read: a new backup. Write: a backup that the call "restore" then puts in place. */
    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        getContext().enforceCallingPermission("android.permission.DUMP", null);
        if (!mode.equals("r"))
            return ParcelFileDescriptor.open(upload(), ParcelFileDescriptor.parseMode("rwt"));
        File zip = SaveKit.file(getContext());
        try {
            SaveKit.archive(getContext()).pack(zip);
            return ParcelFileDescriptor.open(zip, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        } finally {
            zip.delete();
        }
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        getContext().enforceCallingPermission("android.permission.DUMP", null);
        Bundle result = new Bundle();
        if (method.equals("name")) result.putString("name", SaveKit.name(getContext()));
        if (!method.equals("restore")) return result;
        File zip = upload();
        try {
            SaveKit.archive(getContext()).restore(zip, () -> SaveKit.stopGame(getContext()));
            result.putString("restore", "ok");
        } catch (IOException | RuntimeException e) {
            result.putString("restore", "failed: " + e.getMessage());
        } finally {
            zip.delete();
        }
        return result;
    }

    private File upload() {
        return new File(getContext().getCacheDir(), "save-upload.zip");
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return "application/zip";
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

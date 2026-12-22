package port.saves;

import java.io.*;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;

/** Packs the save folders of one app into a zip and puts them back all together or not at all. No Android here. */
final class SaveArchive {
    private static final String NOTE = "save-backup.txt";
    private static final String WORK = ".port-saves";
    private static final Object LOCK = new Object();
    /** For the test: runs before each change on disk. */
    static Runnable beforeChange = () -> {};

    private final String app;
    private final Map<String, File> roots;
    private final Set<String> skip;

    /** @param skip paths such as "data/cache" that are neither saved nor replaced */
    SaveArchive(String app, Map<String, File> roots, Collection<String> skip) {
        this.app = app;
        this.roots = new LinkedHashMap<>(roots);
        this.skip = new HashSet<>(skip);
        for (String root : roots.keySet()) this.skip.add(root + "/" + WORK);
    }

    void pack(File zip) throws IOException {
        int files = 0;
        try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zip)))) {
            out.putNextEntry(new ZipEntry(NOTE));
            out.write(("app=" + app + "\n").getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            for (Map.Entry<String, File> root : roots.entrySet()) files += add(out, root.getKey(), root.getValue());
        }
        if (files == 0) throw new IOException("There is no save yet.");
        check(zip);
    }

    private int add(ZipOutputStream out, String name, File dir) throws IOException {
        int files = 0;
        for (File file : children(dir)) {
            String path = name + "/" + file.getName();
            if (skip.contains(path) || Files.isSymbolicLink(file.toPath())) continue;
            if (file.isDirectory()) {
                ZipEntry entry = new ZipEntry(path + "/");
                out.putNextEntry(entry);
                out.closeEntry();
                files += add(out, path, file);
            } else if (file.isFile()) {
                try (InputStream in = new FileInputStream(file)) {
                    ZipEntry entry = new ZipEntry(path);
                    entry.setTime(file.lastModified());
                    out.putNextEntry(entry);
                    copy(in, out);
                    out.closeEntry();
                    files++;
                }
            }
        }
        return files;
    }

    /** Fails when the file is cut off, belongs to another app, or names a path outside the save folders. */
    void check(File zip) throws IOException {
        try (ZipFile file = new ZipFile(zip)) {
            ZipEntry note = file.getEntry(NOTE);
            if (note == null) throw new IOException("This file is not a save backup.");
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            try (InputStream in = file.getInputStream(note)) {
                copy(in, text);
            }
            if (!text.toString("UTF-8").equals("app=" + app + "\n"))
                throw new IOException("This backup belongs to another game.");
            for (ZipEntry entry : Collections.list(file.entries()))
                if (!entry.getName().equals(NOTE)) target(entry.getName(), "");
        } catch (ZipException e) {
            throw new IOException("This file is damaged or is not a save backup.", e);
        }
    }

    /** @param stopGame runs after the backup is fully read, before the save is replaced */
    void restore(File zip, Runnable stopGame) throws IOException {
        check(zip);
        synchronized (LOCK) {
            try (Closeable ignored = lock()) {
                rollBack();
                try {
                    unpack(zip);
                    stopGame.run();
                    swap();
                } catch (IOException | RuntimeException e) {
                    rollBack();
                    throw e;
                }
                cleanUp();
            }
        }
    }

    /** Ends a restore that the system stopped half way. Call it before the game reads its save. */
    void recover() throws IOException {
        boolean stopped = false;
        for (File root : roots.values()) stopped |= work(root, "").isDirectory();
        if (!stopped) return;
        synchronized (LOCK) {
            try (Closeable ignored = lock()) {
                rollBack();
            }
        }
    }

    private void unpack(File zip) throws IOException {
        // A zip has each name twice and no checksum for it, so both lists must agree
        Set<String> names = new HashSet<>();
        try (ZipFile file = new ZipFile(zip)) {
            for (ZipEntry entry : Collections.list(file.entries())) names.add(entry.getName());
        }
        for (File root : roots.values()) makeDir(work(root, "new"));
        // ZipInputStream compares checksums, ZipFile does not
        try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
            for (ZipEntry entry; (entry = in.getNextEntry()) != null; ) {
                if (!names.remove(entry.getName())) throw new IOException("This backup is damaged.");
                if (entry.getName().equals(NOTE)) continue;
                File target = target(entry.getName(), "new");
                if (skipped(entry.getName())) continue;
                if (entry.isDirectory()) {
                    makeDir(target);
                    continue;
                }
                makeDir(target.getParentFile());
                try (FileOutputStream out = new FileOutputStream(target)) {
                    copy(in, out);
                    out.getFD().sync();
                }
                if (entry.getTime() > 0) target.setLastModified(entry.getTime());
            }
        }
        if (!names.isEmpty()) throw new IOException("This backup is damaged.");
    }

    // States on disk: moving = some old files are away; old = all are away, new ones come in; done = only waste is left
    private void swap() throws IOException {
        for (Map.Entry<String, File> root : roots.entrySet()) {
            File moving = work(root.getValue(), "moving");
            makeDir(moving);
            moveAll(root.getKey(), root.getValue(), moving);
            move(moving, work(root.getValue(), "old"));
            moveAll("", work(root.getValue(), "new"), root.getValue());
            moveDeepSkips(root.getKey(), work(root.getValue(), "old"), root.getValue());
        }
        makeDir(work(first(), "done"));
    }

    /** Skipped paths below the first level lie in a folder that is replaced, so they must change over on their own. */
    private void moveDeepSkips(String name, File from, File to) throws IOException {
        for (String path : skip) {
            String rest = path.substring(path.indexOf('/') + 1);
            if (!path.startsWith(name + "/") || rest.indexOf('/') < 0 || skipped(path.substring(0, path.lastIndexOf('/')))) continue;
            File old = new File(from, rest), now = new File(to, rest);
            if (!old.exists() || now.exists()) continue;
            makeDir(now.getParentFile());
            move(old, now);
        }
    }

    private boolean skipped(String path) {
        for (int end = path.length(); end > 0; end = path.lastIndexOf('/', end - 1))
            if (skip.contains(path.substring(0, end))) return true;
        return false;
    }

    private void rollBack() throws IOException {
        if (!work(first(), "done").isDirectory()) {
            for (Map.Entry<String, File> root : roots.entrySet()) {
                File old = work(root.getValue(), "old");
                if (old.isDirectory()) {
                    moveDeepSkips(root.getKey(), root.getValue(), old);
                    for (File file : children(root.getValue()))
                        if (!skip.contains(root.getKey() + "/" + file.getName())) delete(file);
                    // "moving" again: a second stop must not delete files that are already back
                    move(old, work(root.getValue(), "moving"));
                }
                File moving = work(root.getValue(), "moving");
                if (moving.isDirectory()) moveAll("", moving, root.getValue());
            }
        }
        cleanUp();
    }

    private void cleanUp() throws IOException {
        for (File root : roots.values())
            for (String step : new String[]{"new", "moving", "old"}) delete(work(root, step));
        delete(work(first(), "done"));
        for (File root : roots.values()) delete(work(root, ""));
    }

    private void moveAll(String name, File from, File to) throws IOException {
        for (File file : children(from))
            if (!skip.contains(name + "/" + file.getName()) && !Files.isSymbolicLink(file.toPath()))
                move(file, new File(to, file.getName()));
    }

    /** The file for a path of the zip, in the given work step of its root. */
    private File target(String path, String step) throws IOException {
        int slash = path.indexOf('/');
        File root = slash < 0 ? null : roots.get(path.substring(0, slash));
        String rest = path.substring(slash + 1);
        if (path.startsWith("external/") && root == null) throw new IOException("The phone storage is not ready.");
        if (root == null || rest.isEmpty() || rest.indexOf('\\') >= 0) throw new IOException("Wrong path in the backup.");
        for (String part : rest.split("/", -1))
            if (part.equals("..") || part.equals(".")) throw new IOException("Wrong path in the backup.");
        if (skip.contains(path.substring(0, slash + 1) + rest.split("/")[0])) throw new IOException("Wrong path in the backup.");
        return new File(work(root, step), rest);
    }

    private File first() {
        return roots.values().iterator().next();
    }

    private static File work(File root, String step) {
        File work = new File(root, WORK);
        return step.isEmpty() ? work : new File(work, step);
    }

    private Closeable lock() throws IOException {
        // Outside the work folder, which goes away while the lock is held
        File file = new File(first(), "cache/port-saves.lock");
        makeDir(file.getParentFile());
        RandomAccessFile handle = new RandomAccessFile(file, "rw");
        FileLock lock = handle.getChannel().lock();
        return () -> {
            lock.release();
            handle.close();
        };
    }

    private static File[] children(File dir) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) throw new IOException("Cannot read " + dir);
        Arrays.sort(files);
        return files;
    }

    private static void makeDir(File dir) throws IOException {
        beforeChange.run();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
    }

    private static void move(File from, File to) throws IOException {
        beforeChange.run();
        if (!from.renameTo(to)) throw new IOException("Cannot move " + from);
    }

    private static void delete(File file) throws IOException {
        if (file.isDirectory() && !Files.isSymbolicLink(file.toPath())) for (File child : children(file)) delete(child);
        beforeChange.run();
        Files.deleteIfExists(file.toPath());
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[1 << 16];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    }
}

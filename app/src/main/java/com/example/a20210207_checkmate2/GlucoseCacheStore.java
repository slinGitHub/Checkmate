package com.example.a20210207_checkmate2;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.util.ArrayList;
import java.util.Date;

/**
 * Fast binary cache for the glucose readings.
 *
 * <p>Replaces the previous {@code ObjectOutputStream} dump of the whole
 * {@code ArrayList<GlucoseEntry>}. Java serialization has to write class descriptors and set
 * every field reflectively, which cost 1.8-2.9 s to read 30 000 records - on the UI thread.
 * A flat {@link DataOutputStream} layout brings that down to a few dozen milliseconds.
 *
 * <p>Layout (all big-endian):
 * <pre>
 *   int  magic 'CMG1'
 *   int  version
 *   int  count
 *   count x { long dateMillis, int sgv, str dateString, str direction, str sensor }
 *   str = { boolean isNull, if !isNull: UTF }
 * </pre>
 *
 * <p>The legacy {@code glucoseDataRaw.dat} file is still read once and migrated automatically,
 * so an upgrade does not lose the cached history when the device happens to be offline.
 */
public final class GlucoseCacheStore {

    private static final String TAG = SpeedLog.TAG;

    private static final String FILE_NAME = "glucoseDataRaw.bin";
    private static final String TMP_FILE_NAME = "glucoseDataRaw.bin.tmp";
    private static final String LEGACY_FILE_NAME = "glucoseDataRaw.dat";

    private static final int MAGIC = 0x434D4731; // "CMG1"
    private static final int VERSION = 1;
    private static final int BUFFER_SIZE = 64 * 1024;

    private GlucoseCacheStore() {
    }

    /**
     * Reads the cached readings.
     *
     * @return the cached list (possibly empty) or {@code null} if nothing is cached yet.
     */
    public static ArrayList<GlucoseEntry> read(Context context) {
        long tStart = SystemClock.elapsedRealtime();

        File file = new File(context.getFilesDir(), FILE_NAME);
        if (file.exists()) {
            try {
                ArrayList<GlucoseEntry> data = readBinary(file);
                SpeedLog.note("LOCAL", "cache read (binary): " + data.size() + " records in "
                        + (SystemClock.elapsedRealtime() - tStart) + " ms");
                return data;
            } catch (IOException e) {
                Log.w(TAG, "Binary cache unreadable, falling back to legacy format", e);
            }
        }

        return migrateLegacy(context, tStart);
    }

    /** Writes the cache atomically (temp file + rename) so a crash cannot truncate it. */
    public static void write(Context context, ArrayList<GlucoseEntry> entries) throws IOException {
        long tStart = SystemClock.elapsedRealtime();

        File tmp = new File(context.getFilesDir(), TMP_FILE_NAME);
        DataOutputStream out =
                new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp), BUFFER_SIZE));
        try {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(entries.size());
            for (int i = 0; i < entries.size(); i++) {
                GlucoseEntry entry = entries.get(i);
                out.writeLong(entry.date == null ? 0L : entry.date.getTime());
                out.writeInt(entry.sgv);
                writeString(out, entry.dateString);
                writeString(out, entry.direction);
                writeString(out, entry.sensor);
            }
        } finally {
            out.close();
        }

        File target = new File(context.getFilesDir(), FILE_NAME);
        if (!tmp.renameTo(target)) {
            // renameTo does not always replace an existing file - delete first, then retry.
            if (target.exists() && !target.delete()) {
                tmp.delete();
                throw new IOException("Could not replace " + target);
            }
            if (!tmp.renameTo(target)) {
                tmp.delete();
                throw new IOException("Could not rename " + tmp + " to " + target);
            }
        }

        // The legacy file is no longer needed once we have written the new format.
        new File(context.getFilesDir(), LEGACY_FILE_NAME).delete();

        SpeedLog.note("DATA", "cache written: " + entries.size() + " records in "
                + (SystemClock.elapsedRealtime() - tStart) + " ms");
    }

    /** Deletes both the current and the legacy cache file. */
    public static void clear(Context context) {
        new File(context.getFilesDir(), FILE_NAME).delete();
        new File(context.getFilesDir(), TMP_FILE_NAME).delete();
        new File(context.getFilesDir(), LEGACY_FILE_NAME).delete();
    }

    //---------------------------------------------------------------------------------------------
    // Internals
    //---------------------------------------------------------------------------------------------

    private static ArrayList<GlucoseEntry> readBinary(File file) throws IOException {
        DataInputStream in =
                new DataInputStream(new BufferedInputStream(new FileInputStream(file), BUFFER_SIZE));
        try {
            if (in.readInt() != MAGIC) {
                throw new IOException("Bad magic, not a CheckMate cache file");
            }
            int version = in.readInt();
            if (version != VERSION) {
                throw new IOException("Unsupported cache version " + version);
            }

            int count = in.readInt();
            if (count < 0) {
                throw new IOException("Corrupt record count " + count);
            }

            ArrayList<GlucoseEntry> entries = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                long millis = in.readLong();
                int sgv = in.readInt();
                String dateString = readString(in);
                String direction = readString(in);
                String sensor = readString(in);
                entries.add(new GlucoseEntry(dateString,
                        millis == 0L ? null : new Date(millis), sgv, direction, sensor));
            }
            return entries;
        } finally {
            in.close();
        }
    }

    @SuppressWarnings("unchecked")
    private static ArrayList<GlucoseEntry> migrateLegacy(Context context, long tStart) {
        File legacy = new File(context.getFilesDir(), LEGACY_FILE_NAME);
        if (!legacy.exists()) {
            return null;
        }

        ArrayList<GlucoseEntry> data;
        try (ObjectInputStream in =
                     new ObjectInputStream(new BufferedInputStream(new FileInputStream(legacy)))) {
            data = (ArrayList<GlucoseEntry>) in.readObject();
        } catch (Exception e) {
            Log.w(TAG, "Legacy cache unreadable, ignoring it", e);
            return null;
        }

        SpeedLog.note("LOCAL", "migrated legacy cache: " + data.size() + " records in "
                + (SystemClock.elapsedRealtime() - tStart) + " ms");
        try {
            write(context, data);
        } catch (IOException e) {
            Log.w(TAG, "Could not rewrite cache in the new format", e);
        }
        return data;
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        if (value == null) {
            out.writeBoolean(true);
        } else {
            out.writeBoolean(false);
            out.writeUTF(value);
        }
    }

    private static String readString(DataInputStream in) throws IOException {
        if (in.readBoolean()) {
            return null;
        }
        return in.readUTF();
    }
}

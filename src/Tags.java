package fr.melodie.audio;
import android.content.ContentValues;
import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** Edit ID3v2.3 text in reserved space. Never move or re-encode MPEG frames. */
final class Tags {
    static void frame(DataOutputStream out, String key, String text) throws IOException {
        if (text.isEmpty())
            return;
        byte[] raw = text.getBytes(StandardCharsets.UTF_16LE);
        out.writeBytes(key);
        out.writeInt(raw.length + 3);
        out.writeShort(0);
        out.writeByte(1);
        out.writeByte(255);
        out.writeByte(254);
        out.write(raw);
    }
    static byte[] revised(byte[] old, String title, String artist) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            frame(out, "TIT2", title);
            frame(out, "TPE1", artist);
            for (int at = 0; at < old.length && old[at] != 0;) {
                if (at + 10 > old.length)
                    throw new IOException();
                int n = ByteBuffer.wrap(old, at + 4, 4).getInt();
                if (n < 0 || n > old.length - at - 10)
                    throw new IOException();
                String key = new String(old, at, 4, StandardCharsets.US_ASCII);
                if (!key.equals("TIT2") && !key.equals("TPE1"))
                    out.write(old, at, n + 10);
                at += n + 10;
            }
        }
        if (bytes.size() > old.length)
            throw new IOException();
        return java.util.Arrays.copyOf(bytes.toByteArray(), old.length);
    }
    static void read(FileDescriptor fd, byte[] buf) throws Exception {
        int pos = 0;
        while (pos < buf.length) {
            int n = Os.read(fd, buf, pos, buf.length - pos);
            if (n <= 0)
                throw new IOException();
            pos += n;
        }
    }
    static void write(FileDescriptor fd, byte[] buf) throws Exception {
        Os.lseek(fd, 10, OsConstants.SEEK_SET);
        int pos = 0;
        while (pos < buf.length) {
            int n = Os.write(fd, buf, pos, buf.length - pos);
            if (n <= 0)
                throw new IOException();
            pos += n;
        }
        Os.fsync(fd);
    }
    static void save(Context c, Library.Track t, String title, String artist) throws Exception {
        try (ParcelFileDescriptor file = c.getContentResolver().openFileDescriptor(t.uri, "rw")) {
            FileDescriptor fd = file.getFileDescriptor();
            byte[] h = new byte[10];
            read(fd, h);
            if (h[0] != 73 || h[1] != 68 || h[2] != 51 || h[3] != 3 || h[5] != 0)
                throw new IOException();
            int len = 0;
            for (int a = 6; a < 10; a++) {
                if (h[a] < 0)
                    throw new IOException();
                len = len * 128 + h[a];
            }
            if (len < 10 || len > 7000000 || len + 10 >= file.getStatSize())
                throw new IOException();
            byte[] old = new byte[len];
            read(fd, old);
            byte[] after = revised(old, title, artist);
            try {
                write(fd, after);
            } catch (Exception e) {
                write(fd, old);
                throw e;
            }
        }
        ContentValues meta = new ContentValues();
        meta.put("artist", artist);
        meta.put("title", title);
        Library.open(c).getWritableDatabase().update("tracks", meta, "id=?", new String[] {"" + t.id});
    }
}

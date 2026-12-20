package fr.melodie.audio;
import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import android.graphics.*;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

final class Library extends SQLiteOpenHelper {
    private static Library instance;
    static synchronized Library open(Context c) {
        if (instance == null)
            instance = new Library(c.getApplicationContext());
        return instance;
    }
    private final Context app;
    private Library(Context c) {
        super(c, "melodie.db", null, 1);
        app = c;
    }
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tracks(id INTEGER PRIMARY KEY AUTOINCREMENT,uri TEXT UNIQUE,title "
                   + "TEXT,artist TEXT,album TEXT,batch INTEGER,pos INTEGER,ms INTEGER,cover INTEGER)");
    }
    public void onUpgrade(SQLiteDatabase d, int oldVersion, int version) {}
    static final class Track {
        long id, ms, batch;
        String title, artist, album;
        int pos;
        Uri uri;
        boolean art;
        Track(Cursor c) {
            id = c.getLong(0);
            uri = Uri.parse(c.getString(1));
            title = c.getString(2);
            artist = c.getString(3);
            album = c.getString(4);
            batch = c.getLong(5);
            pos = c.getInt(6);
            ms = c.getLong(7);
            art = c.getInt(8) != 0;
        }
    }
    ArrayList<Track> all() {
        ArrayList<Track> list = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                 "SELECT * FROM tracks ORDER BY batch DESC,pos ASC,id ASC", null)) {
            while (c.moveToNext()) list.add(new Track(c));
        }
        return list;
    }
    static String display(String artist, String title) {
        return artist.isEmpty() ? title : artist + " — " + title;
    }
    static String safe(String label, int n) {
        String s = label.replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|]", " ")
                       .replaceAll("\\s+", " ")
                       .replaceFirst("^[. ]+", "")
                       .trim();
        if (s.isEmpty())
            return "Musique";
        int k = s.length();
        while (k > 0 && s.substring(0, k).getBytes(java.nio.charset.StandardCharsets.UTF_8).length > n) k--;
        if (k > 0 && Character.isHighSurrogate(s.charAt(k - 1)))
            k--;
        return s.substring(0, k).trim();
    }
    void save(JSONObject row, File mp3, long ms, byte[] jpg, long batch) throws Exception {
        int position = row.getInt("index");
        boolean list = row.optBoolean("collection");
        String title = row.getString("title"), artist = row.optString("artist"),
               album = row.optString("album");
        String base = (list ? String.format(Locale.ROOT, "%02d - ", position) : "") + display(artist, title);
        String path = "Music/Mélodie/" + (list ? safe(album, 100) + "/" : "");
        ContentResolver resolver = app.getContentResolver();
        ContentValues meta = new ContentValues();
        meta.put("_display_name", safe(base, 193) + ".mp3");
        meta.put("mime_type", "audio/mpeg");
        meta.put("relative_path", path);
        meta.put("is_pending", 1);
        Uri uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, meta);
        if (uri == null)
            throw new IOException();
        try {
            RuntimeFiles.copy(new FileInputStream(mp3), resolver.openOutputStream(uri));
            Engine.active();
            meta.clear();
            meta.put("is_pending", 0);
            if (resolver.update(uri, meta, null, null) != 1)
                throw new IOException();
            meta.clear();
            meta.put("uri", uri.toString());
            meta.put("title", title);
            meta.put("artist", artist);
            meta.put("album", album);
            meta.put("pos", position);
            meta.put("ms", ms);
            meta.put("cover", jpg.length > 0 ? 1 : 0);
            meta.put("batch", batch);
            getWritableDatabase().insertOrThrow("tracks", null, meta);
        } catch (Exception e) {
            resolver.delete(uri, null, null);
            throw e;
        }
    }
    Bitmap art(Track track, int size) {
        if (!track.art)
            return null;
        android.media.MediaMetadataRetriever mm = new android.media.MediaMetadataRetriever();
        try {
            mm.setDataSource(app, track.uri);
            byte[] data = mm.getEmbeddedPicture();
            if (data == null)
                return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > size * 2) o.inSampleSize *= 2;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Exception e) {
            return null;
        } finally {
            try {
                mm.release();
            } catch (Exception ignored) {
            }
        }
    }
}

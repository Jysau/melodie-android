package fr.melodie.audio;
import android.graphics.*;
import android.media.*;
import android.os.SystemClock;
import java.io.*;
import java.nio.*;
import java.util.function.IntConsumer;

/** Android decodes the chosen audio track. Rust owns ID3 and the MP3 encoder. */
final class Engine {
    static {
        System.loadLibrary("mp3lame");
        System.loadLibrary("melodie");
    }
    private static native boolean start(String path, String[] tags, byte[] jpg, int rate, int channels);
    private static native boolean push(ByteBuffer data, int offset, int size);
    private static native long end(boolean save);
    static byte[] jpeg(File f) {
        if (!f.isFile())
            return new byte[0];
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0 || Math.max(o.outWidth, o.outHeight) > 40000)
                return new byte[0];
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 1900) o.inSampleSize *= 2;
            Bitmap art = BitmapFactory.decodeFile(f.getPath(), o);
            if (art == null)
                return new byte[0];
            int w = art.getWidth(), h = art.getHeight();
            float scale = Math.min(1f, 1200f / Math.max(w, h));
            if (scale < 1) {
                Bitmap small = Bitmap.createScaledBitmap(
                    art, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
                if (art != small)
                    art.recycle();
                art = small;
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!art.compress(Bitmap.CompressFormat.JPEG, 93, bytes)) {
                art.recycle();
                return new byte[0];
            }
            art.recycle();
            return bytes.toByteArray();
        } catch (RuntimeException e) {
            return new byte[0];
        }
    }
    static void active() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted())
            throw new InterruptedIOException();
    }
    static long convert(File src, File dst, String[] tags, byte[] image, IntConsumer progress)
        throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        boolean opened = false;
        try {
            ex.setDataSource(src.getPath());
            MediaFormat track = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                    track = f;
                    ex.selectTrack(i);
                    break;
                }
            }
            if (track == null)
                throw new IOException("Aucune piste audio");
            long us =
                track.containsKey(MediaFormat.KEY_DURATION) ? track.getLong(MediaFormat.KEY_DURATION) : 0;
            dec = MediaCodec.createDecoderByType(track.getString(MediaFormat.KEY_MIME));
            dec.configure(track, null, null, 0);
            dec.start();
            MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
            long last = SystemClock.elapsedRealtime(), tick = 0;
            int rate = 0, channels = 0;
            boolean eos = false;
            while (true) {
                active();
                if (SystemClock.elapsedRealtime() - last > 45000)
                    throw new IOException("Décodage interrompu");
                if (!eos) {
                    int k = dec.dequeueInputBuffer(3000);
                    if (k >= 0) {
                        ByteBuffer in = dec.getInputBuffer(k);
                        in.clear();
                        int n = ex.readSampleData(in, 0);
                        if (n < 0) {
                            dec.queueInputBuffer(k, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            eos = true;
                        } else {
                            dec.queueInputBuffer(k, 0, n, Math.max(0, ex.getSampleTime()), 0);
                            ex.advance();
                        }
                    }
                }
                int j = dec.dequeueOutputBuffer(b, 4000);
                if (j >= 0) {
                    last = SystemClock.elapsedRealtime();
                    try {
                        if (b.size > 0 && (b.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            MediaFormat f = dec.getOutputFormat(j);
                            int r = f.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                                c = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                            if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)
                                && f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                    != AudioFormat.ENCODING_PCM_16BIT)
                                throw new IOException("Format PCM incompatible");
                            if (!opened) {
                                opened = start(dst.getPath(), tags, image, r, c);
                                rate = r;
                                channels = c;
                                if (!opened)
                                    throw new IOException("Format audio incompatible");
                            }
                            if (r != rate || c != channels || !push(dec.getOutputBuffer(j), b.offset, b.size))
                                throw new IOException("Encodage impossible");
                            if (last - tick > 350) {
                                progress.accept(us > 0
                                        ? (int) Math.max(0, Math.min(99, b.presentationTimeUs * 100 / us))
                                        : -1);
                                tick = last;
                            }
                        }
                    } finally {
                        dec.releaseOutputBuffer(j, false);
                    }
                    if ((b.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0)
                        break;
                }
            }
            long ms = end(true);
            opened = false;
            if (ms <= 0 || dst.length() <= image.length
                || us > 10000000 && ms + Math.max(3000, us / 100000) < us / 1000)
                throw new IOException("Piste incomplète");
            return ms;
        } finally {
            if (opened)
                end(false);
            if (dec != null)
                try {
                    dec.release();
                } catch (Exception ignore) {
                }
            ex.release();
        }
    }
}

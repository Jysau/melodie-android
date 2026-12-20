package fr.melodie.audio;
import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

public final class ImportService extends Service {
    static final String CHANNEL = "imports";
    static volatile ImportService active;
    static volatile boolean running;
    static volatile long revision, batch;
    static volatile String status = "", detail = "", report = "";
    static volatile int percent = -1, ready;
    private volatile Thread task;
    private volatile java.lang.Process child;
    private long notified;
    private int index, total, failed, noCover;
    private String title = "";
    private StringBuilder log = new StringBuilder();
    private NotificationManager nm;

    static synchronized void begin(Context c, String url, String mode) {
        if (running)
            return;
        status = "Préparation…";
        detail = "Premier lancement parfois plus long.";
        report = "";
        ready = 0;
        percent = -1;
        running = true;
        batch = System.currentTimeMillis();
        try {
            Intent i = new Intent(c, ImportService.class).putExtra("link", url).putExtra("mode", mode);
            c.startForegroundService(i);
        } catch (Exception e) {
            running = false;
            status = "Démarrage impossible";
            detail = "Réessaie en laissant l’application ouverte.";
        }
    }
    static void cancel() {
        ImportService s = active;
        if (s != null) {
            Thread t = s.task;
            if (t != null)
                t.interrupt();
            java.lang.Process p = s.child;
            if (p != null)
                p.destroyForcibly();
        }
    }
    public IBinder onBind(Intent intent) {
        return null;
    }
    public void onCreate() {
        super.onCreate();
        active = this;
        nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(
            new NotificationChannel(CHANNEL, "Création des MP3", NotificationManager.IMPORTANCE_LOW));
    }
    public void onDestroy() {
        if (active == this)
            active = null;
        super.onDestroy();
    }
    public void onTimeout(int startId, int type) {
        cancel();
        stopSelf();
    }
    public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || !intent.hasExtra("link")) {
            cancel();
            if (task == null)
                stopSelf();
            return START_NOT_STICKY;
        }
        if (task != null)
            return START_NOT_STICKY;
        startForeground(12, notice());
        task = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try {
                runJob(intent.getStringExtra("link"), intent.getStringExtra("mode"));
            } catch (Throwable e) {
                if (!Thread.currentThread().isInterrupted()) {
                    failed++;
                    note("Import interrompu", "Vérifie la connexion et l’espace disponible.");
                }
            } finally {
                boolean aborted = Thread.interrupted();
                java.lang.Process p = child;
                if (p != null)
                    p.destroyForcibly();
                child = null;
                RuntimeFiles.wipe(new File(getCacheDir(), "import"));
                String summary = ready + " MP3 enregistré" + (ready > 1 ? "s" : "");
                String result = aborted ? "Import annulé" : ready == 0 ? "Import impossible" : summary;
                String info = aborted ? summary
                    : ready == 0 ? (log.length() > 0 ? log.toString().trim() : "Vérifie le lien et réessaie.")
                    : failed == 0 && noCover == 0
                    ? "Disponible" + (ready > 1 ? "s" : "") + " dans Music/Mélodie"
                    : (failed > 0 ? failed + " piste" + (failed > 1 ? "s ignorées" : " ignorée") : "")
                        + (failed > 0 && noCover > 0 ? "  ·  " : "")
                        + (noCover > 0 ? noCover + " sans pochette" : "");
                new Handler(Looper.getMainLooper()).post(() -> {
                    status = result;
                    detail = info;
                    report = log.toString().trim();
                    percent = -1;
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    running = false;
                    task = null;
                    stopSelf();
                });
            }
        }, "melodie-import");
        task.start();
        return START_NOT_STICKY;
    }
    private Notification notice() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, Main.class),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent cancel = PendingIntent.getService(
            this, 1, new Intent(this, ImportService.class).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(status)
            .setContentText(detail)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(open)
            .setProgress(100, Math.max(0, percent), percent < 0)
            .addAction(
                new Notification.Action.Builder((android.graphics.drawable.Icon) null, "Annuler", cancel)
                    .build())
            .build();
    }
    private void update(String stage, int v) {
        String prefix = total > 1 ? index + " / " + total + "  ·  " : "";
        percent = v;
        status = prefix + stage + (v < 0 ? "" : "  " + v + " %");
        detail = title;
        long now = SystemClock.elapsedRealtime();
        if (now - notified > 1250) {
            notified = now;
            nm.notify(12, notice());
        }
    }
    private void note(String name, String why) {
        if (log.length() < 6000)
            log.append(name).append(" — ").append(why).append("\n");
    }
    private void runJob(String url, String mode) throws Exception {
        File work = new File(getCacheDir(), "import");
        RuntimeFiles.wipe(work);
        work.mkdirs();
        ProcessBuilder builder = RuntimeFiles.process(this, work, url, mode);
        Engine.active();
        title = "Recherche des titres et des pochettes";
        update("Analyse du lien", -1);
        child = builder.start();
        Engine.active();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(child.getInputStream(), "UTF-8"));
             OutputStream stdin = child.getOutputStream()) {
            String line;
            boolean done = false;
            while ((line = br.readLine()) != null) {
                Engine.active();
                if (!line.startsWith("MELO "))
                    continue;
                JSONObject o = new JSONObject(line.substring(5));
                String op = o.getString("event");
                if (op.equals("list")) {
                    total = o.getInt("count");
                }
                if (op.equals("item")) {
                    title = o.getString("title");
                    index = o.getInt("index");
                    total = o.getInt("total");
                    update("Téléchargement", -1);
                }
                if (op.equals("progress"))
                    update("Téléchargement", o.optInt("percent", -1));
                if (op.equals("picture"))
                    update("Récupération de la pochette", -1);
                if (op.equals("skip") || op.equals("error")) {
                    failed++;
                    note(o.optString("title", "Lien"), o.optString("reason"));
                    if (op.equals("error")) {
                        done = true;
                        break;
                    }
                }
                if (op.equals("ready")) {
                    File dst = new File(work, "new.mp3");
                    try {
                        update("Création du MP3", -1);
                        byte[] cover = Engine.jpeg(new File(work, "art"));
                        String[] tags = {o.getString("tag_title"), o.optString("artist"),
                            o.optString("album"), o.optString("number"), o.optString("year"),
                            o.optString("author")};
                        long ms = Engine.convert(
                            new File(work, "track"), dst, tags, cover, v -> update("Création du MP3", v));
                        Engine.active();
                        update("Enregistrement", -1);
                        Library.open(this).save(o, dst, ms, cover, batch);
                        if (cover.length == 0) {
                            noCover++;
                            note(title, "Pochette indisponible");
                        }
                        ready++;
                        revision++;
                    } catch (Exception e) {
                        Engine.active();
                        failed++;
                        note(title, "Conversion ou enregistrement impossible");
                    } finally {
                        dst.delete();
                    }
                    Engine.active();
                    stdin.write("next\n".getBytes("UTF-8"));
                    stdin.flush();
                }
                if (op.equals("end")) {
                    done = true;
                    break;
                }
            }
            if (!done)
                throw new IOException();
        }
    }
}

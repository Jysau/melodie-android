package fr.melodie.audio;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.util.LruCache;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

public final class Main extends Glass {
    final Handler main = new Handler(Looper.getMainLooper());
    final ExecutorService io = Executors.newSingleThreadExecutor();
    final ExecutorService thumbs = Executors.newSingleThreadExecutor();
    final LruCache<Long, Bitmap> images = new LruCache<>(22);
    ArrayList<Library.Track> list = new ArrayList<>();
    TextView action, paste, amount, info, stage, extra, how, play, clock, now, playingArtist;
    EditText entry;
    ProgressBar bar;
    SeekBar seek;
    ImageView nowCover;
    LinearLayout result, rows, hero;
    Dialog dialog;
    LinearLayout sheet;
    MediaPlayer mp;
    Library.Track current;
    boolean prepared, drag, visible, working;
    long revision = -1, batch = -1;
    String last = "";
    int limit = 24;
    static final Pattern LINK = Pattern.compile("(?i)https://"
                                                + "(?:(?:(?:www|m|music)\\.)?youtube\\.com|youtu\\.be|(?:(?:"
                                                + "www|m|on)\\.)?soundcloud\\.com|snd\\.sc)/[^\\s<>\"\\\\]+");
    String link(CharSequence source) {
        if (source == null)
            return "";
        Matcher m = LINK.matcher(source);
        return m.find() ? m.group().replaceFirst("[\\]\\)\\.,;!]+$", "") : "";
    }
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        layout();
        home();
        playerBar();
        accept(getIntent());
    }
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        accept(i);
    }
    void accept(Intent i) {
        if (!Intent.ACTION_SEND.equals(i.getAction()))
            return;
        setIntent(new Intent());
        CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String url = link(t);
        if (url.isEmpty()) {
            toast("Partage un lien YouTube ou SoundCloud.");
            return;
        }
        close();
        entry.setText(url);
        scroll.smoothScrollTo(0, 0);
    }
    protected void onResume() {
        super.onResume();
        visible = true;
        refresh();
        main.removeCallbacks(pulse);
        main.post(pulse);
    }
    protected void onPause() {
        visible = false;
        main.removeCallbacks(pulse);
        super.onPause();
    }
    protected void onStop() {
        if (prepared && mp != null && mp.isPlaying())
            toggle();
        super.onStop();
    }
    protected void onDestroy() {
        close();
        drop();
        io.shutdown();
        thumbs.shutdownNow();
        super.onDestroy();
    }
    void home() {
        LinearLayout top = line(page, row(), 46, 0);
        part(top, text("Mélodie", 27, PAPER, true), 0, AUTO, 0);
        circle(top, "?", "Mode d’emploi", 40, 6, this::help);
        hero = line(page, col(), AUTO, 4);
        int height = getResources().getConfiguration().screenHeightDp;
        line(hero, new Record(), height < 660 ? 92 : height < 740 ? 118 : 151, 2);
        line(hero, center("Ta musique en MP3", 26, PAPER, true), AUTO, 14);
        line(hero, center("SoundCloud   ·   YouTube", 14, SOFT, false), AUTO, 7);
        LinearLayout box = line(page, col(), AUTO, 22);
        box.setBackground(shape(28, 3));
        pad(box, 15, 16, 15, 15);
        line(box, text("Lien du titre ou de la playlist", 14, PAPER, true), AUTO, 0);
        LinearLayout field = line(box, row(), 55, 11);
        field.setBackground(shape(18, 2));
        pad(field, 13, 0, 7, 0);
        entry = part(field, new EditText(this), 0, FULL, 0);
        entry.setSingleLine(true);
        entry.setHint("https://…");
        entry.setHintTextColor(SOFT);
        entry.setTextColor(PAPER);
        entry.setTextSize(15);
        entry.setBackground(null);
        pad(entry, 0, 0, 7, 0);
        entry.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        entry.setFilters(new InputFilter[] {new InputFilter.LengthFilter(6000)});
        entry.setImeOptions(EditorInfo.IME_ACTION_GO);
        entry.setOnEditorActionListener((v, a, e) -> {
            if (a == EditorInfo.IME_ACTION_GO) {
                if (!ImportService.running)
                    go();
                return true;
            }
            return false;
        });
        paste = part(field, btn("Coller", 0, this::paste), 71, 39, 0);
        paste.setTextSize(13);
        entry.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                paste.setText(s.length() > 0 ? "Effacer" : "Coller");
            }
        });
        action = line(box, btn("↓   Créer les MP3", 1, this::go), 51, 12);
        result = line(box, col(), AUTO, 12);
        stage = line(result, center("", 15, MINT, true), AUTO, 0);
        extra = line(result, center("", 13, SOFT, false), AUTO, 6);
        extra.setMaxLines(2);
        extra.setEllipsize(TextUtils.TruncateAt.END);
        bar = line(result, new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal), 13, 5);
        how = line(result, btn("Détails de l’import", 0, () -> {
            popup("Détails de l’import", ImportService.report);
            option("Fermer", false, () -> {});
        }), 40, 9);
        result.setVisibility(View.GONE);
        LinearLayout line = line(page, row(), 38, 22);
        part(line, text("Ma musique", 21, PAPER, true), 0, AUTO, 0);
        amount = part(line, single("", 13, MINT, true), AUTO, AUTO, 5);
        rows = line(page, col(), AUTO, 6);
        info = line(page, center("Les titres enregistrés apparaîtront ici.", 14, SOFT, false), AUTO, 14);
        page.setFocusableInTouchMode(true);
        page.requestFocus();
    }
    void help() {
        popup("Un lien suffit",
            "Colle un lien SoundCloud ou YouTube, ou partage-le vers Mélodie. Chaque morceau est enregistré "
            + "en entier dans Music/Mélodie, avec sa pochette si elle est disponible. Les playlists ont leur "
            + "propre dossier.\n\nLes crédits musicaux et le titre servent à identifier l’artiste. Touche "
            + "••• pour corriger les champs du MP3.\n\nLa lecture intégrée se met en pause en arrière-plan. "
            + "Utilise « Ouvrir avec… » pour écouter dans un autre lecteur.\n\nContenus publics autorisés "
            + "uniquement. Les pistes privées, protégées, en direct ou dépassant 512 Mio peuvent être "
            + "ignorées. L’import se poursuit avec les suivantes.");
        option("Compris", true, () -> {});
    }
    void paste() {
        if (entry.length() > 0) {
            entry.setText("");
            return;
        }
        ClipData data = getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
        String url = data == null || data.getItemCount() == 0 ? "" : link(data.getItemAt(0).getText());
        if (url.isEmpty())
            toast("Copie un lien SoundCloud ou YouTube.");
        else
            entry.setText(url);
    }
    void go() {
        if (ImportService.running) {
            ImportService.cancel();
            return;
        }
        String url = link(entry.getText());
        if (url.isEmpty()) {
            toast("Colle un lien SoundCloud ou YouTube.");
            return;
        }
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(entry.getWindowToken(), 0);
        Uri u = Uri.parse(url);
        String id = u.getQueryParameter("list");
        if (id != null && u.getHost() != null && u.getHost().toLowerCase(Locale.ROOT).contains("youtu")
            && !"/playlist".equals(u.getPath())) {
            popup("Ce lien contient une playlist", "Choisis ce que tu veux enregistrer.");
            option("Cette vidéo uniquement", true, () -> start(url, "one"));
            option("Toute la playlist", false, () -> start(url, "list"));
            return;
        }
        start(url, "one");
    }
    void start(String url, String mode) {
        page.requestFocus();
        ImportService.begin(this, url, mode);
        sync();
    }
    void sync() {
        boolean busy = ImportService.running;
        String title = ImportService.status;
        String key = title + "|" + ImportService.detail + busy + ImportService.batch;
        if (!last.equals(key)) {
            last = key;
            result.setVisibility(title.isEmpty() ? View.GONE : View.VISIBLE);
            stage.setText(title);
            extra.setText(ImportService.detail);
            bar.setVisibility(busy ? View.VISIBLE : View.GONE);
            bar.setIndeterminate(ImportService.percent < 0);
            bar.setProgress(Math.max(0, ImportService.percent));
            how.setVisibility(!busy && !ImportService.report.isEmpty() ? View.VISIBLE : View.GONE);
            action.setText(busy ? "Annuler l’import" : "↓   Créer les MP3");
            if (working && !busy && ImportService.ready > 0) {
                entry.setText("");
                refresh();
            }
            working = busy;
        }
        if (revision != ImportService.revision) {
            revision = ImportService.revision;
            refresh();
        }
    }
    void refresh() {
        io.execute(() -> {
            ArrayList<Library.Track> a = Library.open(this).all();
            main.post(() -> {
                if (isDestroyed())
                    return;
                list = a;
                showTracks();
            });
        });
    }
    String performer(Library.Track t) {
        return t.artist.isEmpty() ? "Artiste à préciser" : t.artist;
    }
    String stamp(long ms) {
        return String.format(Locale.ROOT, "%d:%02d", ms / 60000, (ms / 1000) % 60);
    }
    void showTracks() {
        rows.removeAllViews();
        hero.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        info.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        amount.setText(list.isEmpty() ? "" : list.size() + (list.size() > 1 ? " titres" : " titre"));
        long seen = -1;
        for (int i = 0; i < Math.min(limit, list.size()); i++) {
            Library.Track t = list.get(i);
            if (t.batch != seen && !t.album.isEmpty()) {
                line(rows, single(t.album, 13, MINT, true), 24, 9);
            }
            seen = t.batch;
            LinearLayout row = line(rows, row(), 70, 5);
            row.setBackground(shape(20, 0));
            pad(row, 9, 0, 8, 0);
            ImageView image = part(row, new ImageView(this), 50, 50, 0);
            cover(image, t);
            LinearLayout desc = part(row, col(), 0, AUTO, 11);
            line(desc, single(t.title, 15, PAPER, true), AUTO, 0);
            line(desc, single(performer(t) + "  ·  " + stamp(t.ms), 12, SOFT, false), AUTO, 5);
            click(row, () -> select(t));
            TextView menu = circle(row, "•••", "Options de " + t.title, 40, 4, () -> options(t));
            menu.setTextSize(12);
        }
        if (list.size() > limit)
            line(rows, btn("Voir plus", 0, () -> {
                limit += 24;
                showTracks();
            }), 44, 14);
    }
    void cover(ImageView v, Library.Track t) {
        v.setBackground(shape(12, 3));
        v.setClipToOutline(true);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setTag(t.id);
        Bitmap art = images.get(t.id);
        if (art != null) {
            v.setImageBitmap(art);
            return;
        }
        v.setImageResource(getResources().getIdentifier("note", "drawable", getPackageName()));
        if (!t.art)
            return;
        thumbs.execute(() -> {
            Bitmap b = Library.open(this).art(t, dp(72));
            if (b != null)
                main.post(() -> {
                    if (isDestroyed())
                        return;
                    images.put(t.id, b);
                    if (Long.valueOf(t.id).equals(v.getTag()))
                        v.setImageBitmap(b);
                });
        });
    }
    void close() {
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
    }
    void popup(String name, String details) {
        close();
        dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView container = new ScrollView(this);
        sheet = col();
        sheet.setBackground(shape(26, 4));
        pad(sheet, 18, 19, 18, 22);
        container.addView(sheet);
        LinearLayout top = line(sheet, row(), AUTO, 0);
        part(top, text(name, 20, PAPER, true), 0, AUTO, 0);
        circle(top, "×", "Fermer", 39, 6, this::close);
        if (!details.isEmpty()) {
            TextView desc = line(sheet, text(details, 14, SOFT, false), AUTO, 12);
            desc.setLineSpacing(dp(2), 1.04f);
        }
        dialog.setContentView(container);
        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);
        w.setDimAmount(.65f);
        dialog.show();
        w.setLayout(Math.min(dp(520), getResources().getDisplayMetrics().widthPixels), AUTO);
    }
    void option(String s, boolean primary, Runnable action) {
        line(sheet, btn(s, primary ? 1 : 0, () -> {
            close();
            action.run();
        }), 48, 12);
    }
    void options(Library.Track t) {
        popup(t.title,
            performer(t) + (t.album.isEmpty() ? "" : "\n" + t.album) + (t.art ? "" : "\nSans pochette"));
        option("Écouter", true, () -> select(t));
        option("Modifier le titre et l’artiste", false, () -> edit(t));
        option("Ouvrir avec…", false, () -> send(t, false));
        option("Partager le MP3", false, () -> send(t, true));
    }
    void send(Library.Track t, boolean share) {
        try {
            Intent i = new Intent(share ? Intent.ACTION_SEND : Intent.ACTION_VIEW);
            if (share) {
                i.setType("audio/mpeg");
                i.putExtra(Intent.EXTRA_STREAM, t.uri);
                i.setClipData(ClipData.newRawUri("MP3", t.uri));
            } else
                i.setDataAndType(t.uri, "audio/mpeg");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, share ? "Partager" : "Ouvrir avec"));
        } catch (Exception e) {
            toast("Aucune application disponible.");
        }
    }
    EditText field(String caption, String value) {
        line(sheet, text(caption, 13, MINT, true), AUTO, 14);
        EditText v = line(sheet, new EditText(this), 48, 6);
        v.setBackground(shape(14, 2));
        pad(v, 12, 0, 12, 0);
        v.setTextColor(PAPER);
        v.setSingleLine(true);
        v.setTextSize(15);
        v.setFilters(new InputFilter[] {new InputFilter.LengthFilter(350)});
        v.setText(value);
        return v;
    }
    void edit(Library.Track t) {
        popup("Modifier les crédits",
            "Ces champs seront écrits tels quels dans le MP3. Le nom du fichier sera conservé.");
        EditText title = field("Titre", t.title), artist = field("Artiste", t.artist);
        line(sheet, btn("Enregistrer", 1, () -> {
            String a = artist.getText().toString().trim(), s = title.getText().toString().trim();
            if (s.isEmpty()) {
                title.setError("Ajoute le titre.");
                return;
            }
            close();
            if (current != null && current.id == t.id) {
                drop();
                dock.setVisibility(View.GONE);
            }
            io.execute(() -> {
                try {
                    Tags.save(this, t, s, a);
                    main.post(() -> {
                        if (!isDestroyed()) {
                            refresh();
                            toast("Crédits enregistrés.");
                        }
                    });
                } catch (Exception e) {
                    main.post(() -> toast("Impossible de modifier ce fichier."));
                }
            });
        }), 49, 16);
    }
    final AudioAttributes attributes = new AudioAttributes.Builder()
                                           .setUsage(AudioAttributes.USAGE_MEDIA)
                                           .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                           .build();
    AudioFocusRequest focus;
    void playerBar() {
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(change -> {
                        if (change < 0 && prepared && mp != null && mp.isPlaying())
                            toggle();
                    })
                    .build();
        LinearLayout row = line(dock, row(), 51, 0);
        nowCover = part(row, new ImageView(this), 46, 46, 0);
        LinearLayout labels = part(row, col(), 0, AUTO, 10);
        now = line(labels, single("", 15, PAPER, true), AUTO, 0);
        playingArtist = line(labels, single("", 12, SOFT, false), AUTO, 4);
        circle(row, "‹", "Précédent", 36, 4, () -> skip(-1));
        play = part(row, btn("▶", 1, this::toggle), 44, 44, 6);
        play.setContentDescription("Lecture ou pause");
        circle(row, "›", "Suivant", 36, 6, () -> skip(1));
        LinearLayout track = line(dock, row(), 31, 2);
        seek = part(track, new SeekBar(this), 0, 31, 0);
        clock = part(track, single("", 12, SOFT, false), AUTO, AUTO, 4);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) {
                drag = true;
            }
            public void onStopTrackingTouch(SeekBar s) {
                drag = false;
                if (prepared)
                    mp.seekTo(s.getProgress());
            }
            public void onProgressChanged(SeekBar s, int n, boolean user) {
                if (user && current != null)
                    clock.setText(stamp(n) + " / " + stamp(current.ms));
            }
        });
    }
    void drop() {
        if (mp != null) {
            mp.release();
            mp = null;
        }
        if (focus != null)
            getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
        current = null;
        prepared = drag = false;
    }
    void select(Library.Track t) {
        if (t == current && prepared) {
            toggle();
            return;
        }
        drop();
        current = t;
        dock.setVisibility(View.VISIBLE);
        cover(nowCover, t);
        now.setText(t.title);
        playingArtist.setText(performer(t));
        seek.setMax((int) t.ms);
        seek.setProgress(0);
        play.setText("…");
        clock.setText("0:00 / " + stamp(t.ms));
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(attributes);
            mp.setOnPreparedListener(p -> {
                if (p == mp) {
                    prepared = true;
                    play.setText("▶");
                    if (visible)
                        toggle();
                }
            });
            mp.setOnCompletionListener(p -> {
                if (p != mp)
                    return;
                play.setText("▶");
                seek.setProgress(0);
                if (visible)
                    skip(1);
            });
            mp.setOnErrorListener((p, a, b) -> {
                if (p == mp)
                    playError();
                return true;
            });
            mp.setDataSource(this, t.uri);
            mp.prepareAsync();
        } catch (Exception e) {
            playError();
        }
    }
    void playError() {
        drop();
        dock.setVisibility(View.GONE);
        toast("Lecture impossible. Vérifie que le fichier est toujours présent.");
    }
    void skip(int direction) {
        if (current == null)
            return;
        for (int i = 0; i < list.size(); i++)
            if (list.get(i).id == current.id) {
                int next = i + direction;
                if (next >= 0 && next < list.size())
                    select(list.get(next));
                else if (prepared) {
                    mp.seekTo(0);
                    clock.setText("0:00 / " + stamp(current.ms));
                }
                break;
            }
    }
    void toggle() {
        if (!prepared || mp == null)
            return;
        try {
            AudioManager audio = getSystemService(AudioManager.class);
            if (mp.isPlaying()) {
                mp.pause();
                audio.abandonAudioFocusRequest(focus);
                play.setText("▶");
            } else if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                mp.start();
                play.setText("Ⅱ");
            } else
                toast("Le son est utilisé par une autre application.");
        } catch (Exception e) {
            playError();
        }
    }
    final Runnable pulse = new Runnable() {
        public void run() {
            if (!visible)
                return;
            sync();
            if (prepared && !drag && mp != null && mp.isPlaying()) {
                int pos = mp.getCurrentPosition();
                seek.setProgress(pos);
                clock.setText(stamp(pos) + " / " + stamp(current.ms));
            }
            main.postDelayed(this, prepared ? 350 : 550);
        }
    };
}

package com.example.offlinehits;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_AUDIO = 41;
    private static final int REQ_IMPORT = 42;
    private static final int REQ_DELETE = 43;
    private static final String HEBREW = "Download/OfflineHits/עברית/";
    private static final String ENGLISH = "Download/OfflineHits/English/";
    private static final String LEGACY_HEBREW = "Music/OfflineHits/עברית/";
    private static final String LEGACY_ENGLISH = "Music/OfflineHits/English/";
    private boolean hebrew = true;
    private LinearLayout list;
    private TextView nowPlaying, empty;
    private Button heButton, enButton, playButton;
    private MediaController player;
    private ListenableFuture<MediaController> controllerFuture;
    private Uri currentUri;
    private String currentName = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildScreen();
        connectPlaybackService();
        ensurePermissionAndLoad();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 22, 24, 18);
        TextView title = new TextView(this);
        title.setText("OfflineHits");
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("ספריית המוזיקה שלך — האזנה גם בלי אינטרנט");
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle);

        LinearLayout tabs = new LinearLayout(this);
        heButton = new Button(this);
        heButton.setText("עברית");
        enButton = new Button(this);
        enButton.setText("English");
        tabs.addView(heButton, new LinearLayout.LayoutParams(0, -2, 1));
        tabs.addView(enButton, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(tabs);
        heButton.setOnClickListener(v -> { hebrew = true; refreshLibrary(); });
        enButton.setOnClickListener(v -> { hebrew = false; refreshLibrary(); });

        Button downloadButton = new Button(this);
        downloadButton.setText("חפש והורד שירים");
        root.addView(downloadButton);
        downloadButton.setOnClickListener(v -> startActivity(new Intent(this, SearchDownloadActivity.class)));

        Button importButton = new Button(this);
        importButton.setText("הוסף שירים מהמכשיר");
        root.addView(importButton);
        importButton.setOnClickListener(v -> chooseFiles());

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        empty = new TextView(this);
        empty.setText("עדיין אין שירים בתיקייה הזו. לחץ על „הוסף שירים מהמכשיר”.");
        empty.setGravity(Gravity.CENTER);
        root.addView(empty);

        nowPlaying = new TextView(this);
        nowPlaying.setText("לא מתנגן שיר");
        nowPlaying.setGravity(Gravity.CENTER);
        root.addView(nowPlaying);
        playButton = new Button(this);
        playButton.setText("נגן");
        root.addView(playButton);
        playButton.setOnClickListener(v -> togglePlayback());
        setContentView(root);
        updateTabStyle();
    }

    private void ensurePermissionAndLoad() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_MEDIA_AUDIO}, REQ_AUDIO);
        } else if (Build.VERSION.SDK_INT < 33 && Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_AUDIO);
        } else refreshLibrary();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_AUDIO) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) refreshLibrary();
            else Toast.makeText(this, "צריך לאפשר גישה לקובצי שמע כדי להציג את הספרייה", Toast.LENGTH_LONG).show();
        }
    }

    private void refreshLibrary() {
        updateTabStyle();
        list.removeAllViews();
        java.util.LinkedHashMap<String, ArrayList<Track>> groups = new java.util.LinkedHashMap<>();
        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.RELATIVE_PATH};
        String path = hebrew ? HEBREW : ENGLISH;
        String legacyPath = hebrew ? LEGACY_HEBREW : LEGACY_ENGLISH;
        String selection = Build.VERSION.SDK_INT >= 29 ? MediaStore.Audio.Media.RELATIVE_PATH + " LIKE ? OR " + MediaStore.Audio.Media.RELATIVE_PATH + " LIKE ?" : null;
        String[] args = selection == null ? null : new String[]{path + "%", legacyPath + "%"};
        try (Cursor c = getContentResolver().query(collection, projection, selection, args,
                MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC")) {
            if (c != null) while (c.moveToNext()) {
                long id = c.getLong(0);
                String display = c.getString(1);
                String title = c.getString(2);
                String artist = c.getString(3);
                String rel = Build.VERSION.SDK_INT >= 29 ? c.getString(4) : "";
                if (Build.VERSION.SDK_INT < 29 || (rel != null && (rel.startsWith(path) || rel.startsWith(legacyPath)))) {
                    Uri uri = Uri.withAppendedPath(collection, String.valueOf(id));
                    String shownTitle = title == null || title.isEmpty() ? display : title;
                    String shownArtist = artist == null ? "" : artist;
                    Track track = new Track(uri, shownTitle, shownArtist, display, rel == null ? path : rel);
                    String key = normalizeKey(shownTitle) + "|" + normalizeKey(shownArtist);
                    groups.computeIfAbsent(key, k -> new ArrayList<>()).add(track);
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "לא הצלחתי לקרוא את הספרייה: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        empty.setVisibility(groups.isEmpty() ? View.VISIBLE : View.GONE);
        for (ArrayList<Track> group : groups.values()) {
            Track first = group.get(0);
            Button item = new Button(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            String label = first.title + (first.artist.isEmpty() ? "" : "\n" + first.artist);
            if (group.size() > 1) label += "\n(" + group.size() + " עותקים — לחץ לפרטים)";
            item.setText(label);
            item.setOnClickListener(v -> { if (group.size() == 1) play(first); else showCopies(group); });
            list.addView(item, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private String normalizeKey(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", " ");
    }

    private void showCopies(ArrayList<Track> copies) {
        String[] labels = new String[copies.size()];
        for (int i = 0; i < copies.size(); i++) {
            Track t = copies.get(i);
            labels[i] = t.fileName + "\n" + t.path;
        }
        new AlertDialog.Builder(this).setTitle("נמצאו " + copies.size() + " עותקים")
            .setItems(labels, (dialog, which) -> {
                Track selected = copies.get(which);
                new AlertDialog.Builder(this).setTitle(selected.fileName)
                    .setMessage("מיקום: " + selected.path)
                    .setPositiveButton("נגן", (d, w) -> play(selected))
                    .setNegativeButton("מחק עותק", (d, w) -> deleteCopy(selected))
                    .setNeutralButton("סגור", null).show();
            }).setNegativeButton("סגור", null).show();
    }

    private void deleteCopy(Track track) {
        try {
            int deleted = getContentResolver().delete(track.uri, null, null);
            if (deleted > 0) { Toast.makeText(this, "העותק נמחק", Toast.LENGTH_SHORT).show(); refreshLibrary(); }
            else Toast.makeText(this, "לא ניתן למחוק את הקובץ", Toast.LENGTH_LONG).show();
        } catch (SecurityException e) {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    android.app.PendingIntent request = MediaStore.createDeleteRequest(getContentResolver(), java.util.Collections.singletonList(track.uri));
                    startIntentSenderForResult(request.getIntentSender(), REQ_DELETE, null, 0, 0, 0);
                } catch (Exception ex) { Toast.makeText(this, "לא ניתן לבקש אישור מחיקה: " + ex.getMessage(), Toast.LENGTH_LONG).show(); }
            } else Toast.makeText(this, "אין הרשאה למחוק את הקובץ", Toast.LENGTH_LONG).show();
        }
    }

    private void updateTabStyle() {
        if (heButton != null) {
            heButton.setAlpha(hebrew ? 1f : 0.55f);
            enButton.setAlpha(hebrew ? 0.55f : 1f);
        }
    }

    private void chooseFiles() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("audio/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, REQ_IMPORT);
    }

    private boolean copyIntoLibrary(Uri source) {
        String name = "track_" + System.currentTimeMillis() + ".mp3";
        String mime = getContentResolver().getType(source);
        if (mime == null) mime = "audio/mpeg";
        try (Cursor c = getContentResolver().query(source, new String[]{"_display_name"}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String supplied = c.getString(0);
                if (supplied != null && !supplied.trim().isEmpty()) name = supplied.replace("/", "_").replace("\\", "_").replace(":", "_").replace("*", "_").replace("?", "_").replace("\"", "_").replace("<", "_").replace(">", "_").replace("|", "_");
            }
        } catch (Exception ignored) { }
        if (Build.VERSION.SDK_INT < 29) {
            Toast.makeText(this, "ייבוא לתיקיות המוזיקה דורש Android 10 ומעלה", Toast.LENGTH_LONG).show();
            return false;
        }
        ContentValues values = new ContentValues();
        values.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Audio.Media.MIME_TYPE, mime);
        values.put(MediaStore.Audio.Media.RELATIVE_PATH, hebrew ? HEBREW : ENGLISH);
        values.put(MediaStore.Audio.Media.IS_MUSIC, 1);
        Uri dest = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
        if (dest == null) return false;
        try (InputStream in = getContentResolver().openInputStream(source);
             OutputStream out = getContentResolver().openOutputStream(dest)) {
            if (in == null || out == null) throw new Exception("לא ניתן לפתוח קובץ");
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return true;
        } catch (Exception e) {
            getContentResolver().delete(dest, null, null);
            Toast.makeText(this, "ייבוא נכשל: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void connectPlaybackService() {
        SessionToken token = new SessionToken(this,
                new android.content.ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                player = controllerFuture.get();
                player.addListener(new Player.Listener() {
                    @Override public void onIsPlayingChanged(boolean isPlaying) {
                        playButton.setText(isPlaying ? "השהה" : "המשך");
                    }
                });
            } catch (Exception e) {
                Toast.makeText(this, "שירות הנגן לא זמין: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(this));
    }

    private void play(Track track) {
        currentUri = track.uri;
        currentName = track.title;
        nowPlaying.setText("טוען: " + currentName);
        if (player == null) {
            Toast.makeText(this, "הנגן מתחבר, נסה שוב בעוד רגע", Toast.LENGTH_SHORT).show();
            return;
        }
        player.setMediaItem(MediaItem.fromUri(track.uri));
        player.prepare();
        player.play();
        nowPlaying.setText("מתנגן עכשיו: " + currentName);
        playButton.setText("השהה");
    }

    private void togglePlayback() {
        if (player == null) {
            Toast.makeText(this, "הנגן עדיין מתחבר", Toast.LENGTH_SHORT).show();
            return;
        }
        if (player.isPlaying()) {
            player.pause();
            playButton.setText("המשך");
        } else if (player.getMediaItemCount() > 0) {
            player.play();
            playButton.setText("השהה");
        } else if (currentUri != null) {
            play(new Track(currentUri, currentName, "", currentName, ""));
        } else {
            Toast.makeText(this, "בחר שיר מהרשימה", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopPlayer() {
        // Playback belongs to the foreground media service and continues when this screen closes.
    }

    @Override protected void onDestroy() {
        if (controllerFuture != null) MediaController.releaseFuture(controllerFuture);
        super.onDestroy();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DELETE) refreshLibrary();
        else if (requestCode == REQ_IMPORT) handleImportResult(resultCode, data);
    }

    private void handleImportResult(int resultCode, Intent data) {
        if (resultCode != RESULT_OK || data == null) return;
        int copied = 0;
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) if (copyIntoLibrary(data.getClipData().getItemAt(i).getUri())) copied++;
        } else if (data.getData() != null && copyIntoLibrary(data.getData())) copied++;
        Toast.makeText(this, "נוספו " + copied + " קבצים לספריית " + (hebrew ? "עברית" : "English"), Toast.LENGTH_LONG).show();
        refreshLibrary();
    }

    private static class Track {
        final Uri uri; final String title; final String artist; final String fileName; final String path;
        Track(Uri u, String t, String a, String f, String p) { uri=u; title=t; artist=a; fileName=f; path=p; }
    }
}

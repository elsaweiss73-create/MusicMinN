package com.example.offlinehits;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Locale;

public class SearchDownloadActivity extends Activity {
    private EditText queryInput;
    private LinearLayout results;
    private TextView status;
    private Button searchButton;
    private final ArrayList<JSONObject> matches = new ArrayList<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        TextView title = new TextView(this);
        title.setText("חיפוש שירים להורדה");
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        root.addView(title);
        TextView hint = new TextView(this);
        hint.setText("כתוב אמן ושם שיר, לדוגמה: Adele - Hello. יוצגו רק תוצאות עם רישיון פתוח מאומת; בחר תוצאה כדי להוריד.");
        root.addView(hint);
        queryInput = new EditText(this);
        queryInput.setSingleLine(true);
        queryInput.setHint("Artist - Song");
        root.addView(queryInput);
        searchButton = new Button(this);
        searchButton.setText("חפש");
        root.addView(searchButton);
        status = new TextView(this);
        status.setText("מוכן לחיפוש");
        root.addView(status);
        ScrollView scroll = new ScrollView(this);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        searchButton.setOnClickListener(v -> search());
    }

    private void search() {
        String query = queryInput.getText().toString().trim();
        int split = query.indexOf(" - ");
        if (split <= 0 || split >= query.length() - 3) {
            Toast.makeText(this, "יש להזין בפורמט: אמן - שם השיר", Toast.LENGTH_LONG).show();
            return;
        }
        String artist = query.substring(0, split).trim();
        String song = query.substring(split + 3).trim();
        searchButton.setEnabled(false);
        results.removeAllViews();
        matches.clear();
        status.setText("מחפש תוצאות מתאימות...");
        new Thread(() -> {
            ArrayList<JSONObject> found = new ArrayList<>();
            String error = null;
            try {
                String q = "title:\"" + escape(song) + "\" AND mediatype:audio";
                String url = "https://archive.org/advancedsearch.php?q=" + URLEncoder.encode(q, "UTF-8")
                    + "&fl[]=identifier&fl[]=title&fl[]=creator&fl[]=licenseurl&rows=100&output=json";
                JSONObject response = getJson(url).getJSONObject("response");
                JSONArray docs = response.optJSONArray("docs");
                if (docs != null) for (int i = 0; i < docs.length(); i++) {
                    JSONObject item = docs.optJSONObject(i);
                    if (item == null) continue;
                    String title = item.optString("title", "");
                    String creators = fieldText(item.opt("creator"));
                    if (!containsNormalized(title, song) || !containsNormalized(creators, artist)) continue;
                    if (!hasOpenLicense(item.optString("licenseurl", ""))) continue;
                    found.add(item);
                }
            } catch (Exception e) { error = e.getMessage(); }
            final String err = error;
            runOnUiThread(() -> {
                searchButton.setEnabled(true);
                if (err != null) { status.setText("החיפוש נכשל: " + err); return; }
                matches.addAll(found);
                status.setText(found.size() + " תוצאות עם רישיון פתוח שעברו סינון. אין פירוש הדבר שהרישיון או איכות ההקלטה אומתו עצמאית.");
                if (found.isEmpty()) {
                    TextView none = new TextView(this);
                    none.setText("לא נמצאה התאמה. רוב הלהיטים המסחריים אינם זמינים להורדה חופשית במקור הזה.");
                    results.addView(none);
                }
                for (JSONObject item : found) {
                    String name = item.optString("title", "ללא שם");
                    String creator = fieldText(item.opt("creator"));
                    Button b = new Button(this);
                    b.setGravity(Gravity.CENTER_VERTICAL);
                    b.setText(name + "\n" + creator + "\nרישיון: " + item.optString("licenseurl"));
                    b.setOnClickListener(v -> confirmDownload(item, artist));
                    results.addView(b, new LinearLayout.LayoutParams(-1, -2));
                }
            });
        }).start();
    }

    private void confirmDownload(JSONObject item, String artist) {
        new AlertDialog.Builder(this).setTitle("הורדת הקלטה")
            .setMessage(item.optString("title") + "\nיוצר: " + fieldText(item.opt("creator"))
                + "\nרישיון: " + item.optString("licenseurl")
                + "\n\nהקובץ יישמר בתיקיית OfflineHits המתאימה. להמשיך?")
            .setPositiveButton("הורד", (d, w) -> download(item, artist))
            .setNegativeButton("ביטול", null).show();
    }

    private void download(JSONObject item, String artist) {
        status.setText("בודק קובץ להורדה...");
        new Thread(() -> {
            String message;
            try {
                String id = item.optString("identifier");
                JSONObject metadata = getJson("https://archive.org/metadata/" + URLEncoder.encode(id, "UTF-8"));
                JSONObject meta = metadata.optJSONObject("metadata");
                if (meta == null || !hasOpenLicense(meta.optString("licenseurl", "")) ||
                    !creatorIsExact(meta.opt("creator"), artist)) throw new Exception("פרטי היוצר או הרישיון לא אומתו. ההורדה בוטלה.");
                JSONArray files = metadata.optJSONArray("files");
                String mp3 = null;
                if (files != null) for (int i = 0; i < files.length(); i++) {
                    JSONObject f = files.optJSONObject(i);
                    if (f == null) continue;
                    String name = f.optString("name", "");
                    String format = f.optString("format", "").toLowerCase(Locale.ROOT);
                    if (name.toLowerCase(Locale.ROOT).endsWith(".mp3") &&
                        (format.contains("mp3") || format.contains("mpeg")) &&
                        !name.contains("_meta") && !name.contains("_files") &&
                        !f.optBoolean("private", false)) { mp3 = name; break; }
                }
                if (mp3 == null) throw new Exception("לא נמצא קובץ MP3 ציבורי בתוצאה.");
                String downloadUrl = "https://archive.org/download/" + URLEncoder.encode(id, "UTF-8") + "/" + encodePath(mp3);
                String folder = containsHebrew(artist) ? "OfflineHits/עברית/" : "OfflineHits/English/";
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(downloadUrl));
                request.setTitle(item.optString("title", "שיר"));
                request.setDescription("OfflineHits — הורדה ממקור בעל רישיון פתוח");
                request.setMimeType("audio/mpeg");
                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, folder + safeName(item.optString("title", "track")) + ".mp3");
                long downloadId = ((DownloadManager)getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(request);
                message = "ההורדה נשלחה למנהל ההורדות (מספר " + downloadId + "). כשהיא תסתיים, רענן את ספריית OfflineHits.";
            } catch (Exception e) { message = "ההורדה בוטלה: " + e.getMessage(); }
            final String result = message;
            runOnUiThread(() -> status.setText(result));
        }).start();
    }

    private JSONObject getJson(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "OfflineHits/1.3");
        try {
            if (c.getResponseCode() != 200) throw new Exception("שרת החיפוש החזיר HTTP " + c.getResponseCode());
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192]; int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            in.close();
            return new JSONObject(new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8));
        } finally { c.disconnect(); }
    }
    private String escape(String s) { return s.replace("\\", " ").replace("\"", " ").replace(":", " "); }
    private String fieldText(Object o) {
        if (o == null || o == JSONObject.NULL) return "";
        if (o instanceof JSONArray) { JSONArray a=(JSONArray)o; StringBuilder b=new StringBuilder(); for(int i=0;i<a.length();i++) b.append(" ").append(a.optString(i)); return b.toString().trim(); }
        return String.valueOf(o);
    }
    private boolean containsNormalized(String a, String b) {
        String x=normalize(a), y=normalize(b);
        return !y.isEmpty() && (" "+x+" ").contains(" "+y+" ");
    }
    private String normalize(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", " "); }
    private boolean hasOpenLicense(String s) { String x=s.toLowerCase(Locale.ROOT); return x.contains("creativecommons.org") || x.contains("publicdomain"); }
    private boolean creatorIsExact(Object creator, String artist) {
        String target=normalize(artist);
        if (creator instanceof JSONArray) { JSONArray a=(JSONArray)creator; for(int i=0;i<a.length();i++) if(normalize(a.optString(i)).equals(target)) return true; return false; }
        return creator != null && creator != JSONObject.NULL && normalize(String.valueOf(creator)).equals(target);
    }
    private boolean containsHebrew(String s) { for(int i=0;i<s.length();i++) if(s.charAt(i)>='א' && s.charAt(i)<='ת') return true; return false; }
    private String safeName(String s) { return s.replaceAll("[\\\\/:*?\"<>|]", "_").trim(); }
    private String encodePath(String s) throws Exception {
        String[] parts=s.split("/", -1); StringBuilder b=new StringBuilder();
        for(int i=0;i<parts.length;i++){if(i>0)b.append("/");b.append(URLEncoder.encode(parts[i],"UTF-8").replace("+","%20"));}
        return b.toString();
    }
}

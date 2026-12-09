package com.example.offlinehits;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    private EditText songs;
    private TextView status;
    private Button start;
    private final StringBuilder report = new StringBuilder();

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24,24,24,24);
        TextView heading = new TextView(this);
        heading.setText("OfflineHits — הורדת מוזיקה");
        heading.setTextSize(24);
        root.addView(heading);
        TextView hint = new TextView(this);
        hint.setText("כתוב בכל שורה אמן או 'אמן - שם השיר'. יורדו רק קבצים עם רישיון Creative Commons או נחלת הכלל.");
        root.addView(hint);
        songs = new EditText(this);
        songs.setMinLines(7);
        songs.setGravity(Gravity.TOP);
        songs.setHint("Artist - Song");
        songs.setText("Samantha Fox\nModern Talking\nSia\nAdele\nריטה\nשלמה ארצי");
        root.addView(songs, new LinearLayout.LayoutParams(-1,0,1));
        start = new Button(this);
        start.setText("חפש והורד");
        root.addView(start);
        ScrollView scroll = new ScrollView(this);
        status = new TextView(this);
        status.setText("מוכן");
        status.setTextIsSelectable(true);
        scroll.addView(status);
        root.addView(scroll, new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        start.setOnClickListener(v -> begin());
    }

    private void begin() {
        start.setEnabled(false);
        report.setLength(0);
        status.setText("מתחיל חיפוש...");
        String[] lines = songs.getText().toString().split("\\r?\\n");
        new Thread(() -> {
            int queued=0, skipped=0, errors=0;
            for (String raw: lines) {
                String q=raw.trim();
                if(q.isEmpty()) continue;
                addStatus("מחפש: " + q);
                if(q.indexOf(" - ")<=0 || q.indexOf(" - ")>=q.length()-3) {
                    skipped++;
                    addStatus("דילוג — כדי למנוע הורדת קובץ שגוי, יש להזין גם שם שיר בפורמט: אמן - שם השיר");
                    continue;
                }
                try {
                    JSONObject item=findItem(q);
                    if(item==null) { skipped++; addStatus("לא נמצאה התאמה אמינה לאמן/לשיר עם רישיון פתוח: " + q); continue; }
                    String id=item.optString("identifier");
                    String title=repairText(item.optString("title", q));
                    JSONObject meta=getJson("https://archive.org/metadata/"+URLEncoder.encode(id,"UTF-8"));
                    JSONObject m=meta.optJSONObject("metadata");
                    String license=m==null?"":m.optString("licenseurl","");
                    if(m==null || !creatorIsExact(m.opt("creator"), artistFromQuery(q))) {
                        skipped++; addStatus("דילוג — היוצר בפרטי ההקלטה אינו תואם בדיוק לחיפוש: " + title); continue;
                    }
                    if(!hasOpenLicense(license)) {
                        skipped++; addStatus("דילוג — הרישיון לא מאומת בפרטי ההקלטה: " + title); continue;
                    }
                    JSONArray fs=meta.optJSONArray("files");
                    String mp3=null;
                    if(fs!=null) for(int i=0;i<fs.length();i++){
                        JSONObject file=fs.optJSONObject(i);
                        if(file==null) continue;
                        String name=file.optString("name","");
                        String format=file.optString("format","");
                        if(name.toLowerCase(Locale.ROOT).endsWith(".mp3") &&
                           (format.toLowerCase(Locale.ROOT).contains("mp3") || format.toLowerCase(Locale.ROOT).contains("mpeg")) &&
                           !name.contains("_meta") && !name.contains("_files") &&
                           !file.optBoolean("private",false)) { mp3=name; break; }
                    }
                    if(mp3==null){skipped++; addStatus("נמצאה רשומה מתאימה אך אין בה קובץ MP3: " + title); continue;}
                    String url="https://archive.org/download/"+URLEncoder.encode(id,"UTF-8")+"/"+encodePath(mp3);
                    String subfolder=containsHebrew(q)?"OfflineHits/עברית/":"OfflineHits/English/";
                    DownloadManager.Request req=new DownloadManager.Request(Uri.parse(url));
                    req.setTitle(title);
                    req.setDescription("OfflineHits — " + license);
                    req.setMimeType("audio/mpeg");
                    req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    req.setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, subfolder+safeName(title)+".mp3");
                    long downloadId=((DownloadManager)getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(req);
                    queued++;
                    addStatus("נשלח למנהל ההורדות (מספר " + downloadId + "): " + title);
                } catch(Exception e) {
                    errors++;
                    addStatus("שגיאה ב-" + q + ": " + e.getClass().getSimpleName() + " — " + e.getMessage());
                }
            }
            final int qn=queued, sn=skipped, en=errors;
            runOnUiThread(() -> {
                addStatus("סיום חיפוש. נשלחו להורדה: " + qn + " | דולגו: " + sn + " | שגיאות: " + en);
                addStatus("שים לב: 'נשלח להורדה' אינו אישור שהקובץ כבר הושלם. בדוק גם את התראות/מנהל ההורדות.");
                start.setEnabled(true);
            });
        }).start();
    }

    private JSONObject findItem(String input) throws Exception {
        String artist=input, track="";
        int split=input.indexOf(" - ");
        if(split>0 && split<input.length()-3) {
            artist=input.substring(0,split).trim();
            track=input.substring(split+3).trim();
        }
        ArrayList<String> queries=new ArrayList<>();
        if(!track.isEmpty()) queries.add("title:\"" + escapeQuery(track) + "\" AND mediatype:audio");
        queries.add("creator:\"" + escapeQuery(artist) + "\" AND mediatype:audio");
        for(String query:queries) {
            String url="https://archive.org/advancedsearch.php?q="+URLEncoder.encode(query,"UTF-8")+
                "&fl[]=identifier&fl[]=title&fl[]=creator&fl[]=licenseurl&rows=100&start=0&output=json";
            JSONObject response=getJson(url).getJSONObject("response");
            JSONArray docs=response.optJSONArray("docs");
            if(docs==null) continue;
            for(int i=0;i<docs.length();i++) {
                JSONObject d=docs.optJSONObject(i);
                if(d==null || d.optString("identifier","").isEmpty()) continue;
                String creators=fieldText(d.opt("creator"));
                String title=repairText(d.optString("title",""));
                // Never accept a result just because it was the first search hit.
                if(!containsNormalized(creators,artist)) continue;
                if(!track.isEmpty() && !containsNormalized(title,track)) continue;
                if(!hasOpenLicense(d.optString("licenseurl",""))) continue;
                JSONObject full=getJson("https://archive.org/metadata/"+URLEncoder.encode(d.optString("identifier"),"UTF-8"));
                JSONObject metadata=full.optJSONObject("metadata");
                if(metadata==null || !creatorIsExact(metadata.opt("creator"),artist)) continue;
                if(!hasOpenLicense(metadata.optString("licenseurl",""))) continue;
                return d;
            }
        }
        return null;
    }

    private String artistFromQuery(String input) {
        int split=input.indexOf(" - ");
        return split>0 ? input.substring(0,split).trim() : input.trim();
    }
    private boolean creatorIsExact(Object creator, String artist) {
        if(creator==null || creator==JSONObject.NULL) return false;
        String target=normalizeName(artist);
        if(creator instanceof JSONArray) {
            JSONArray a=(JSONArray)creator;
            for(int i=0;i<a.length();i++) if(normalizeName(a.optString(i,"")).equals(target)) return true;
            return false;
        }
        return normalizeName(String.valueOf(creator)).equals(target);
    }
    private String normalizeName(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll("\\s+"," ");
    }
    private boolean hasOpenLicense(String license) {
        String low=license.toLowerCase(Locale.ROOT);
        return low.contains("creativecommons.org") || low.contains("publicdomain");
    }
    private String fieldText(Object value) {
        if(value==null || value==JSONObject.NULL) return "";
        if(value instanceof JSONArray) {
            JSONArray a=(JSONArray)value; StringBuilder b=new StringBuilder();
            for(int i=0;i<a.length();i++) b.append(' ').append(a.optString(i,""));
            return b.toString();
        }
        return String.valueOf(value);
    }
    private boolean containsNormalized(String haystack,String needle) {
        String h=haystack.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
        String n=needle.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
        return !n.isEmpty() && (" "+h+" ").contains(" "+n+" ");
    }
    private String repairText(String s) {
        if(s==null) return "";
        if(s.contains("Ã") || s.contains("Â") || s.contains("â€")) {
            try { return new String(s.getBytes("ISO-8859-1"),"UTF-8"); } catch(Exception ignored) {}
        }
        return s;
    }
    private String escapeQuery(String s) {
        return s.replace("\\"," ").replace("\""," ").replace(":"," ");
    }
    private JSONObject getJson(String s) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(s).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent","OfflineHits/1.2");
        try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192]; int n; while((n=in.read(b))!=-1) out.write(b,0,n);
            return new JSONObject(out.toString("UTF-8"));
        } finally { c.disconnect(); }
    }
    private void addStatus(String s) {
        runOnUiThread(() -> {
            report.append(s).append("\\n");
            status.setText(report.toString());
        });
    }
    private boolean containsHebrew(String s){for(char c:s.toCharArray())if(c>='א'&&c<='ת')return true;return false;}
    private String safeName(String s){return s.replaceAll("[^a-zA-Z0-9א-ת _-]","").trim().replace(' ','_');}
    private String encodePath(String s){return Uri.encode(s, "/");}
}

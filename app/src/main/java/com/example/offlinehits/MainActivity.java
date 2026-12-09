package com.example.offlinehits;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.ViewGroup;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;

public class MainActivity extends Activity {
    private EditText songs;
    private TextView status;
    private Button start;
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
        hint.setText("כתוב שיר בכל שורה. האפליקציה תחפש קבצים שמסומנים ברישיון המאפשר הורדה.");
        root.addView(hint);
        songs = new EditText(this);
        songs.setMinLines(8);
        songs.setGravity( android.view.Gravity.TOP );
        songs.setHint("Artist - Song");
        songs.setText("Samantha Fox\nModern Talking\nSia\nAdele\nריטה\nשלמה ארצי");
        root.addView(songs, new LinearLayout.LayoutParams(-1,0,1));
        start = new Button(this);
        start.setText("חפש והורד");
        root.addView(start);
        status = new TextView(this);
        status.setText("מוכן");
        root.addView(status);
        setContentView(root);
        start.setOnClickListener(v -> begin());
    }
    private void begin() {
        start.setEnabled(false);
        String[] lines = songs.getText().toString().split("\\r?\\n");
        new Thread(() -> {
            int done=0;
            for (String raw: lines) {
                String q=raw.trim();
                if(q.isEmpty()) continue;
                setStatus("מחפש: "+q);
                try {
                    JSONObject item=findItem(q);
                    if(item==null) { setStatus("לא נמצאה התאמה מותרת: "+q); continue; }
                    String id=item.optString("identifier");
                    JSONObject meta=getJson("https://archive.org/metadata/"+URLEncoder.encode(id,"UTF-8"));
                    JSONObject m=meta.optJSONObject("metadata");
                    String license=m==null?"":m.optString("licenseurl","");
                    if(!(license.toLowerCase().contains("creativecommons.org") || license.toLowerCase().contains("publicdomain"))) {
                        setStatus("דילוג — לא נמצא רישיון מתאים: "+q); continue;
                    }
                    JSONArray fs=meta.optJSONArray("files");
                    String mp3=null;
                    if(fs!=null) for(int i=0;i<fs.length();i++){
                        JSONObject f=fs.optJSONObject(i);
                        if(f==null) continue;
                        String name=f.optString("name","");
                        if(name.toLowerCase().endsWith(".mp3") && !name.contains("_meta") && !name.contains("_files")) { mp3=name; break; }
                    }
                    if(mp3==null){setStatus("אין קובץ MP3: "+q);continue;}
                    String url="https://archive.org/download/"+URLEncoder.encode(id,"UTF-8")+"/"+encodePath(mp3);
                    String folder=containsHebrew(q)?"Music/OfflineHits/עברית":"Music/OfflineHits/English";
                    DownloadManager.Request req=new DownloadManager.Request(Uri.parse(url));
                    req.setTitle(q);
                    req.setDescription("OfflineHits");
                    req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    req.setDestinationInExternalPublicDir(folder, safeName(q)+".mp3");
                    ((DownloadManager)getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(req);
                    done++;
                    setStatus("נוסף להורדה: "+q);
                } catch(Exception e) { setStatus("שגיאה ב-"+q+": "+e.getMessage()); }
            }
            final int count=done;
            runOnUiThread(() -> {status.setText("הסתיים. נוספו "+count+" הורדות."); start.setEnabled(true);});
        }).start();
    }
    private JSONObject findItem(String q) throws Exception {
        String url="https://archive.org/advancedsearch.php?q="+URLEncoder.encode("title:"+q+" AND mediatype:audio","UTF-8")+"&fl[]=identifier&fl[]=title&rows=5&page=1&output=json";
        JSONObject data=getJson(url).getJSONObject("response");
        JSONArray docs=data.getJSONArray("docs");
        for(int i=0;i<docs.length();i++){
            JSONObject d=docs.getJSONObject(i);
            JSONObject meta=getJson("https://archive.org/metadata/"+URLEncoder.encode(d.optString("identifier"),"UTF-8"));
            JSONObject m=meta.optJSONObject("metadata");
            String l=m==null?"":m.optString("licenseurl","");
            if(l.toLowerCase().contains("creativecommons.org") || l.toLowerCase().contains("publicdomain")) return d;
        }
        return null;
    }
    private JSONObject getJson(String s) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(s).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent","OfflineHits/1.0");
        try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192]; int n; while((n=in.read(b))!=-1) out.write(b,0,n);
            return new JSONObject(out.toString("UTF-8"));
        } finally { c.disconnect(); }
    }
    private void setStatus(String s){runOnUiThread(()->status.setText(s));}
    private boolean containsHebrew(String s){for(char c:s.toCharArray())if(c>='א'&&c<='ת')return true;return false;}
    private String safeName(String s){return s.replaceAll("[^a-zA-Z0-9א-ת _-]","").trim().replace(' ','_');}
    private String encodePath(String s){try{return new URI(null,null,"/"+s,null).getRawPath().substring(1);}catch(Exception e){return s.replace(" ","%20");}}
}

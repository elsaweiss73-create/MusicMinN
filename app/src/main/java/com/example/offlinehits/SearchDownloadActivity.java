package com.example.offlinehits;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;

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
        title.setText("חיפוש שירים מסחריים");
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        root.addView(title);
        TextView hint = new TextView(this);
        hint.setText("חפש לפי שם אמן, שם שיר או חלק ממנו. החיפוש מציג שירים מקטלוג Apple Music/iTunes, כולל קישורים להאזנה ולרכישה.");
        root.addView(hint);
        queryInput = new EditText(this);
        queryInput.setSingleLine(true);
        queryInput.setHint("למשל Adele או Hello");
        root.addView(queryInput);
        searchButton = new Button(this);
        searchButton.setText("חפש בקטלוג");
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
        if (query.isEmpty()) {
            Toast.makeText(this, "הזן שם אמן או חלק משם השיר", Toast.LENGTH_LONG).show();
            return;
        }
        searchButton.setEnabled(false);
        results.removeAllViews();
        matches.clear();
        status.setText("מחפש בקטלוג המוזיקה...");
        new Thread(() -> {
            ArrayList<JSONObject> found = new ArrayList<>();
            String error = null;
            try {
                String address = "https://itunes.apple.com/search?term=" +
                    URLEncoder.encode(query, "UTF-8") +
                    "&entity=song&limit=50&country=IL";
                JSONObject response = getJson(address);
                JSONArray items = response.optJSONArray("results");
                if (items != null) for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.optJSONObject(i);
                    if (item != null && item.has("trackName") && item.has("artistName")) found.add(item);
                }
            } catch (Exception e) { error = e.getMessage(); }
            final String err = error;
            runOnUiThread(() -> {
                searchButton.setEnabled(true);
                if (err != null) { status.setText("החיפוש נכשל: " + err); return; }
                matches.addAll(found);
                status.setText(found.size() + " תוצאות מקטלוג מסחרי. בחר שיר כדי לפתוח את עמוד Apple להאזנה או לרכישה.");
                if (found.isEmpty()) {
                    TextView none = new TextView(this);
                    none.setText("לא נמצאו תוצאות. נסה איות אחר או חיפוש קצר יותר.");
                    results.addView(none);
                }
                for (JSONObject item : found) {
                    String name = item.optString("trackName", "ללא שם");
                    String artist = item.optString("artistName", "");
                    String album = item.optString("collectionName", "");
                    Button b = new Button(this);
                    b.setGravity(Gravity.CENTER_VERTICAL);
                    b.setText(name + "\n" + artist + (album.isEmpty() ? "" : "\n" + album));
                    b.setOnClickListener(v -> openStorePage(item));
                    results.addView(b, new LinearLayout.LayoutParams(-1, -2));
                }
            });
        }).start();
    }

    private void openStorePage(JSONObject item) {
        String link = item.optString("trackViewUrl", "");
        if (link.isEmpty()) {
            Toast.makeText(this, "לא נמצא קישור לעמוד השיר", Toast.LENGTH_LONG).show();
            return;
        }
        String message = item.optString("trackName") + "\n" + item.optString("artistName") +
            "\n\nהעמוד הרשמי ייפתח בדפדפן או באפליקציית Apple המתאימה. רכישה והורדת קובץ מלא תלויות בזמינות ובתנאי החנות.";
        new android.app.AlertDialog.Builder(this).setTitle("פתיחת השיר")
            .setMessage(message)
            .setPositiveButton("פתח עמוד שיר", (d, w) -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link))); }
                catch (Exception e) { Toast.makeText(this, "לא ניתן לפתוח את הקישור", Toast.LENGTH_LONG).show(); }
            })
            .setNegativeButton("ביטול", null).show();
    }

    private JSONObject getJson(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "OfflineHits/1.5");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("שרת החיפוש החזיר HTTP " + code);
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192]; int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            in.close();
            return new JSONObject(new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8));
        } finally { c.disconnect(); }
    }
}

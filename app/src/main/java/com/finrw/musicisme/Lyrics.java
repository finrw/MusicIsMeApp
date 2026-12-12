package com.finrw.musicisme;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

// Mengambil lirik dari LRCLIB (database lirik gratis isian pengguna, tanpa API key).
class Lyrics {

    static String fetch(Song song) throws Exception {
        String title = song.title
                .replaceAll("\\(.*?\\)|\\[.*?\\]", " ")
                .replaceAll("(?i)official|lyrics?|video|audio", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (!song.artist.isEmpty()) {
            String found = search(song.artist + " " + title);
            if (found != null) return found;
        }
        return search(title);
    }

    private static String search(String query) throws Exception {
        URL url = new URL("https://lrclib.net/api/search?q=" + URLEncoder.encode(query, "UTF-8"));
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "MusicIsMe/0.2");
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            StringBuilder body = new StringBuilder();
            BufferedReader reader = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) body.append(line).append('\n');
            reader.close();
            JSONArray array = new JSONArray(body.toString());
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                if (!o.isNull("plainLyrics")) {
                    String text = o.getString("plainLyrics").trim();
                    if (!text.isEmpty()) return text;
                }
            }
            return null;
        } finally {
            c.disconnect();
        }
    }
}

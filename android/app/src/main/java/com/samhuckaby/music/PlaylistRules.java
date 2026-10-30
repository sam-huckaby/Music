package com.samhuckaby.music;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class PlaylistRules {
  private PlaylistRules() {}

  static String initials(String name) {
    String value = GenreRules.initials(name);
    return value.isEmpty() ? "?" : value.substring(0,
        value.offsetByCodePoints(0, Math.min(3, value.codePointCount(0, value.length()))));
  }

  static String preview(String name) {
    int length = name.codePointCount(0, name.length());
    return length > 16 ? name.substring(0, name.offsetByCodePoints(0, 15)) + "…" : name;
  }

  static List<Models.Song> playableOffline(List<Models.Song> songs, Predicate<Models.Song> downloaded) {
    ArrayList<Models.Song> playable = new ArrayList<>();
    for (Models.Song song : songs) if (downloaded.test(song)) playable.add(song);
    return playable;
  }

  static Models.Playlist appliedChange(Models.Playlist previous, String name, Models.Song add, Integer remove) {
    JSONObject json = previous.json();
    try {
      if (name != null) json.put("name", name);
      if (add != null || remove != null) {
        ArrayList<Models.Song> songs = new ArrayList<>(previous.songs);
        if (remove != null && remove >= 0 && remove < songs.size()) songs.remove((int) remove);
        if (add != null) songs.add(add);
        JSONArray entries = new JSONArray();
        int duration = 0;
        for (Models.Song song : songs) { entries.put(song.json()); duration += song.duration; }
        json.put("entry", entries);
        json.put("songCount", songs.size());
        json.put("duration", duration);
      }
    } catch (JSONException ignored) { }
    return new Models.Playlist(json);
  }
}

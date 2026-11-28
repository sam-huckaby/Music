package com.samhuckaby.music;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class Models {
  private Models() {}

  static final class Server {
    final String id, name, url, username, password;
    final Integer maxBitRate;

    Server(
        String id, String name, String url, String username, String password, Integer maxBitRate) {
      this.id = id;
      this.name = name;
      this.url = url;
      this.username = username;
      this.password = password;
      this.maxBitRate = maxBitRate;
    }

    JSONObject json() throws JSONException {
      JSONObject o = new JSONObject();
      o.put("id", id);
      o.put("name", name);
      o.put("url", url);
      o.put("username", username);
      o.put("password", password);
      if (maxBitRate != null) o.put("maxBitRate", maxBitRate);
      return o;
    }

    static Server from(JSONObject o) {
      return new Server(
          o.optString("id"),
          o.optString("name"),
          o.optString("url"),
          o.optString("username"),
          o.optString("password"),
          o.has("maxBitRate") ? o.optInt("maxBitRate") : null);
    }
  }

  static class Artist {
    final String id, name, coverArt;
    final int albumCount;

    Artist(JSONObject o) {
      id = o.optString("id");
      name = o.optString("name", "Unknown artist");
      coverArt = o.optString("coverArt", id);
      albumCount = o.optInt("albumCount");
    }

    JSONObject json() {
      JSONObject o = new JSONObject();
      try {
        o.put("id", id);
        o.put("name", name);
        o.put("coverArt", coverArt);
        o.put("albumCount", albumCount);
      } catch (JSONException ignored) {
      }
      return o;
    }
  }

  static class Album {
    final String id, name, artist, artistId, coverArt, genre;
    final int songCount, duration, year;
    List<Song> songs = List.of();
    List<Bookmark> markers = List.of();
    List<BookGroup> groups = List.of();

    List<Bookmark> navigation() {
      ArrayList<Bookmark> result = new ArrayList<>();
      for (int i = 0; i < songs.size(); i++) {
        Song song = songs.get(i);
        boolean found = false;
        for (Bookmark chapter : markers) {
          if (!chapter.trackId.equals(song.id)) continue;
          found = true;
          String bookTitle = "";
          for (BookGroup group : groups)
            if (group.trackId.equals(song.id) && group.chapterIds.contains(chapter.id)) {
              bookTitle = group.title;
              break;
            }
          result.add(new Bookmark(chapter.id, song.id, chapter.title, chapter.startMs, chapter.endMs, i, bookTitle));
        }
        if (!found) result.add(new Bookmark(song.id, song.id, song.title, 0, song.duration * 1000, i, ""));
      }
      return result;
    }

    Album(JSONObject o) {
      id = o.optString("id");
      name = o.optString("name", "Unknown album");
      artist = o.optString("artist", "Unknown artist");
      artistId = o.optString("artistId");
      coverArt = o.optString("coverArt", id);
      genre = o.optString("genre");
      songCount = o.optInt("songCount");
      duration = o.optInt("duration");
      year = o.optInt("year");
    }

    JSONObject json() {
      JSONObject o = new JSONObject();
      try {
        o.put("id", id);
        o.put("name", name);
        o.put("artist", artist);
        o.put("artistId", artistId);
        o.put("coverArt", coverArt);
        o.put("genre", genre);
        o.put("songCount", songCount);
        o.put("duration", duration);
        o.put("year", year);
      } catch (JSONException ignored) {
      }
      return o;
    }
  }

  static class Bookmark {
    final String id, trackId, title, bookTitle;
    final int startMs, endMs, fileIndex;

    Bookmark(JSONObject o) {
      this(o.optString("id"), o.optString("trackId"), o.optString("title"),
          o.optInt("startMs"), o.optInt("endMs"), -1, "");
    }

    Bookmark(String id, String trackId, String title, int startMs, int endMs, int fileIndex, String bookTitle) {
      this.id = id;
      this.trackId = trackId;
      this.title = title;
      this.startMs = startMs;
      this.endMs = endMs;
      this.fileIndex = fileIndex;
      this.bookTitle = bookTitle;
    }
  }

  static class BookGroup {
    final String trackId, title;
    final List<String> chapterIds;
    BookGroup(JSONObject o) {
      trackId = o.optString("trackId");
      title = o.optString("title");
      ArrayList<String> ids = new ArrayList<>();
      org.json.JSONArray children = o.optJSONArray("chapterIds");
      if (children != null) for (int i = 0; i < children.length(); i++) ids.add(children.optString(i));
      chapterIds = List.copyOf(ids);
    }
  }

  static class Song {
    final String id, title, album, albumId, artist, artistId, coverArt, suffix, contentType, genre;
    final int duration, year, track, discNumber, bitRate;
    final List<Role> roles;

    Song(String id, String title) {
      this.id = id;
      this.title = title;
      album = "";
      albumId = "";
      artist = "Unknown artist";
      artistId = "";
      coverArt = "";
      suffix = "";
      contentType = "";
      genre = "";
      duration = 0;
      year = 0;
      track = 0;
      discNumber = 1;
      bitRate = 0;
      roles = List.of();
    }

    Song(JSONObject o) {
      id = o.optString("id");
      title = o.optString("title", "Unknown song");
      album = o.optString("album");
      albumId = o.optString("albumId");
      artist = o.optString("artist", "Unknown artist");
      artistId = o.optString("artistId");
      coverArt = o.optString("coverArt", albumId);
      suffix = o.optString("suffix");
      contentType = o.optString("contentType");
      genre = o.optString("genre");
      duration = o.optInt("duration");
      year = o.optInt("year");
      track = o.optInt("track");
      discNumber = o.optInt("discNumber", 1);
      bitRate = o.optInt("bitRate");
      ArrayList<Role> r = new ArrayList<>();
      addRefs(r, o.opt("artists"), "Track artist");
      addRefs(r, o.opt("albumArtists"), "Album artist");
      for (JSONObject c : objects(o.opt("contributors"))) {
        JSONObject a = c.optJSONObject("artist");
        if (a != null)
          r.add(
              new Role(
                  a.optString("id"),
                  titleCase(c.optString("role"))
                      + (c.optString("subRole").isEmpty() ? "" : " · " + c.optString("subRole"))));
      }
      roles = List.copyOf(r);
    }

    JSONObject json() {
      JSONObject o = new JSONObject();
      try {
        o.put("id", id);
        o.put("title", title);
        o.put("album", album);
        o.put("albumId", albumId);
        o.put("artist", artist);
        o.put("artistId", artistId);
        o.put("coverArt", coverArt);
        o.put("suffix", suffix);
        o.put("contentType", contentType);
        o.put("genre", genre);
        o.put("duration", duration);
        o.put("year", year);
        o.put("track", track);
        o.put("discNumber", discNumber);
        o.put("bitRate", bitRate);
      } catch (JSONException ignored) {
      }
      return o;
    }

    private static void addRefs(List<Role> out, Object raw, String role) {
      for (JSONObject x : objects(raw)) out.add(new Role(x.optString("id"), role));
    }

    private static String titleCase(String s) {
      if (s.isEmpty()) return "Contributor";
      StringBuilder b = new StringBuilder(s.length());
      boolean cap = true;
      for (char c : s.toCharArray()) {
        b.append(cap ? Character.toUpperCase(c) : c);
        cap = Character.isWhitespace(c);
      }
      return b.toString();
    }
  }

  static final class Genre {
    final String value, name;
    final int songCount, albumCount;

    Genre(JSONObject o) {
      value = o.optString("value");
      name = o.optString("name", value);
      songCount = o.optInt("songCount");
      albumCount = o.optInt("albumCount");
    }

    Genre(String name, int songCount, int albumCount) {
      this.value = name;
      this.name = name;
      this.songCount = songCount;
      this.albumCount = albumCount;
    }
  }

  static final class Playlist {
    final String id, name, owner;
    final int songCount, duration;
    final boolean readonly, entriesCached;
    final List<Song> songs;

    Playlist(JSONObject o) {
      id = o.optString("id");
      name = o.optString("name");
      owner = o.optString("owner");
      songCount = o.optInt("songCount");
      duration = o.optInt("duration");
      readonly = o.optBoolean("readonly", true);
      entriesCached = o.has("entry");
      songs = entriesCached ? List.copyOf(parseArray(o.opt("entry"), Song::new)) : List.of();
    }

    JSONObject json() {
      JSONObject o = new JSONObject();
      try {
        o.put("id", id);
        o.put("name", name);
        o.put("owner", owner);
        o.put("songCount", songCount);
        o.put("duration", duration);
        o.put("readonly", readonly);
        if (entriesCached) {
          JSONArray entries = new JSONArray();
          for (Song song : songs) entries.put(song.json());
          o.put("entry", entries);
        }
      } catch (JSONException ignored) {
      }
      return o;
    }
  }

  record AudiobookProgress(String albumId, String trackId, long positionMs, boolean completed) {
    AudiobookProgress(JSONObject o) {
      this(
          o.optString("albumId"),
          o.optString("trackId"),
          Math.max(0, o.optLong("positionMs")),
          o.optBoolean("completed"));
    }
  }

  record Role(String artistId, String label) {}

  static <T> List<T> parseArray(Object raw, Parser<T> parser) {
    ArrayList<T> out = new ArrayList<>();
    for (JSONObject o : objects(raw)) out.add(parser.parse(o));
    return out;
  }

  private static List<JSONObject> objects(Object raw) {
    ArrayList<JSONObject> out = new ArrayList<>();
    if (raw instanceof JSONObject) oAdd(out, (JSONObject) raw);
    else if (raw instanceof JSONArray) {
      JSONArray a = (JSONArray) raw;
      for (int i = 0; i < a.length(); i++) {
        JSONObject o = a.optJSONObject(i);
        if (o != null) oAdd(out, o);
      }
    }
    return out;
  }

  private static void oAdd(List<JSONObject> out, JSONObject value) {
    out.add(value);
  }

  interface Parser<T> {
    T parse(JSONObject o);
  }
}

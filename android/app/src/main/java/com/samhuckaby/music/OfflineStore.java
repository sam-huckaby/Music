package com.samhuckaby.music;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

final class OfflineStore extends SQLiteOpenHelper {
  static final String ACTION_CHANGED = "com.samhuckaby.music.OFFLINE_CHANGED";
  static final String QUEUED = "queued",
      DOWNLOADING = "downloading",
      SAVED = "saved",
      FAILED = "failed";
  private final Context context;

  OfflineStore(Context context) {
    super(context, "offline_music.db", null, 2);
    this.context = context.getApplicationContext();
  }

  @Override
  public void onCreate(SQLiteDatabase db) {
    db.execSQL(
        "CREATE TABLE songs(server_key TEXT NOT NULL,song_id TEXT NOT NULL,song_json TEXT NOT"
            + " NULL,album_json TEXT NOT NULL,path TEXT,state TEXT NOT NULL,bytes INTEGER NOT NULL"
            + " DEFAULT 0,error TEXT NOT NULL DEFAULT '',direct_save INTEGER NOT NULL DEFAULT"
            + " 0,album_save INTEGER NOT NULL DEFAULT 0,updated INTEGER NOT NULL,PRIMARY"
            + " KEY(server_key,song_id))");
    createPlaylistTable(db);
  }

  @Override
  public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
    if (oldVersion < 2) createPlaylistTable(db);
  }

  private static void createPlaylistTable(SQLiteDatabase db) {
    db.execSQL("CREATE TABLE playlists(server_key TEXT NOT NULL,playlist_id TEXT NOT NULL,"
        + "metadata_json TEXT NOT NULL,detail_json TEXT,PRIMARY KEY(server_key,playlist_id))");
  }

  synchronized void cachePlaylists(Models.Server server, List<Models.Playlist> playlists) {
    String key = serverKey(server);
    SQLiteDatabase db = getWritableDatabase();
    Map<String, String> details = new HashMap<>();
    try (Cursor cursor = db.query("playlists", new String[] {"playlist_id", "detail_json"},
        "server_key=?", new String[] {key}, null, null, null)) {
      while (cursor.moveToNext()) details.put(cursor.getString(0), cursor.getString(1));
    }
    db.beginTransaction();
    try {
      db.delete("playlists", "server_key=?", new String[] {key});
      for (Models.Playlist playlist : playlists) {
        ContentValues values = new ContentValues();
        values.put("server_key", key);
        values.put("playlist_id", playlist.id);
        values.put("metadata_json", playlist.json().toString());
        if (playlist.entriesCached) values.put("detail_json", playlist.json().toString());
        else values.put("detail_json", details.get(playlist.id));
        db.insertOrThrow("playlists", null, values);
      }
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
  }

  synchronized void cachePlaylist(Models.Server server, Models.Playlist playlist) {
    ContentValues values = new ContentValues();
    values.put("server_key", serverKey(server));
    values.put("playlist_id", playlist.id);
    values.put("metadata_json", playlist.json().toString());
    values.put("detail_json", playlist.json().toString());
    getWritableDatabase().insertWithOnConflict("playlists", null, values, SQLiteDatabase.CONFLICT_REPLACE);
  }

  synchronized void cachePlaylistEntries(Models.Server server, Models.Playlist playlist) {
    ContentValues values = new ContentValues();
    values.put("detail_json", playlist.json().toString());
    getWritableDatabase().update("playlists", values, "server_key=? AND playlist_id=?",
        new String[] {serverKey(server), playlist.id});
  }

  synchronized void removePlaylist(Models.Server server, String id) {
    getWritableDatabase().delete("playlists", "server_key=? AND playlist_id=?",
        new String[] {serverKey(server), id});
  }

  synchronized List<Models.Playlist> cachedPlaylists(Models.Server server) {
    ArrayList<Models.Playlist> result = new ArrayList<>();
    try (Cursor cursor = getReadableDatabase().query("playlists", new String[] {"metadata_json"},
        "server_key=?", new String[] {serverKey(server)}, null, null, null)) {
      while (cursor.moveToNext()) {
        try { result.add(new Models.Playlist(new JSONObject(cursor.getString(0)))); }
        catch (Exception ignored) { }
      }
    }
    result.sort(Comparator.comparing(p -> p.name.toLowerCase(Locale.ROOT)));
    return result;
  }

  synchronized Models.Playlist cachedPlaylist(Models.Server server, String id) {
    try (Cursor cursor = getReadableDatabase().query("playlists",
        new String[] {"metadata_json", "detail_json"}, "server_key=? AND playlist_id=?",
        new String[] {serverKey(server), id}, null, null, null)) {
      if (!cursor.moveToFirst() || cursor.isNull(1)) return null;
      JSONObject metadata = new JSONObject(cursor.getString(0));
      metadata.put("entry", new JSONObject(cursor.getString(1)).opt("entry"));
      return new Models.Playlist(metadata);
    } catch (Exception ignored) {
      return null;
    }
  }

  static String serverKey(Models.Server server) {
    return server.id
        + "/"
        + Subsonic.md5(Format.normalizeUrl(server.url) + "\u0000" + server.username);
  }

  private static String safe(String value) {
    return value.replaceAll("[^A-Za-z0-9._-]", "_");
  }

  File audioFile(String serverKey, String songId) {
    File dir = new File(context.getFilesDir(), "offline/" + safe(serverKey) + "/audio");
    if (!dir.exists()) dir.mkdirs();
    return new File(dir, Subsonic.md5(songId) + ".mp3");
  }

  File artworkFile(String serverKey, String coverId) {
    File dir = new File(context.getFilesDir(), "offline/" + safe(serverKey) + "/artwork");
    if (!dir.exists()) dir.mkdirs();
    return new File(dir, Subsonic.md5(coverId) + ".jpg");
  }

  File localArtwork(Models.Server server, String coverId) {
    if (server == null || coverId == null || coverId.isEmpty()) return null;
    File file = artworkFile(serverKey(server), coverId);
    return file.isFile() && file.length() > 0 ? file : null;
  }

  synchronized void request(
      Models.Server server,
      Models.Song song,
      Models.Album album,
      boolean direct,
      boolean fromAlbum) {
    String key = serverKey(server);
    Existing existing = existing(key, song.id);
    ContentValues values = new ContentValues();
    values.put("server_key", key);
    values.put("song_id", song.id);
    values.put("song_json", song.json().toString());
    values.put(
        "album_json", album == null ? albumFromSong(song).toString() : album.json().toString());
    values.put("path", existing == null ? "" : existing.path);
    values.put(
        "state",
        existing != null && SAVED.equals(existing.state) && new File(existing.path).isFile()
            ? SAVED
            : QUEUED);
    values.put("bytes", existing == null ? 0 : existing.bytes);
    values.put("error", "");
    values.put("direct_save", direct || (existing != null && existing.direct) ? 1 : 0);
    values.put("album_save", fromAlbum || (existing != null && existing.album) ? 1 : 0);
    values.put("updated", System.currentTimeMillis());
    getWritableDatabase()
        .insertWithOnConflict("songs", null, values, SQLiteDatabase.CONFLICT_REPLACE);
  }

  synchronized void downloading(String key, String songId) {
    updateState(key, songId, DOWNLOADING, "", null, 0);
  }

  synchronized void saved(String key, String songId, File file) {
    updateState(key, songId, SAVED, "", file.getAbsolutePath(), file.length());
  }

  synchronized void failed(String key, String songId, String message) {
    updateState(key, songId, FAILED, message == null ? "Download failed." : message, null, 0);
  }

  private void updateState(
      String key, String songId, String state, String error, String path, long bytes) {
    ContentValues values = new ContentValues();
    values.put("state", state);
    values.put("error", error);
    values.put("updated", System.currentTimeMillis());
    if (path != null) {
      values.put("path", path);
      values.put("bytes", bytes);
    }
    getWritableDatabase()
        .update("songs", values, "server_key=? AND song_id=?", new String[] {key, songId});
  }

  synchronized boolean wanted(String key, String songId) {
    Existing value = existing(key, songId);
    return value != null && (value.direct || value.album);
  }

  synchronized String state(Models.Server server, String songId) {
    Existing value = server == null ? null : existing(serverKey(server), songId);
    if (value != null && SAVED.equals(value.state) && !new File(value.path).isFile()) {
      failed(serverKey(server), songId, "Downloaded file is missing.");
      return FAILED;
    }
    return value == null ? "" : value.state;
  }

  synchronized File savedFile(Models.Server server, String songId) {
    if (server == null) return null;
    Existing value = existing(serverKey(server), songId);
    if (value == null || !SAVED.equals(value.state)) return null;
    File file = new File(value.path);
    if (file.isFile() && file.length() > 0) return file;
    failed(serverKey(server), songId, "Downloaded file is missing.");
    return null;
  }

  synchronized void invalidate(Models.Server server, String songId, String message) {
    if (server == null) return;
    Existing value = existing(serverKey(server), songId);
    if (value != null && value.path != null && !value.path.isEmpty()) new File(value.path).delete();
    failed(serverKey(server), songId, message);
  }

  synchronized void removeSong(Models.Server server, String songId) {
    String key = serverKey(server);
    Existing value = existing(key, songId);
    if (value == null) return;
    if (value.album) {
      ContentValues values = new ContentValues();
      values.put("direct_save", 0);
      getWritableDatabase()
          .update("songs", values, "server_key=? AND song_id=?", new String[] {key, songId});
    } else delete(key, songId, value.path);
  }

  synchronized void removeAlbum(Models.Server server, String albumId) {
    String key = serverKey(server);
    for (Row row : rows(key, false)) {
      Models.Song song = parseSong(row.songJson);
      if (!albumId.equals(song.albumId) || !row.albumSave) continue;
      if (row.directSave) {
        ContentValues values = new ContentValues();
        values.put("album_save", 0);
        getWritableDatabase()
            .update("songs", values, "server_key=? AND song_id=?", new String[] {key, song.id});
      } else delete(key, song.id, row.path);
    }
  }

  private void delete(String key, String songId, String path) {
    getWritableDatabase().delete("songs", "server_key=? AND song_id=?", new String[] {key, songId});
    if (path != null && !path.isEmpty()) new File(path).delete();
  }

  synchronized void clear(Models.Server server) {
    String key = serverKey(server);
    for (Row row : rows(key, false))
      if (row.path != null && !row.path.isEmpty()) new File(row.path).delete();
    getWritableDatabase().delete("songs", "server_key=?", new String[] {key});
    deleteTree(new File(context.getFilesDir(), "offline/" + safe(key)));
  }

  private static void deleteTree(File file) {
    File[] children = file.listFiles();
    if (children != null) for (File child : children) deleteTree(child);
    file.delete();
  }

  synchronized List<Models.Song> songs(Models.Server server) {
    ArrayList<Models.Song> out = new ArrayList<>();
    for (Row row : rows(serverKey(server), true)) out.add(parseSong(row.songJson));
    out.sort(
        Comparator.comparing((Models.Song s) -> s.artist.toLowerCase(Locale.ROOT))
            .thenComparing(s -> s.album.toLowerCase(Locale.ROOT))
            .thenComparingInt(s -> s.track));
    return out;
  }

  synchronized List<Models.Album> albums(Models.Server server) {
    LinkedHashMap<String, Models.Album> out = new LinkedHashMap<>();
    for (Row row : rows(serverKey(server), true)) {
      Models.Song song = parseSong(row.songJson);
      Models.Album album = parseAlbum(row.albumJson);
      out.putIfAbsent(song.albumId.isEmpty() ? "song:" + song.id : song.albumId, album);
    }
    ArrayList<Models.Album> result = new ArrayList<>(out.values());
    result.sort(Comparator.comparing(a -> a.name.toLowerCase(Locale.ROOT)));
    return result;
  }

  synchronized Models.Album album(Models.Server server, String albumId) {
    Models.Album found = null;
    ArrayList<Models.Song> songs = new ArrayList<>();
    for (Row row : rows(serverKey(server), true)) {
      Models.Song song = parseSong(row.songJson);
      if (!albumId.equals(song.albumId)) continue;
      if (found == null) found = parseAlbum(row.albumJson);
      songs.add(song);
    }
    if (found == null) return null;
    songs.sort(Comparator.comparingInt(s -> s.track));
    found.songs = List.copyOf(songs);
    return found;
  }

  synchronized List<Models.Artist> artists(Models.Server server) {
    LinkedHashMap<String, ArtistCount> values = new LinkedHashMap<>();
    for (Models.Album album : albums(server)) {
      String id = album.artistId.isEmpty() ? "name:" + album.artist : album.artistId;
      ArtistCount count =
          values.computeIfAbsent(id, x -> new ArtistCount(album.artist, album.coverArt));
      count.albums++;
    }
    ArrayList<Models.Artist> out = new ArrayList<>();
    for (var entry : values.entrySet()) {
      JSONObject json = new JSONObject();
      try {
        json.put("id", entry.getKey());
        json.put("name", entry.getValue().name);
        json.put("coverArt", entry.getValue().cover);
        json.put("albumCount", entry.getValue().albums);
      } catch (Exception ignored) {
      }
      out.add(new Models.Artist(json));
    }
    out.sort(Comparator.comparing(a -> a.name.toLowerCase(Locale.ROOT)));
    return out;
  }

  synchronized Subsonic.ArtistResult artist(Models.Server server, String artistId) {
    ArrayList<Models.Album> albums = new ArrayList<>();
    for (Models.Album album : albums(server))
      if (artistId.equals(album.artistId) || ("name:" + album.artist).equals(artistId))
        albums.add(album);
    if (albums.isEmpty()) return null;
    JSONObject json = new JSONObject();
    try {
      json.put("id", artistId);
      json.put("name", albums.get(0).artist);
      json.put("coverArt", albums.get(0).coverArt);
      json.put("albumCount", albums.size());
    } catch (Exception ignored) {
    }
    return new Subsonic.ArtistResult(new Models.Artist(json), albums);
  }

  synchronized Subsonic.SearchResult search(Models.Server server, String query) {
    String q = query.toLowerCase(Locale.ROOT);
    ArrayList<Models.Artist> artists = new ArrayList<>();
    for (Models.Artist artist : artists(server))
      if (artist.name.toLowerCase(Locale.ROOT).contains(q)) artists.add(artist);
    ArrayList<Models.Album> albums = new ArrayList<>();
    for (Models.Album album : albums(server))
      if (album.name.toLowerCase(Locale.ROOT).contains(q)
          || album.artist.toLowerCase(Locale.ROOT).contains(q)) albums.add(album);
    ArrayList<Models.Song> songs = new ArrayList<>();
    for (Models.Song song : songs(server))
      if (song.title.toLowerCase(Locale.ROOT).contains(q)
          || song.artist.toLowerCase(Locale.ROOT).contains(q)
          || song.album.toLowerCase(Locale.ROOT).contains(q)) songs.add(song);
    ArrayList<Models.Album> genreAlbums = new ArrayList<>();
    ArrayList<Models.Song> genreSongs = new ArrayList<>();
    for (Models.Genre genre : GenreRules.matches(genres(server), query, 5)) {
      genreAlbums.addAll(albumsByGenre(server, genre.name));
      genreSongs.addAll(songsByGenre(server, genre.name));
    }
    return GenreRules.mergeSearch(
        new Subsonic.SearchResult(artists, albums, songs), genreAlbums, genreSongs);
  }

  synchronized List<Models.Genre> genres(Models.Server server) {
    LinkedHashMap<String, GenreCount> values = new LinkedHashMap<>();
    Set<String> countedAlbums = new java.util.HashSet<>();
    for (Row row : rows(serverKey(server), true)) {
      Models.Song song = parseSong(row.songJson);
      Models.Album album = parseAlbum(row.albumJson);
      String genre = GenreRules.effective(song.genre, album.genre);
      if (genre.isEmpty()) continue;
      String key = genre.toLowerCase(Locale.ROOT);
      GenreCount count = values.computeIfAbsent(key, ignored -> new GenreCount(genre));
      count.songs++;
      String albumKey = song.albumId.isEmpty() ? "song:" + song.id : song.albumId;
      if (countedAlbums.add(key + "\u0000" + albumKey)) count.albums++;
    }
    ArrayList<Models.Genre> out = new ArrayList<>();
    for (GenreCount value : values.values())
      out.add(new Models.Genre(value.name, value.songs, value.albums));
    return GenreRules.alphabetical(out);
  }

  synchronized List<Models.Album> albumsByGenre(Models.Server server, String genre) {
    LinkedHashMap<String, Models.Album> out = new LinkedHashMap<>();
    for (Row row : rows(serverKey(server), true)) {
      Models.Song song = parseSong(row.songJson);
      Models.Album album = parseAlbum(row.albumJson);
      if (GenreRules.same(GenreRules.effective(song.genre, album.genre), genre))
        out.putIfAbsent(song.albumId.isEmpty() ? "song:" + song.id : song.albumId, album);
    }
    ArrayList<Models.Album> result = new ArrayList<>(out.values());
    result.sort(Comparator.comparing(a -> a.name.toLowerCase(Locale.ROOT)));
    return result;
  }

  synchronized List<Models.Song> songsByGenre(Models.Server server, String genre) {
    LinkedHashMap<String, Models.Song> out = new LinkedHashMap<>();
    for (Row row : rows(serverKey(server), true)) {
      Models.Song song = parseSong(row.songJson);
      Models.Album album = parseAlbum(row.albumJson);
      if (GenreRules.same(GenreRules.effective(song.genre, album.genre), genre))
        out.putIfAbsent(song.id, song);
    }
    return new ArrayList<>(out.values());
  }

  synchronized int savedCount(Models.Server server) {
    try (Cursor c =
        getReadableDatabase()
            .rawQuery(
                "SELECT count(*) FROM songs WHERE server_key=? AND state=?",
                new String[] {serverKey(server), SAVED})) {
      return c.moveToFirst() ? c.getInt(0) : 0;
    }
  }

  synchronized int pendingCount(Models.Server server) {
    try (Cursor c =
        getReadableDatabase()
            .rawQuery(
                "SELECT count(*) FROM songs WHERE server_key=? AND state IN (?,?)",
                new String[] {serverKey(server), QUEUED, DOWNLOADING})) {
      return c.moveToFirst() ? c.getInt(0) : 0;
    }
  }

  synchronized int failedCount(Models.Server server) {
    try (Cursor c =
        getReadableDatabase()
            .rawQuery(
                "SELECT count(*) FROM songs WHERE server_key=? AND state=?",
                new String[] {serverKey(server), FAILED})) {
      return c.moveToFirst() ? c.getInt(0) : 0;
    }
  }

  synchronized long bytes(Models.Server server) {
    try (Cursor c =
        getReadableDatabase()
            .rawQuery(
                "SELECT coalesce(sum(bytes),0) FROM songs WHERE server_key=? AND state=?",
                new String[] {serverKey(server), SAVED})) {
      return c.moveToFirst() ? c.getLong(0) : 0;
    }
  }

  synchronized String albumState(Models.Server server, String albumId) {
    int total = 0, saved = 0, failed = 0, albumOwned = 0;
    for (Row row : rows(serverKey(server), false)) {
      Models.Song song = parseSong(row.songJson);
      if (!albumId.equals(song.albumId)) continue;
      total++;
      if (row.albumSave) albumOwned++;
      if (SAVED.equals(row.state)) saved++;
      if (FAILED.equals(row.state)) failed++;
    }
    if (total == 0) return "";
    if (saved == total && albumOwned == total) return SAVED;
    if (failed > 0) return FAILED;
    return saved > 0 ? "partial" : DOWNLOADING;
  }

  private Existing existing(String key, String songId) {
    try (Cursor c =
        getReadableDatabase()
            .query(
                "songs",
                new String[] {"path", "state", "bytes", "direct_save", "album_save"},
                "server_key=? AND song_id=?",
                new String[] {key, songId},
                null,
                null,
                null)) {
      return c.moveToFirst()
          ? new Existing(
              c.getString(0), c.getString(1), c.getLong(2), c.getInt(3) != 0, c.getInt(4) != 0)
          : null;
    }
  }

  private List<Row> rows(String key, boolean savedOnly) {
    ArrayList<Row> out = new ArrayList<>();
    String where = savedOnly ? "server_key=? AND state=?" : "server_key=?";
    String[] args = savedOnly ? new String[] {key, SAVED} : new String[] {key};
    try (Cursor c =
        getReadableDatabase()
            .query(
                "songs",
                new String[] {
                  "song_json", "album_json", "path", "state", "direct_save", "album_save"
                },
                where,
                args,
                null,
                null,
                "updated DESC")) {
      while (c.moveToNext())
        out.add(
            new Row(
                c.getString(0),
                c.getString(1),
                c.getString(2),
                c.getString(3),
                c.getInt(4) != 0,
                c.getInt(5) != 0));
    }
    return out;
  }

  private static Models.Song parseSong(String json) {
    try {
      return new Models.Song(new JSONObject(json));
    } catch (Exception e) {
      return new Models.Song("", "Unknown song");
    }
  }

  private static Models.Album parseAlbum(String json) {
    try {
      return new Models.Album(new JSONObject(json));
    } catch (Exception e) {
      return new Models.Album(new JSONObject());
    }
  }

  private static JSONObject albumFromSong(Models.Song song) {
    JSONObject value = new JSONObject();
    try {
      value.put("id", song.albumId);
      value.put("name", song.album);
      value.put("artist", song.artist);
      value.put("artistId", song.artistId);
      value.put("coverArt", song.coverArt);
      value.put("year", song.year);
      value.put("genre", song.genre);
    } catch (Exception ignored) {
    }
    return value;
  }

  private record Existing(String path, String state, long bytes, boolean direct, boolean album) {}

  private record Row(
      String songJson,
      String albumJson,
      String path,
      String state,
      boolean directSave,
      boolean albumSave) {}

  private static final class ArtistCount {
    final String name, cover;
    int albums;

    ArtistCount(String name, String cover) {
      this.name = name;
      this.cover = cover;
    }
  }

  private static final class GenreCount {
    final String name;
    int songs, albums;

    GenreCount(String name) {
      this.name = name;
    }
  }
}

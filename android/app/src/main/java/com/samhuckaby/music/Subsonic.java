package com.samhuckaby.music;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.json.JSONArray;

final class Subsonic {
  static final int ARTIST_SONG_PAGE = 250;
  private static final int MAX_JSON_BYTES = 4 * 1024 * 1024;
  private static final SecureRandom RANDOM = new SecureRandom();
  private final ExecutorService pool =
      new ThreadPoolExecutor(
          4,
          4,
          0,
          TimeUnit.MILLISECONDS,
          new ArrayBlockingQueue<>(32),
          new ThreadPoolExecutor.AbortPolicy());

  interface Success<T> {
    void accept(T value);
  }

  interface Failure {
    void accept(String message);
  }

  interface Parser<T> {
    T parse(JSONObject root) throws Exception;
  }

  interface NetworkListener {
    void reachable();

    void unreachable();
  }

  private volatile NetworkListener networkListener;

  void setNetworkListener(NetworkListener listener) {
    networkListener = listener;
  }

  static final class Call {
    private boolean cancelled, completed;
    private HttpURLConnection connection;
    private Runnable completion;

    synchronized void cancel() {
      cancelled = true;
      if (connection != null) connection.disconnect();
    }

    synchronized boolean cancelled() {
      return cancelled;
    }

    synchronized boolean connect(HttpURLConnection value) {
      if (cancelled) {
        value.disconnect();
        return false;
      }
      connection = value;
      return true;
    }

    synchronized void onComplete(Runnable value) {
      if (completed) value.run();
      else completion = value;
    }

    synchronized void complete() {
      connection = null;
      completed = true;
      if (completion != null) completion.run();
      completion = null;
    }
  }

  record ArtworkRequest(String key, Models.Server server, String coverId, int size) {
    String url() {
      return key.isEmpty()
          ? ""
          : Subsonic.url(server, "getCoverArt", Map.of("id", coverId, "size", size));
    }
  }

  static String md5(String value) {
    try {
      byte[] d = MessageDigest.getInstance("MD5").digest(value.getBytes(StandardCharsets.UTF_8));
      StringBuilder b = new StringBuilder(32);
      for (byte x : d) b.append(String.format(Locale.US, "%02x", x & 255));
      return b.toString();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  static String url(Models.Server s, String method, Map<String, ?> params) {
    byte[] bytes = new byte[8];
    RANDOM.nextBytes(bytes);
    StringBuilder salt = new StringBuilder();
    for (byte b : bytes) salt.append(String.format(Locale.US, "%02x", b & 255));
    return urlWithSalt(s, method, params, salt.toString());
  }

  static String urlWithSalt(Models.Server s, String method, Map<String, ?> params, String salt) {
    StringBuilder b =
        new StringBuilder(Format.normalizeUrl(s.url))
            .append("/rest/")
            .append(method)
            .append(".view?");
    append(b, "u", s.username);
    append(b, "t", md5(s.password + salt));
    append(b, "s", salt);
    append(b, "v", "1.16.1");
    append(b, "c", "music");
    append(b, "f", "json");
    for (Map.Entry<String, ?> e : params.entrySet()) {
      if (e.getValue() instanceof Iterable<?> values) {
        for (Object value : values) if (value != null) append(b, e.getKey(), String.valueOf(value));
      } else if (e.getValue() != null) append(b, e.getKey(), String.valueOf(e.getValue()));
    }
    return b.toString();
  }

  private static void append(StringBuilder b, String key, String value) {
    try {
      if (b.charAt(b.length() - 1) != '?') b.append('&');
      b.append(URLEncoder.encode(key, "UTF-8"))
          .append('=')
          .append(URLEncoder.encode(value, "UTF-8"));
    } catch (java.io.UnsupportedEncodingException impossible) {
      throw new AssertionError(impossible);
    }
  }

  String stream(Models.Server s, Models.Song song, PlaybackRules.Attempt attempt) {
    return stream(s, song, attempt, 0);
  }

  String stream(
      Models.Server s, Models.Song song, PlaybackRules.Attempt attempt, int offsetMs) {
    // An offset must be transcoded; an original/download stream may ignore timeOffset.
    if (offsetMs > 0 && attempt == PlaybackRules.Attempt.ORIGINAL_STREAM)
      attempt = PlaybackRules.Attempt.MP3_192_STREAM;
    Map<String, Object> p = new LinkedHashMap<>();
    p.put("id", song.id);
    if (offsetMs > 0) p.put("timeOffset", offsetMs / 1000);
    if (attempt == PlaybackRules.Attempt.ORIGINAL_STREAM) p.put("maxBitRate", s.maxBitRate);
    else {
      p.put(
          "maxBitRate",
          s.maxBitRate == null ? attempt.bitRate() : Math.min(s.maxBitRate, attempt.bitRate()));
      p.put("format", "mp3");
    }
    return url(s, "stream", p);
  }

  String audiobookStream(Models.Server s, Models.Song chapter) {
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("id", chapter.id);
    params.put("maxBitRate", s.maxBitRate);
    return url(s, "stream", params);
  }

  static String artworkKey(Models.Server s, String id, int size) {
    return s.id
        + "/"
        + md5(Format.normalizeUrl(s.url) + "\u0000" + s.username)
        + "/"
        + id
        + "/"
        + size;
  }

  ArtworkRequest artwork(Models.Server s, String id, int size) {
    return id == null || id.isEmpty()
        ? new ArtworkRequest("", s, "", size)
        : new ArtworkRequest(artworkKey(s, id, size), s, id, size);
  }

  Call request(
      Models.Server server,
      String method,
      Map<String, ?> params,
      Parser<?> parser,
      Success<Object> success,
      Failure failure) {
    Call call = new Call();
    try {
      pool.execute(
          () -> {
            HttpURLConnection c = null;
            boolean reached = false;
            try {
              if (call.cancelled()) return;
              c = (HttpURLConnection) new URL(url(server, method, params)).openConnection();
              if (!call.connect(c)) return;
              c.setConnectTimeout(10000);
              c.setReadTimeout(20000);
              c.setUseCaches(false);
              int code = c.getResponseCode();
              reached = true;
              NetworkListener listener = networkListener;
              if (listener != null) listener.reachable();
              if (code < 200 || code >= 300) throw new Exception("Server returned HTTP " + code);
              int declared = c.getContentLength();
              if (declared > MAX_JSON_BYTES) throw new Exception("Server response is too large.");
              ByteArrayOutputStream out =
                  new ByteArrayOutputStream(
                      Math.max(1024, Math.min(Math.max(0, declared), MAX_JSON_BYTES)));
              try (BufferedInputStream in = new BufferedInputStream(c.getInputStream())) {
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) != -1) {
                  if (call.cancelled()) return;
                  total += n;
                  if (total > MAX_JSON_BYTES) throw new Exception("Server response is too large.");
                  out.write(buf, 0, n);
                }
              }
              JSONObject root =
                  new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8))
                      .optJSONObject("subsonic-response");
              if (root == null) throw new Exception("The server returned an unexpected response.");
              if (!"ok".equals(root.optString("status"))) {
                JSONObject error = root.optJSONObject("error");
                throw new Exception(
                    error == null
                        ? "Subsonic request failed."
                        : error.optString("message", "Subsonic request failed."));
              }
              Object result = parser.parse(root);
              if (!call.cancelled()) success.accept(result);
            } catch (Exception e) {
                if (!call.cancelled() && !reached && e instanceof java.io.IOException) {
                NetworkListener listener = networkListener;
                if (listener != null) listener.unreachable();
              }
              if (!call.cancelled())
                failure.accept(
                    e.getMessage() == null ? "Could not reach this server." : e.getMessage());
            } finally {
              if (c != null) c.disconnect();
              call.complete();
            }
          });
    } catch (java.util.concurrent.RejectedExecutionException e) {
      failure.accept("Too many requests are pending. Try again.");
      call.complete();
    }
    return call;
  }

  Call ping(Models.Server s, Success<Object> ok, Failure bad) {
    return request(s, "ping", Map.of(), r -> r, ok, bad);
  }

  static List<Models.Artist> parseArtists(JSONObject r) {
    ArrayList<Models.Artist> all = new ArrayList<>();
    JSONObject artists = r.optJSONObject("artists");
    for (JSONObject index :
        Models.parseArray(artists == null ? null : artists.opt("index"), x -> x))
      all.addAll(Models.parseArray(index.opt("artist"), Models.Artist::new));
    return all;
  }

  Call artists(Models.Server s, Success<Object> ok, Failure bad) {
    return request(s, "getArtists", Map.of(), Subsonic::parseArtists, ok, bad);
  }

  static List<Models.Genre> parseGenres(JSONObject r) {
    JSONObject genres = r.optJSONObject("genres");
    return Models.parseArray(genres == null ? null : genres.opt("genre"), Models.Genre::new);
  }

  Call genres(Models.Server s, Success<Object> ok, Failure bad) {
    return request(s, "getGenres", Map.of(), Subsonic::parseGenres, ok, bad);
  }

  static List<Models.Playlist> parsePlaylists(JSONObject r) {
    JSONObject playlists = r.optJSONObject("playlists");
    return Models.parseArray(playlists == null ? null : playlists.opt("playlist"), Models.Playlist::new);
  }

  static Models.Playlist parsePlaylist(JSONObject r) throws Exception {
    JSONObject playlist = r.optJSONObject("playlist");
    if (playlist == null) throw new Exception("Playlist was not found.");
    if (!playlist.has("entry")) playlist.put("entry", new JSONArray());
    return new Models.Playlist(playlist);
  }

  Call playlists(Models.Server s, Success<Object> ok, Failure bad) {
    return request(s, "getPlaylists", Map.of(), Subsonic::parsePlaylists, ok, bad);
  }

  Call playlist(Models.Server s, String id, Success<Object> ok, Failure bad) {
    return request(s, "getPlaylist", Map.of("id", id), Subsonic::parsePlaylist, ok, bad);
  }

  Call createPlaylist(Models.Server s, String name, Success<Object> ok, Failure bad) {
    return request(s, "createPlaylist", Map.of("name", name), Subsonic::parsePlaylist, ok, bad);
  }

  Call updatePlaylist(
      Models.Server s, String id, String name, List<String> add, List<Integer> remove,
      Success<Object> ok, Failure bad) {
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("playlistId", id);
    if (name != null) params.put("name", name);
    if (!add.isEmpty()) params.put("songIdToAdd", add);
    if (!remove.isEmpty()) params.put("songIndexToRemove", remove);
    return request(s, "updatePlaylist", params, r -> r, ok, bad);
  }

  Call deletePlaylist(Models.Server s, String id, Success<Object> ok, Failure bad) {
    return request(s, "deletePlaylist", Map.of("id", id), r -> r, ok, bad);
  }

  Call searchSongs(Models.Server s, String query, Success<Object> ok, Failure bad) {
    return request(s, "search3", Map.of("query", query, "artistCount", 0, "albumCount", 0,
        "songCount", 50), r -> {
          JSONObject result = r.optJSONObject("searchResult3");
          return Models.parseArray(result == null ? null : result.opt("song"), Models.Song::new);
        }, ok, bad);
  }

  Call albums(Models.Server s, String type, int size, int offset, Success<Object> ok, Failure bad) {
    return request(
        s,
        "getAlbumList2",
        Map.of("type", type, "size", size, "offset", offset),
        Subsonic::parseAlbumList,
        ok,
        bad);
  }

  Call albumsByGenre(
      Models.Server s, String genre, int size, int offset, Success<Object> ok, Failure bad) {
    return request(
        s,
        "getAlbumList2",
        Map.of("type", "byGenre", "genre", genre, "size", size, "offset", offset),
        Subsonic::parseAlbumList,
        ok,
        bad);
  }

  Call songsByGenre(
      Models.Server s, String genre, int count, int offset, Success<Object> ok, Failure bad) {
    return request(
        s,
        "getSongsByGenre",
        Map.of("genre", genre, "count", count, "offset", offset),
        Subsonic::parseSongsByGenre,
        ok,
        bad);
  }

  static List<Models.Album> parseAlbumList(JSONObject r) {
    JSONObject albums = r.optJSONObject("albumList2");
    return Models.parseArray(albums == null ? null : albums.opt("album"), Models.Album::new);
  }

  static List<Models.Album> parseAudiobooks(JSONObject r) {
    JSONObject albums = r.optJSONObject("audiobooks");
    return Models.parseArray(albums == null ? null : albums.opt("album"), Models.Album::new);
  }

  Call audiobooks(
      Models.Server s,
      String type,
      int size,
      int offset,
      String genre,
      Success<Object> ok,
      Failure bad) {
    Map<String, Object> p = new LinkedHashMap<>();
    p.put("type", type);
    p.put("size", size);
    p.put("offset", offset);
    if (genre != null && !genre.isEmpty()) p.put("genre", genre);
    return request(s, "getAudiobooks", p, Subsonic::parseAudiobooks, ok, bad);
  }

  static List<Models.Artist> parseAudiobookAuthors(JSONObject r) {
    JSONObject authors = r.optJSONObject("audiobookAuthors");
    return Models.parseArray(authors == null ? null : authors.opt("author"), Models.Artist::new);
  }

  Call audiobookAuthors(Models.Server s, Success<Object> ok, Failure bad) {
    return request(s, "getAudiobookAuthors", Map.of(), Subsonic::parseAudiobookAuthors, ok, bad);
  }

  static ArtistResult parseAudiobookAuthor(JSONObject r) throws Exception {
    JSONObject x = r.optJSONObject("audiobookAuthor");
    if (x == null) throw new Exception("Audiobook author was not found.");
    return new ArtistResult(
        new Models.Artist(x), Models.parseArray(x.opt("album"), Models.Album::new));
  }

  Call audiobookAuthor(
      Models.Server s, String id, int size, int offset, Success<Object> ok, Failure bad) {
    return request(
        s,
        "getAudiobookAuthor",
        Map.of("id", id, "size", size, "offset", offset),
        Subsonic::parseAudiobookAuthor,
        ok,
        bad);
  }

  static List<Models.Genre> parseAudiobookGenres(JSONObject r) {
    JSONObject genres = r.optJSONObject("audiobookGenres");
    return Models.parseArray(genres == null ? null : genres.opt("genre"), Models.Genre::new);
  }

  Call audiobookGenres(Models.Server s, Success<Object> ok, Failure bad) {
    return request(s, "getAudiobookGenres", Map.of(), Subsonic::parseAudiobookGenres, ok, bad);
  }

  Call searchAudiobooks(
      Models.Server s, String query, int size, int offset, Success<Object> ok, Failure bad) {
    return request(
        s,
        "searchAudiobooks",
        Map.of("query", query, "size", size, "offset", offset),
        Subsonic::parseAudiobooks,
        ok,
        bad);
  }

  static Models.Album parseAudiobook(JSONObject r) throws Exception {
    JSONObject x = r.optJSONObject("audiobook");
    if (x == null) throw new Exception("Audiobook was not found.");
    Models.Album book = new Models.Album(x);
    book.songs = Models.parseArray(x.opt("song"), Models.Song::new);
    book.markers = Models.parseArray(x.opt("embeddedChapter"), Models.Bookmark::new);
    book.groups = Models.parseArray(x.opt("bookGroup"), Models.BookGroup::new);
    return book;
  }

  Call audiobook(Models.Server s, String id, Success<Object> ok, Failure bad) {
    return request(s, "getAudiobook", Map.of("id", id), Subsonic::parseAudiobook, ok, bad);
  }

  static Models.AudiobookProgress parseAudiobookProgress(JSONObject r) throws Exception {
    JSONObject x = r.optJSONObject("audiobookProgress");
    if (x == null) throw new Exception("Audiobook progress was not found.");
    return new Models.AudiobookProgress(x);
  }

  Call audiobookProgress(Models.Server s, String id, Success<Object> ok, Failure bad) {
    return request(
        s,
        "getAudiobookProgress",
        Map.of("id", id),
        Subsonic::parseAudiobookProgress,
        ok,
        bad);
  }

  Call saveAudiobookProgress(
      Models.Server s,
      String id,
      String trackId,
      long positionMs,
      boolean completed,
      Success<Object> ok,
      Failure bad) {
    return request(
        s,
        "saveAudiobookProgress",
        Map.of(
            "id", id,
            "trackId", trackId,
            "positionMs", Math.max(0, positionMs),
            "completed", completed),
        r -> r,
        ok,
        bad);
  }

  static List<Models.Song> parseSongsByGenre(JSONObject r) {
    JSONObject songs = r.optJSONObject("songsByGenre");
    return Models.parseArray(songs == null ? null : songs.opt("song"), Models.Song::new);
  }

  Call artist(Models.Server s, String id, Success<Object> ok, Failure bad) {
    return request(
        s,
        "getArtist",
        Map.of("id", id),
        r -> {
          JSONObject x = r.optJSONObject("artist");
          if (x == null) throw new Exception("Artist was not found.");
          Models.Artist a = new Models.Artist(x);
          List<Models.Album> albums = Models.parseArray(x.opt("album"), Models.Album::new);
          return new ArtistResult(a, albums);
        },
        ok,
        bad);
  }

  Call album(Models.Server s, String id, Success<Object> ok, Failure bad) {
    return request(
        s,
        "getAlbum",
        Map.of("id", id),
        r -> {
          JSONObject x = r.optJSONObject("album");
          if (x == null) throw new Exception("Album was not found.");
          Models.Album a = new Models.Album(x);
          a.songs = Models.parseArray(x.opt("song"), Models.Song::new);
          return a;
        },
        ok,
        bad);
  }

  Call search(
      Models.Server s, String query, int count, int offset, Success<Object> ok, Failure bad) {
    Map<String, Object> p = new LinkedHashMap<>();
    p.put("query", query);
    p.put("artistCount", offset == 0 ? count : 0);
    p.put("albumCount", offset == 0 ? count : 0);
    p.put("songCount", count);
    p.put("songOffset", offset);
    return request(
        s,
        "search3",
        p,
        r -> {
          JSONObject x = r.optJSONObject("searchResult3");
          return new SearchResult(
              Models.parseArray(x == null ? null : x.opt("artist"), Models.Artist::new),
              Models.parseArray(x == null ? null : x.opt("album"), Models.Album::new),
              Models.parseArray(x == null ? null : x.opt("song"), Models.Song::new));
        },
        ok,
        bad);
  }

  Call creditedSongs(
      Models.Server s, String query, int offset, Success<Object> ok, Failure bad) {
    return request(
        s,
        "search3",
        Map.of(
            "query", query,
            "artistCount", 0,
            "albumCount", 0,
            "songCount", ARTIST_SONG_PAGE,
            "songOffset", offset),
        r -> {
          JSONObject result = r.optJSONObject("searchResult3");
          if (result == null) throw new Exception("Song search was not found.");
          return Models.parseArray(result.opt("song"), Models.Song::new);
        },
        ok,
        bad);
  }

  void scrobble(Models.Server s, String id, boolean submission) {
    request(s, "scrobble", Map.of("id", id, "submission", submission), r -> r, x -> {}, x -> {});
  }

  void shutdown() {
    pool.shutdownNow();
  }

  record ArtistResult(Models.Artist artist, List<Models.Album> albums) {}

  record SearchResult(
      List<Models.Artist> artists, List<Models.Album> albums, List<Models.Song> songs) {}
}

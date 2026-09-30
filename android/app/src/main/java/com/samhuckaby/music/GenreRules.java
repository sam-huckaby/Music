package com.samhuckaby.music;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class GenreRules {
  private static final int[] COLORS = {
    0xFF9B4D52, 0xFF466A78, 0xFF80623C, 0xFF526A48,
    0xFF675582, 0xFF8B563B, 0xFF3F716A, 0xFF7A4F68
  };

  private GenreRules() {}

  static String initials(String name) {
    StringBuilder out = new StringBuilder();
    boolean word = true;
    for (int offset = 0; offset < name.length(); ) {
      int c = name.codePointAt(offset);
      if (Character.isLetterOrDigit(c)) {
        if (word) out.appendCodePoint(Character.toUpperCase(c));
        word = false;
      } else word = true;
      offset += Character.charCount(c);
    }
    return out.toString();
  }

  static int color(String name) {
    return COLORS[Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode(), COLORS.length)];
  }

  static List<Models.Genre> alphabetical(List<Models.Genre> genres) {
    ArrayList<Models.Genre> out = new ArrayList<>(genres);
    out.sort(Comparator.comparing(g -> g.name.toLowerCase(Locale.ROOT)));
    return out;
  }

  static List<Models.Genre> home(
      List<Models.Album> recent, List<Models.Genre> genres, int limit) {
    Map<String, Models.Genre> canonical = new HashMap<>();
    for (Models.Genre genre : genres)
      if (!genre.name.trim().isEmpty()) canonical.put(key(genre.name), genre);
    LinkedHashMap<String, Models.Genre> selected = new LinkedHashMap<>();
    for (Models.Album album : recent) {
      Models.Genre genre = canonical.get(key(album.genre));
      if (genre != null) selected.putIfAbsent(key(genre.name), genre);
      if (selected.size() == limit) return new ArrayList<>(selected.values());
    }
    for (Models.Genre genre : alphabetical(genres)) {
      if (!genre.name.trim().isEmpty()) selected.putIfAbsent(key(genre.name), genre);
      if (selected.size() == limit) break;
    }
    return new ArrayList<>(selected.values());
  }

  static List<Models.Genre> matches(List<Models.Genre> genres, String query, int limit) {
    String q = key(query);
    if (q.isEmpty()) return List.of();
    ArrayList<Models.Genre> out = new ArrayList<>();
    for (Models.Genre genre : genres)
      if (key(genre.name).contains(q)) out.add(genre);
    out.sort(
        Comparator.comparingInt((Models.Genre g) -> rank(key(g.name), q))
            .thenComparing(g -> g.name.toLowerCase(Locale.ROOT)));
    return out.subList(0, Math.min(limit, out.size()));
  }

  static Subsonic.SearchResult mergeSearch(
      Subsonic.SearchResult direct, List<Models.Album> albums, List<Models.Song> songs) {
    ArrayList<Models.Album> mergedAlbums = new ArrayList<>(direct.albums());
    Set<String> albumIds = new HashSet<>();
    for (Models.Album album : direct.albums()) albumIds.add(album.id);
    for (Models.Album album : albums) {
      if (!albumIds.add(album.id)) continue;
      mergedAlbums.add(album);
    }

    ArrayList<Models.Song> mergedSongs = new ArrayList<>(direct.songs());
    Set<String> songIds = new HashSet<>();
    for (Models.Song song : direct.songs()) songIds.add(song.id);
    for (Models.Song song : songs) {
      if (!songIds.add(song.id)) continue;
      mergedSongs.add(song);
    }
    return new Subsonic.SearchResult(direct.artists(), mergedAlbums, mergedSongs);
  }

  static String effective(String songGenre, String albumGenre) {
    return songGenre == null || songGenre.trim().isEmpty() ? clean(albumGenre) : clean(songGenre);
  }

  static boolean same(String first, String second) {
    return key(first).equals(key(second));
  }

  private static int rank(String value, String query) {
    return value.equals(query) ? 0 : value.startsWith(query) ? 1 : 2;
  }

  private static String key(String value) {
    return clean(value).toLowerCase(Locale.ROOT);
  }

  private static String clean(String value) {
    return value == null ? "" : value.trim();
  }
}

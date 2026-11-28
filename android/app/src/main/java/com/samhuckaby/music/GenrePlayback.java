package com.samhuckaby.music;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class GenrePlayback {
  private GenrePlayback() {}

  static List<Models.Song> tracks(List<Models.Album> source) {
    ArrayList<Models.Album> albums = new ArrayList<>(source);
    albums.sort(Comparator.comparing((Models.Album a) -> a.name, String.CASE_INSENSITIVE_ORDER)
        .thenComparing(a -> a.artist, String.CASE_INSENSITIVE_ORDER)
        .thenComparing(a -> a.id));
    ArrayList<Models.Song> result = new ArrayList<>();
    for (Models.Album album : albums) {
      ArrayList<Models.Song> songs = new ArrayList<>(album.songs);
      songs.sort(Comparator.comparingInt((Models.Song s) -> s.discNumber)
          .thenComparingInt(s -> s.track));
      result.addAll(songs);
    }
    return result;
  }
}

package com.samhuckaby.music;

import java.util.List;
import java.util.Locale;
import java.util.Set;

final class MusicArtistRules {
  private MusicArtistRules() {}

  static Models.Artist matchingAuthor(Models.Artist artist, List<Models.Artist> authors) {
    for (Models.Artist author : authors) if (author.id.equals(artist.id)) return author;
    String name = artist.name.trim().toLowerCase(Locale.ROOT);
    Models.Artist matched = null;
    for (Models.Artist author : authors) {
      if (!author.name.trim().toLowerCase(Locale.ROOT).equals(name)) continue;
      if (matched != null) return null;
      matched = author;
    }
    return matched;
  }

  static boolean hasMusicAlbum(List<Models.Album> albums, Set<String> audiobookIds) {
    for (Models.Album album : albums) if (!audiobookIds.contains(album.id)) return true;
    return false;
  }

  static boolean hasMusicCredit(List<Models.Song> songs, String artistId, Set<String> audiobookIds) {
    for (Models.Song song : songs) {
      boolean credited = song.artistId.equals(artistId);
      for (Models.Role role : song.roles) if (role.artistId().equals(artistId)) credited = true;
      if (credited && (song.albumId.isEmpty() || !audiobookIds.contains(song.albumId))) return true;
    }
    return false;
  }
}

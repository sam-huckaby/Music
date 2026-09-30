package com.samhuckaby.music;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

public final class GenreRulesTest {
  private static Models.Genre genre(String name) {
    return new Models.Genre(name, 1, 1);
  }

  private static Models.Album album(String id, String genre) throws Exception {
    return new Models.Album(
        new JSONObject().put("id", id).put("name", id).put("artist", "Artist").put("genre", genre));
  }

  private static Models.Song song(String id, String genre) throws Exception {
    return new Models.Song(new JSONObject().put("id", id).put("title", id).put("genre", genre));
  }

  @Test
  public void initialsUseFirstAlphanumericCharacterOfEveryWord() {
    assertEquals("2TS", GenreRules.initials("  2 Tone-Ska "));
    assertEquals("RB", GenreRules.initials("Rhythm & Blues"));
  }

  @Test
  public void colorIsDeterministicAndCaseInsensitive() {
    assertEquals(GenreRules.color("Ambient"), GenreRules.color("ambient"));
    assertNotEquals(0, GenreRules.color("Ambient"));
  }

  @Test
  public void homeUsesRecentGenreOrderThenUnusedAlphabetically() throws Exception {
    List<Models.Genre> result =
        GenreRules.home(
            List.of(album("1", "rock"), album("2", "Jazz"), album("3", "Rock")),
            List.of(genre("Soul"), genre("Rock"), genre("Ambient"), genre("Jazz")),
            4);
    assertEquals(List.of("Rock", "Jazz", "Ambient", "Soul"), result.stream().map(g -> g.name).toList());
  }

  @Test
  public void matchingRanksExactThenPrefixThenContainsAndCaps() {
    List<Models.Genre> result =
        GenreRules.matches(
            List.of(
                genre("Post Rock"),
                genre("Rockabilly"),
                genre("Rock"),
                genre("Hard Rock"),
                genre("Rock and Roll"),
                genre("Soft Rock")),
            "rock",
            5);
    assertEquals(
        List.of("Rock", "Rock and Roll", "Rockabilly", "Hard Rock", "Post Rock"),
        result.stream().map(g -> g.name).toList());
  }

  @Test
  public void searchMergeKeepsDirectFirstAndDeduplicatesGenreAdds() throws Exception {
    Models.Album directAlbum = album("a1", "Rock");
    Models.Song directSong = song("s1", "Rock");
    Subsonic.SearchResult merged =
        GenreRules.mergeSearch(
            new Subsonic.SearchResult(List.of(), List.of(directAlbum), List.of(directSong)),
            List.of(directAlbum, album("a2", "Rock"), album("a3", "Rock")),
            List.of(directSong, song("s2", "Rock"), song("s3", "Rock")));
    assertEquals(List.of("a1", "a2", "a3"), merged.albums().stream().map(a -> a.id).toList());
    assertEquals(List.of("s1", "s2", "s3"), merged.songs().stream().map(s -> s.id).toList());
  }

  @Test
  public void songGenreWinsAndAlbumGenreIsFallback() {
    assertEquals("Soul", GenreRules.effective(" Soul ", "Jazz"));
    assertEquals("Jazz", GenreRules.effective("", " Jazz "));
    assertEquals("", GenreRules.effective(null, null));
  }
}

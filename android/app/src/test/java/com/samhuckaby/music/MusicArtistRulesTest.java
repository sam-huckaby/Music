package com.samhuckaby.music;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import org.json.JSONObject;
import org.junit.Test;

public class MusicArtistRulesTest {
  private Models.Artist artist(String id, String name) throws Exception {
    return new Models.Artist(new JSONObject().put("id", id).put("name", name));
  }

  @Test
  public void matchesByIdBeforeNameAndDoesNotGuessWhenNamesAreAmbiguous() throws Exception {
    Models.Artist writer = artist("writer", "Alexandre Dumas");
    assertEquals("writer", MusicArtistRules.matchingAuthor(writer, List.of(artist("writer", "Other"))).id);
    assertEquals("author", MusicArtistRules.matchingAuthor(writer, List.of(artist("author", " Alexandre Dumas "))).id);
    assertNull(MusicArtistRules.matchingAuthor(writer,
        List.of(artist("one", "Alexandre Dumas"), artist("two", "Alexandre Dumas"))));
  }

  @Test
  public void excludesBookOnlyButPreservesAnAuthorWithMusicAlbumsOrCredits() throws Exception {
    Models.Album book = new Models.Album(new JSONObject().put("id", "book"));
    Models.Album music = new Models.Album(new JSONObject().put("id", "music"));
    assertFalse(MusicArtistRules.hasMusicAlbum(List.of(book), Set.of("book")));
    assertTrue(MusicArtistRules.hasMusicAlbum(List.of(book, music), Set.of("book")));
    Models.Song chapter = new Models.Song(new JSONObject()
        .put("id", "chapter").put("artistId", "author").put("albumId", "book"));
    Models.Song contribution = new Models.Song(new JSONObject()
        .put("id", "credit").put("albumId", "music")
        .put("contributors", new JSONObject().put("role", "composer")
            .put("artist", new JSONObject().put("id", "author"))));
    assertFalse(MusicArtistRules.hasMusicCredit(List.of(chapter), "author", Set.of("book")));
    assertTrue(MusicArtistRules.hasMusicCredit(List.of(chapter, contribution), "author", Set.of("book")));
  }
}

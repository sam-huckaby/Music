package com.samhuckaby.music;

import static org.junit.Assert.*;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;
import org.junit.Test;

public class PlaylistTest {
  @Test public void parsesListSingletonAndOrderedDuplicateEntries() throws Exception {
    JSONObject list = new JSONObject("{\"playlists\":{\"playlist\":{\"id\":\"p1\",\"name\":\"Night Music\",\"songCount\":2,\"readonly\":false}}}");
    assertEquals(1, Subsonic.parsePlaylists(list).size());
    assertFalse(Subsonic.parsePlaylists(list).get(0).readonly);
    Models.Playlist detail = Subsonic.parsePlaylist(new JSONObject("{\"playlist\":{\"id\":\"p1\",\"name\":\"Night Music\",\"songCount\":2,\"readonly\":false,\"entry\":[{\"id\":\"s\",\"title\":\"Song\"},{\"id\":\"s\",\"title\":\"Song\"}]}}"));
    assertTrue(detail.entriesCached);
    assertEquals(List.of("s", "s"), detail.songs.stream().map(song -> song.id).toList());
    assertEquals(2, new Models.Playlist(detail.json()).songs.size());
    assertTrue(Subsonic.parsePlaylist(new JSONObject("{\"playlist\":{\"id\":\"empty\",\"name\":\"Empty\"}}")).entriesCached);
  }

  @Test public void repeatsSongAndRemovalParametersInsteadOfJoiningThem() {
    Models.Server server = new Models.Server("1", "Home", "https://music.local", "listener", "secret", null);
    String url = Subsonic.urlWithSalt(server, "updatePlaylist", Map.of("playlistId", "p1", "songIdToAdd", List.of("s", "s"), "songIndexToRemove", List.of(0, 2)), "12345678");
    assertEquals(List.of("s", "s"), values(url, "songIdToAdd"));
    assertEquals(List.of("0", "2"), values(url, "songIndexToRemove"));
    assertEquals(List.of("p1"), values(url, "playlistId"));
  }

  @Test public void previewsNamesAndKeepsDownloadedOccurrencesInOrder() {
    assertEquals("LND", PlaylistRules.initials("Late Night Drive Home"));
    assertEquals("1234567890123456", PlaylistRules.preview("1234567890123456"));
    assertEquals("123456789012345…", PlaylistRules.preview("12345678901234567"));
    Models.Song a = new Models.Song("a", "A"), b = new Models.Song("b", "B");
    assertEquals(List.of("a", "a"), PlaylistRules.playableOffline(List.of(a, b, a), song -> song.id.equals("a"))
        .stream().map(song -> song.id).toList());
  }

  @Test public void removesOnlyOneDuplicateOccurrenceAndPreservesTheOther() throws Exception {
    Models.Playlist original = Subsonic.parsePlaylist(new JSONObject("{\"playlist\":{\"id\":\"mix\",\"name\":\"First\",\"entry\":[{\"id\":\"s\",\"title\":\"First copy\"},{\"id\":\"other\",\"title\":\"Other\"},{\"id\":\"s\",\"title\":\"Second copy\"}]}}"));
    Models.Playlist updated = PlaylistRules.appliedChange(original, "Renamed", null, 0);
    assertEquals("Renamed", updated.name);
    assertEquals(List.of("other", "s"), updated.songs.stream().map(song -> song.id).toList());
    assertEquals("Second copy", updated.songs.get(1).title);
    assertEquals(2, updated.songCount);
    Models.Playlist appended = PlaylistRules.appliedChange(updated, null, updated.songs.get(1), null);
    assertEquals(List.of("other", "s", "s"), appended.songs.stream().map(song -> song.id).toList());
  }

  private static List<String> values(String url, String key) {
    ArrayList<String> result = new ArrayList<>();
    for (String part : URI.create(url).getRawQuery().split("&")) {
      String[] pair = part.split("=", 2);
      if (URLDecoder.decode(pair[0], StandardCharsets.UTF_8).equals(key))
        result.add(URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
    }
    return result;
  }
}

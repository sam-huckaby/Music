package com.samhuckaby.music;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.json.JSONObject;
import org.junit.Test;

public class GenrePlaybackTest {
  private List<Models.Song> songs() {
    ArrayList<Models.Song> songs = new ArrayList<>();
    for (int i = 0; i < 650; i++) songs.add(new Models.Song("" + i, "Song " + i));
    return songs;
  }

  @Test public void fullGenreStartsUnshuffledAndPlaysPastVisibleQueueLimit() {
    QueueManager queue = new QueueManager(new Random(1));
    queue.toggleShuffle();
    List<Models.Song> source = songs();
    queue.replaceGenre(source);
    assertFalse(queue.shuffleEnabled());
    for (int i = 0; i < source.size(); i++) {
      assertEquals(source.get(i).id, queue.current().id);
      assertTrue(queue.songs().size() - queue.index() - 1 <= QueueManager.MAX_UPCOMING);
      if (i + 1 < source.size()) assertTrue(queue.next());
    }
    assertFalse(queue.next());
  }

  @Test public void shuffleRestoresAllRemainingTracksIncludingBacklog() {
    QueueManager queue = new QueueManager(new Random(1));
    List<Models.Song> source = songs();
    queue.replaceGenre(source);
    queue.toggleShuffle();
    queue.next();
    Models.Song current = queue.current();
    queue.toggleShuffle();
    assertSame(current, queue.current());
    for (Models.Song song : source.subList(1, source.size())) {
      if (song == current) continue;
      assertTrue(queue.next());
      assertEquals(song.id, queue.current().id);
    }
    assertFalse(queue.next());
  }

  @Test public void ordersAlbumsAndMultiDiscTracksAndPersistsDiscNumber() throws Exception {
    Models.Album zebra = new Models.Album(new JSONObject("{id:'z',name:'Zebra'}"));
    zebra.songs = List.of(new Models.Song("last", "Last"));
    Models.Album apple = new Models.Album(new JSONObject("{id:'a',name:'apple'}"));
    Models.Song disc2 = new Models.Song(new JSONObject("{id:'d2',discNumber:2,track:1}"));
    Models.Song track2 = new Models.Song(new JSONObject("{id:'t2',track:2}"));
    Models.Song track1 = new Models.Song(new JSONObject("{id:'t1',track:1}"));
    apple.songs = List.of(disc2, track2, track1);
    assertEquals(List.of("t1", "t2", "d2", "last"),
        GenrePlayback.tracks(List.of(zebra, apple)).stream().map(s -> s.id).toList());
    assertEquals(2, new Models.Song(disc2.json()).discNumber);
    assertSame(disc2, apple.songs.get(0));
  }

  @Test public void repeatsEntireGenreAndReplacementDiscardsBacklog() {
    QueueManager queue = new QueueManager();
    List<Models.Song> source = songs();
    queue.replaceGenre(source);
    for (Models.Song song : source) {
      assertEquals(song.id, queue.current().id);
      assertTrue(queue.next(true));
    }
    assertEquals("0", queue.current().id);
    queue.replace(source.subList(0, 2), 0);
    assertTrue(queue.next());
    assertFalse(queue.next());
  }
}

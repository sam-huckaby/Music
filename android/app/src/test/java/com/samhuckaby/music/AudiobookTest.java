package com.samhuckaby.music;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

public class AudiobookTest {
  @Test
  public void navigationGroupsEmbeddedMarkersAndKeepsOtherFiles() throws Exception {
    Models.Album book = new Models.Album(new JSONObject("{\"id\":\"collection\",\"name\":\"Collection\"}"));
    book.songs = List.of(new Models.Song("file1", "Part One"), new Models.Song("file2", "Part Two"));
    book.markers = List.of(
        new Models.Bookmark(new JSONObject("{\"id\":\"opening\",\"trackId\":\"file1\",\"title\":\"Opening\",\"startMs\":0,\"endMs\":1000}")),
        new Models.Bookmark(new JSONObject("{\"id\":\"chapter\",\"trackId\":\"file1\",\"title\":\"Chapter 1\",\"startMs\":1000,\"endMs\":2000}")));
    book.groups = List.of(new Models.BookGroup(new JSONObject("{\"id\":\"book\",\"trackId\":\"file1\",\"title\":\"Book One\",\"chapterIds\":[\"chapter\"]}")));
    List<Models.Bookmark> markers = book.navigation();
    assertEquals(3, markers.size());
    assertEquals("Book One", markers.get(1).bookTitle);
    assertEquals(1000, markers.get(1).startMs);
    assertEquals(1, markers.get(2).fileIndex);
  }

  @Test
  public void resumeFindsSavedChapterAndCompletedBooksRestart() {
    List<Models.Song> chapters =
        List.of(new Models.Song("one", "One"), new Models.Song("two", "Two"));
    assertEquals(
        1,
        MainActivity.audiobookResumeIndex(
            chapters, new Models.AudiobookProgress("book", "two", 1200, false)));
    assertEquals(
        0,
        MainActivity.audiobookResumeIndex(
            chapters, new Models.AudiobookProgress("book", "two", 1200, true)));
    assertEquals(
        0,
        MainActivity.audiobookResumeIndex(
            chapters, new Models.AudiobookProgress("book", "missing", 1200, false)));
  }
}

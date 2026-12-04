package com.samhuckaby.music;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

public class AudiobookTest {
  @Test
  public void sliderUsesChapterWindowAndTranslatesBothEndpoints() {
    Models.Bookmark marker = new Models.Bookmark("middle", "file", "Middle", 120000, 300000, 0, "");
    ChapterPosition progress = new ChapterPosition(marker, 150000, 600000);
    assertEquals(30000, progress.positionMs);
    assertEquals(180000, progress.durationMs);
    assertEquals(120000, progress.filePosition(0));
    assertEquals(210000, progress.filePosition(90000));
    assertEquals(300000, progress.filePosition(180000));
    assertEquals(300000, progress.filePosition(Integer.MAX_VALUE));
    assertEquals(120000, progress.filePosition(-10));
  }

  @Test
  public void chapterWindowHandlesFilesAndUnknownOrShortDurations() {
    Models.Bookmark marker = new Models.Bookmark("middle", "file", "Middle", 120000, 300000, 0, "");
    assertEquals(180000, new ChapterPosition(marker, 150000, 0).durationMs);
    assertEquals(120000, new ChapterPosition(marker, 150000, 240000).durationMs);
    assertEquals(0, new ChapterPosition(marker, 0, 600000).positionMs);
    assertEquals(180000, new ChapterPosition(marker, 400000, 600000).positionMs);
    Models.Bookmark file = new Models.Bookmark("file", "file", "File", 0, 0, 0, "");
    assertEquals(60000, new ChapterPosition(file, 10000, 60000).durationMs);
    assertEquals(10000, new ChapterPosition(file, 10000, 60000).positionMs);
    assertEquals(0, new ChapterPosition(null, 0, 0).durationMs);
  }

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

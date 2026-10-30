package com.samhuckaby.music;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class AudiobookTest {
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

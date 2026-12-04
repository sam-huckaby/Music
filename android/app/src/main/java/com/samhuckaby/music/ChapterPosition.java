package com.samhuckaby.music;

/** Converts file-relative playback positions into a chapter-relative UI window. */
final class ChapterPosition {
  final int startMs, durationMs, positionMs;

  ChapterPosition(Models.Bookmark chapter, int filePositionMs, int fileDurationMs) {
    startMs = Math.max(0, chapter == null ? 0 : chapter.startMs);
    int declaredEnd = chapter != null && chapter.endMs > startMs ? chapter.endMs : fileDurationMs;
    int endMs = fileDurationMs > 0 ? Math.min(declaredEnd, fileDurationMs) : declaredEnd;
    durationMs = Math.max(0, endMs - startMs);
    positionMs = Math.min(durationMs, Math.max(0, filePositionMs - startMs));
  }

  int filePosition(int chapterPositionMs) {
    return startMs + Math.min(durationMs, Math.max(0, chapterPositionMs));
  }
}

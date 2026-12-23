package com.samhuckaby.music;

/** Maps a server-offset stream's relative clock back onto the complete song. */
final class StreamPosition {
  private int offset;
  private boolean positioned;

  void reset() {
    offset = 0;
    positioned = false;
  }

  int startAt(int millis) {
    // Subsonic's timeOffset is expressed in whole seconds.
    offset = Math.max(0, millis) / 1000 * 1000;
    positioned = true;
    return offset;
  }

  int offset() {
    return offset;
  }

  boolean startsAt(int target) {
    return positioned && target == offset;
  }

  boolean requiresServerSeek(int target, int nativeDuration, boolean remote) {
    return remote && (nativeDuration <= 0 || target < offset);
  }

  int relative(int target) {
    return Math.max(0, target - offset);
  }

  int absolute(int nativePosition) {
    return (int) Math.min(Integer.MAX_VALUE, (long) offset + Math.max(0, nativePosition));
  }

  int duration(int nativeDuration, int catalogDuration) {
    if (positioned && catalogDuration > 0) return catalogDuration;
    return nativeDuration > 0 ? absolute(nativeDuration) : catalogDuration;
  }
}

package com.samhuckaby.music;

/** Keeps the latest user intent while preparation, asynchronous seeking, or retries are pending. */
final class PendingSeek {
  private int target = -1;
  private int inFlight = -1;

  void request(int millis, int duration) {
    target = Math.max(0, duration > 0 ? Math.min(millis, duration) : millis);
  }

  int target() {
    return target;
  }

  int begin(int duration) {
    if (target < 0 || inFlight >= 0) return -1;
    request(target, duration);
    inFlight = target;
    return inFlight;
  }

  void completed() {
    if (inFlight < 0) return;
    if (target == inFlight) target = -1;
    inFlight = -1;
  }

  void retry() {
    inFlight = -1;
  }

  void clear() {
    target = -1;
    inFlight = -1;
  }
}

package com.samhuckaby.music;

import static org.junit.Assert.*;
import org.junit.Test;

public class PendingSeekTest {
  @Test public void retainsEarlySeekUntilPreparedAndCompleted() {
    PendingSeek seek = new PendingSeek();
    seek.request(3600000, 7200000);
    assertEquals(3600000, seek.target());
    assertEquals(3600000, seek.begin(7200000));
    assertEquals(3600000, seek.target());
    seek.completed();
    assertEquals(-1, seek.target());
  }

  @Test public void latestRequestWinsWithoutOverlappingNativeSeeks() {
    PendingSeek seek = new PendingSeek();
    seek.request(3600000, 7200000);
    assertEquals(3600000, seek.begin(7200000));
    seek.request(1800000, 7200000);
    assertEquals(-1, seek.begin(7200000));
    seek.completed();
    assertEquals(1800000, seek.target());
    assertEquals(1800000, seek.begin(7200000));
    seek.completed();
    assertEquals(-1, seek.target());
  }

  @Test public void backwardSeekToZeroSurvivesRetry() {
    PendingSeek seek = new PendingSeek();
    seek.request(0, 7200000);
    assertEquals(0, seek.begin(7200000));
    seek.retry();
    assertEquals(0, seek.target());
    assertEquals(0, seek.begin(7200000));
  }

  @Test public void unknownDurationDoesNotDiscardEarlySeek() {
    PendingSeek seek = new PendingSeek();
    seek.request(3600000, 0);
    assertEquals(3600000, seek.target());
    assertEquals(1800000, seek.begin(1800000));
    seek.completed();
    assertEquals(-1, seek.target());
  }

  @Test public void newTrackClearsPendingAndInFlightSeek() {
    PendingSeek seek = new PendingSeek();
    seek.request(3600000, 7200000);
    seek.begin(7200000);
    seek.clear();
    seek.completed();
    assertEquals(-1, seek.target());
    assertEquals(-1, seek.begin(7200000));
    seek.request(1000, 7200000);
    assertEquals(1000, seek.begin(7200000));
  }

  @Test public void clampsRequestsAndIgnoresUnsolicitedCompletion() {
    PendingSeek seek = new PendingSeek();
    seek.request(-1000, 7200000);
    assertEquals(0, seek.target());
    seek.request(9000000, 7200000);
    seek.completed();
    assertEquals(7200000, seek.target());
    assertEquals(7200000, seek.begin(7200000));
  }
}

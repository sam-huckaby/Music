package com.samhuckaby.music;

import static org.junit.Assert.*;
import org.junit.Test;

public class StreamPositionTest {
  @Test public void durationlessRemoteStreamSeeksOnServerInsteadOfClampingToZero() {
    StreamPosition position = new StreamPosition();
    assertTrue(position.requiresServerSeek(2379471, 0, true));
    assertFalse(position.requiresServerSeek(2379471, 3600000, true));
    assertFalse(position.requiresServerSeek(2379471, 0, false));
    assertEquals(2379000, position.startAt(2379471));
    assertTrue(position.startsAt(2379000));
    assertEquals(2384000, position.absolute(5000));
    assertEquals(3600000, position.duration(0, 3600000));
    assertEquals(3600000, position.duration(1221000, 3600000));
  }

  @Test public void subsequentSeeksUseAbsoluteSongTimeAndSupportSeekingBackToZero() {
    StreamPosition position = new StreamPosition();
    position.startAt(1800000);
    assertTrue(position.requiresServerSeek(600000, 1800000, true));
    assertTrue(position.requiresServerSeek(0, 0, true));
    assertEquals(600000, position.relative(2400000));
    position.startAt(0);
    assertTrue(position.startsAt(0));
    assertEquals(5000, position.absolute(5000));
  }

  @Test public void changedPendingTargetDoesNotMatchOldServerStart() {
    StreamPosition position = new StreamPosition();
    position.startAt(600000);
    assertFalse(position.startsAt(1200000));
    assertFalse(position.startsAt(-1));
  }

  @Test public void newTrackClearsOffsetAndUsesItsNativeDuration() {
    StreamPosition position = new StreamPosition();
    position.startAt(1800000);
    position.reset();
    assertFalse(position.startsAt(0));
    assertEquals(0, position.offset());
    assertEquals(1234, position.absolute(1234));
    assertEquals(249966, position.duration(249966, 249000));
  }

  @Test public void unknownCatalogDurationUsesRemainingDurationPlusOffsetWithoutOverflow() {
    StreamPosition position = new StreamPosition();
    position.startAt(1800000);
    assertEquals(3600000, position.duration(1800000, 0));
    assertEquals(Integer.MAX_VALUE, position.absolute(Integer.MAX_VALUE));
  }
}

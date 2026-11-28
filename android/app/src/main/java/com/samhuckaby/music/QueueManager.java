package com.samhuckaby.music;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

final class QueueManager {
  static final int MAX_HISTORY = 20, MAX_UPCOMING = 200;

  private static final class Entry {
    final long occurrence;
    final Models.Song song;

    Entry(long occurrence, Models.Song song) {
      this.occurrence = occurrence;
      this.song = song;
    }
  }

  private final ArrayList<Entry> entries = new ArrayList<>();
  private final ArrayList<Entry> canonical = new ArrayList<>();
  private final Random random;
  private int index = -1;
  private long nextOccurrence, revision;
  private boolean shuffleEnabled;

  QueueManager() {
    this(new Random());
  }

  QueueManager(Random random) {
    this.random = random;
  }

  List<Models.Song> songs() {
    return entries.subList(0, Math.min(entries.size(), index + MAX_UPCOMING + 1))
        .stream().map(entry -> entry.song).toList();
  }

  int index() {
    return index;
  }

  long revision() {
    return revision;
  }

  Models.Song current() {
    return index >= 0 && index < entries.size() ? entries.get(index).song : null;
  }

  long currentOccurrence() {
    return index >= 0 && index < entries.size() ? entries.get(index).occurrence : -1;
  }

  Models.Song nextSong() {
    return index >= 0 && index + 1 < entries.size() ? entries.get(index + 1).song : null;
  }

  int upcoming() {
    return entries.size() - index - 1;
  }

  boolean shuffleEnabled() {
    return shuffleEnabled;
  }

  boolean replace(List<Models.Song> source, int selected) {
    return replace(source, selected, false);
  }

  boolean replaceGenre(List<Models.Song> source) {
    if (source.isEmpty()) return false;
    shuffleEnabled = false;
    return replace(source, 0, true);
  }

  private boolean replace(List<Models.Song> source, int selected, boolean fullGenre) {
    if (source.isEmpty()) return false;
    selected = Math.max(0, Math.min(selected, source.size() - 1));
    int start = Math.max(0, selected - MAX_HISTORY);
    int end = fullGenre ? source.size() : Math.min(source.size(), selected + MAX_UPCOMING + 1);
    entries.clear();
    canonical.clear();
    for (Models.Song song : source.subList(start, end)) {
      Entry entry = new Entry(nextOccurrence++, song);
      entries.add(entry);
      canonical.add(entry);
    }
    index = selected - start;
    if (shuffleEnabled) shuffleUpcoming();
    revision++;
    return true;
  }

  boolean append(Models.Song song) {
    if (upcoming() >= MAX_UPCOMING) return false;
    Entry entry = new Entry(nextOccurrence++, song);
    entries.add(entry);
    canonical.add(entry);
    if (index < 0) index = 0;
    revision++;
    return true;
  }

  boolean select(int target) {
    if (target < 0 || target >= entries.size()) return false;
    advance(target);
    return true;
  }

  boolean next() {
    return next(false);
  }

  boolean next(boolean repeat) {
    if (repeat) return repeatCurrent();
    if (index + 1 >= entries.size()) return false;
    advance(index + 1);
    return true;
  }

  boolean repeatCurrent() {
    if (index < 0 || index >= entries.size()) return false;
    Entry completed = entries.remove(index);
    entries.add(completed);
    revision++;
    return true;
  }

  boolean previous() {
    if (index <= 0) return false;
    index--;
    revision++;
    return true;
  }

  boolean remove(int at) {
    if (at <= index || at >= entries.size()) return false;
    Entry removed = entries.remove(at);
    canonical.remove(removed);
    revision++;
    return true;
  }

  boolean move(int at, int direction) {
    int target = at + direction;
    if (at <= index || at >= entries.size() || target <= index || target >= entries.size())
      return false;
    Entry item = entries.remove(at);
    entries.add(target, item);

    Entry neighbor = entries.get(at);
    canonical.remove(item);
    int neighborIndex = canonical.indexOf(neighbor);
    canonical.add(direction < 0 ? neighborIndex : neighborIndex + 1, item);
    revision++;
    return true;
  }

  void toggleShuffle() {
    shuffleEnabled = !shuffleEnabled;
    if (shuffleEnabled) shuffleUpcoming();
    else restoreUpcoming();
    revision++;
  }

  void clear() {
    if (!entries.isEmpty() || index != -1) {
      entries.clear();
      canonical.clear();
      index = -1;
      revision++;
    }
  }

  private void advance(int target) {
    int remove = Math.max(0, target - MAX_HISTORY);
    if (remove > 0) {
      for (Entry entry : new ArrayList<>(entries.subList(0, remove))) canonical.remove(entry);
      entries.subList(0, remove).clear();
      target -= remove;
    }
    index = target;
    revision++;
  }

  private void shuffleUpcoming() {
    int first = index + 1;
    ArrayList<Entry> original = new ArrayList<>(entries.subList(first, entries.size()));
    for (int i = entries.size() - index - 2; i > 0; i--) {
      int other = random.nextInt(i + 1);
      Entry entry = entries.get(first + i);
      entries.set(first + i, entries.get(first + other));
      entries.set(first + other, entry);
    }
    if (original.size() > 1 && original.equals(entries.subList(first, entries.size())))
      Collections.swap(entries, first, first + 1);
  }

  private void restoreUpcoming() {
    Set<Long> upcoming = new HashSet<>();
    for (int i = index + 1; i < entries.size(); i++) upcoming.add(entries.get(i).occurrence);
    int at = index + 1;
    for (Entry entry : canonical)
      if (upcoming.contains(entry.occurrence)) entries.set(at++, entry);
  }
}

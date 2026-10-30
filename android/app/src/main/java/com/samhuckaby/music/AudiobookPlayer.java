package com.samhuckaby.music;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.util.List;

final class AudiobookPlayer {
  interface Listener {
    void changed();

    void error(String message);
  }

  private final Context context;
  private final Subsonic api;
  private final Handler main = new Handler(Looper.getMainLooper());
  private final Runnable tick = this::tick;
  private Listener listener;
  private Models.Server server;
  private Models.Album book;
  private MediaPlayer media;
  private int chapterIndex = -1, token, tickCount;
  private boolean loading, completed;
  private float speed = 1f;

  AudiobookPlayer(Context context, Subsonic api, Listener listener) {
    this.context = context;
    this.api = api;
    this.listener = listener;
  }

  void play(Models.Server server, Models.Album book, int index, int positionMs) {
    if (book.songs.isEmpty()) return;
    save(false);
    this.server = server;
    this.book = book;
    open(Math.max(0, Math.min(index, book.songs.size() - 1)), Math.max(0, positionMs), true);
  }

  void select(int index) {
    if (book != null && index >= 0 && index < book.songs.size()) {
      save(false);
      open(index, 0, true);
    }
  }

  void toggle() {
    if (completed && book != null) {
      open(0, 0, true);
      return;
    }
    if (media == null) {
      if (book != null) open(Math.max(0, chapterIndex), 0, true);
      return;
    }
    if (loading) return;
    if (media.isPlaying()) {
      media.pause();
      save(false);
    } else media.start();
    notifyChanged();
  }

  void seekTo(int positionMs) {
    if (media == null || loading) return;
    media.seekTo(Math.max(0, Math.min(positionMs, duration())));
    save(false);
    notifyChanged();
  }

  void skipBy(int deltaMs) {
    seekTo(position() + deltaMs);
  }

  void previous() {
    if (position() > 5000) seekTo(0);
    else if (chapterIndex > 0) select(chapterIndex - 1);
  }

  void next() {
    if (book != null && chapterIndex + 1 < book.songs.size()) select(chapterIndex + 1);
  }

  void setSpeed(float value) {
    speed = value;
    applySpeed();
    notifyChanged();
  }

  private void open(int index, int positionMs, boolean autoplay) {
    releaseMedia();
    chapterIndex = index;
    completed = false;
    tickCount = 0;
    int currentToken = ++token;
    loading = true;
    notifyChanged();
    try {
      MediaPlayer next = new MediaPlayer();
      media = next;
      next.setDataSource(context, android.net.Uri.parse(api.audiobookStream(server, chapter())));
      next.setOnPreparedListener(
          value -> {
            if (currentToken != token || value != media) return;
            loading = false;
            if (positionMs > 0) value.seekTo(Math.min(positionMs, value.getDuration()));
            applySpeed();
            if (autoplay) value.start();
            save(false);
            scheduleTick();
            notifyChanged();
          });
      next.setOnCompletionListener(
          value -> {
            if (currentToken != token || value != media) return;
            if (book != null && chapterIndex + 1 < book.songs.size()) {
              save(false);
              open(chapterIndex + 1, 0, true);
            } else {
              completed = true;
              save(true);
              notifyChanged();
            }
          });
      next.setOnErrorListener(
          (value, what, extra) -> {
            if (currentToken != token || value != media) return true;
            releaseMedia();
            if (listener != null) listener.error("Could not play this audiobook chapter.");
            notifyChanged();
            return true;
          });
      next.prepareAsync();
    } catch (Exception e) {
      loading = false;
      releaseMedia();
      if (listener != null) listener.error("Could not play this audiobook chapter.");
    }
  }

  private void applySpeed() {
    if (media == null || loading || Build.VERSION.SDK_INT < 23) return;
    try {
      media.setPlaybackParams(media.getPlaybackParams().setSpeed(speed));
    } catch (IllegalStateException ignored) {
    }
  }

  private void tick() {
    if (media == null) return;
    if (++tickCount % 5 == 0) save(false);
    notifyChanged();
    scheduleTick();
  }

  private void scheduleTick() {
    main.removeCallbacks(tick);
    if (media != null) main.postDelayed(tick, 1000);
  }

  void save(boolean completed) {
    Models.Song current = chapter();
    if (server == null || book == null || current == null) return;
    api.saveAudiobookProgress(
        server, book.id, current.id, position(), completed, ignored -> {}, ignored -> {});
  }

  void activityStopping() {
    save(false);
  }

  void pause() {
    if (playing()) {
      media.pause();
      save(false);
      notifyChanged();
    }
  }

  void stop() {
    save(false);
    releaseMedia();
    book = null;
    chapterIndex = -1;
    completed = false;
    notifyChanged();
  }

  void release() {
    save(false);
    listener = null;
    releaseMedia();
    book = null;
  }

  private void releaseMedia() {
    main.removeCallbacks(tick);
    token++;
    if (media != null) {
      try {
        media.reset();
      } catch (Exception ignored) {
      }
      media.release();
      media = null;
    }
    loading = false;
  }

  Models.Album book() {
    return book;
  }

  Models.Song chapter() {
    List<Models.Song> chapters = book == null ? List.of() : book.songs;
    return chapterIndex < 0 || chapterIndex >= chapters.size() ? null : chapters.get(chapterIndex);
  }

  int chapterIndex() {
    return chapterIndex;
  }

  boolean loading() {
    return loading;
  }

  boolean playing() {
    try {
      return media != null && !loading && media.isPlaying();
    } catch (IllegalStateException ignored) {
      return false;
    }
  }

  int position() {
    try {
      return media == null || loading ? 0 : media.getCurrentPosition();
    } catch (IllegalStateException ignored) {
      return 0;
    }
  }

  int duration() {
    try {
      return media == null || loading ? 0 : media.getDuration();
    } catch (IllegalStateException ignored) {
      return 0;
    }
  }

  float speed() {
    return speed;
  }

  private void notifyChanged() {
    if (listener != null) listener.changed();
  }
}

package com.samhuckaby.music;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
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
  private ExoPlayer media;
  private int chapterIndex = -1, token, tickCount;
  private long pendingSeekMs = -1;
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

  int markerIndex() {
    if (book == null) return 0;
    List<Models.Bookmark> markers = book.navigation();
    int active = 0;
    for (int i = 0; i < markers.size(); i++) {
      Models.Bookmark marker = markers.get(i);
      if (marker.fileIndex == chapterIndex && position() >= marker.startMs) active = i;
    }
    return active;
  }

  void selectMarker(int index) {
    if (book == null) return;
    List<Models.Bookmark> markers = book.navigation();
    if (index < 0 || index >= markers.size()) return;
    Models.Bookmark marker = markers.get(index);
    if (media != null && !loading && chapterIndex == marker.fileIndex) {
      seekTo(marker.startMs);
      media.play();
    } else {
      save(false);
      open(marker.fileIndex, marker.startMs, true);
    }
  }

  void toggle() {
    if (completed && book != null) {
      if (book.groups.isEmpty()) open(0, 0, true);
      else {
        List<Models.Bookmark> markers = book.navigation();
        for (int i = 0; i < markers.size(); i++) {
          if (!markers.get(i).bookTitle.isEmpty()) {
            selectMarker(i);
            break;
          }
        }
      }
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
    } else media.play();
    notifyChanged();
  }

  void seekTo(int positionMs) {
    if (media == null || loading) return;
    pendingSeekMs = Math.max(0, Math.min((long) positionMs, duration()));
    media.seekTo(pendingSeekMs);
    notifyChanged();
  }

  void skipBy(int deltaMs) {
    seekTo((int) ((pendingSeekMs >= 0 ? pendingSeekMs : position()) + deltaMs));
  }

  void previous() {
    if (book == null) return;
    List<Models.Bookmark> markers = book.navigation();
    if (markers.isEmpty()) return;
    int i = markerIndex();
    if (position() > markers.get(i).startMs + 5000) selectMarker(i);
    else selectMarker(i - 1);
  }

  void next() {
    if (book != null) selectMarker(markerIndex() + 1);
  }

  void setSpeed(float value) {
    speed = value;
    if (media != null) media.setPlaybackParameters(new PlaybackParameters(speed));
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
      ExoPlayer next = new ExoPlayer.Builder(context).build();
      media = next;
      next.addListener(new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int state) {
          if (currentToken != token || next != media) return;
          if (state == Player.STATE_READY) {
            loading = false;
            pendingSeekMs = -1;
            save(false);
            scheduleTick();
            notifyChanged();
          } else if (state == Player.STATE_ENDED) {
            if (book != null && chapterIndex + 1 < book.songs.size()) {
              save(false);
              open(chapterIndex + 1, 0, true);
            } else {
              completed = true;
              save(true);
              notifyChanged();
            }
          }
        }

        @Override
        public void onPositionDiscontinuity(
            Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
          if (currentToken != token || next != media || reason != Player.DISCONTINUITY_REASON_SEEK) return;
          pendingSeekMs = -1;
          if (next.getPlaybackState() == Player.STATE_READY) save(false);
          notifyChanged();
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
          if (currentToken == token && next == media) notifyChanged();
        }

        @Override
        public void onPlayerError(PlaybackException error) {
          if (currentToken != token || next != media) return;
          releaseMedia();
          if (listener != null) listener.error("Could not play this audiobook chapter.");
          notifyChanged();
        }
      });
      next.setPlaybackParameters(new PlaybackParameters(speed));
      next.setMediaItem(MediaItem.fromUri(api.audiobookStream(server, chapter())), positionMs);
      next.setPlayWhenReady(autoplay);
      next.prepare();
    } catch (Exception e) {
      releaseMedia();
      if (listener != null) listener.error("Could not play this audiobook chapter.");
      notifyChanged();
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
    if (server == null || book == null || current == null || pendingSeekMs >= 0 && !completed) return;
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
    save(completed);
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
    pendingSeekMs = -1;
    ExoPlayer old = media;
    media = null;
    if (old != null) old.release();
    loading = false;
  }

  Models.Album book() {
    return book;
  }

  boolean hasBook(Models.Server currentServer, String bookId) {
    return book != null && server != null && currentServer != null
        && book.id.equals(bookId) && server.id.equals(currentServer.id);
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
    return media != null && media.isPlaying();
  }

  int position() {
    return media == null || loading ? 0 : (int) Math.min(Integer.MAX_VALUE, Math.max(0, media.getCurrentPosition()));
  }

  int duration() {
    if (media == null || loading) return 0;
    long value = media.getDuration();
    return value > 0 ? (int) Math.min(value, Integer.MAX_VALUE) : 0;
  }

  float speed() {
    return speed;
  }

  private void notifyChanged() {
    if (listener != null) listener.changed();
  }
}

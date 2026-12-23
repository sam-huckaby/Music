package com.samhuckaby.music;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

final class MusicPlayer implements AudioManager.OnAudioFocusChangeListener {
  private static final String TAG = "MusicPlayer";

  interface Listener {
    void changed();

    void progress();

    void error(String message);

    void ended();
  }

  private enum State {
    IDLE,
    PREPARING,
    PAUSED,
    PLAYING,
    RELEASED
  }

  private final Context context;
  private final Subsonic api;
  private final QueueManager queue;
  private final OfflineStore offline;
  private final AudioManager audio;
  private final PowerManager.WakeLock preparationWakeLock;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Listener listener;
  private final PlaybackRules.Profile profile;
  private final MemoryPrefetch prefetch = new MemoryPrefetch();
  private final PendingSeek pendingSeek = new PendingSeek();
  private final StreamPosition streamPosition = new StreamPosition();
  private MediaPlayer media;
  private AudioFocusRequest focus;
  private Models.Server server;
  private Models.Song activeSong;
  private PlaybackRules.Attempts attempts;
  private MemoryPrefetch.Source activeSource, pendingSource;
  private java.io.File localFile;
  private State state = State.IDLE;
  private boolean submitted, localAttempt, repeatEnabled;
  private boolean playWhenPrepared = true;
  private int generation,
      lastPosition,
      lastDuration,
      resumePosition,
      attemptStartPosition,
      retryRound;

  MusicPlayer(
      Context context, Subsonic api, QueueManager queue, OfflineStore offline, Listener listener) {
    this.context = context;
    this.api = api;
    this.queue = queue;
    this.offline = offline;
    this.listener = listener;
    audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
    preparationWakeLock =
        power.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, context.getPackageName() + ":playback-preparation");
    preparationWakeLock.setReferenceCounted(false);
    profile =
        PlaybackRules.profile(Build.MANUFACTURER, Build.MODEL, Build.DEVICE, Build.VERSION.SDK_INT);
  }

  void setServer(Models.Server value) {
    if (server == null || value == null || !server.id.equals(value.id)) {
      reset();
      queue.clear();
    }
    server = value;
  }

  void playList(java.util.List<Models.Song> songs, int index) {
    if (queue.replace(songs, index)) load();
  }

  void playGenre(java.util.List<Models.Song> songs) {
    if (queue.replaceGenre(songs)) load();
  }

  void append(Models.Song song) {
    boolean empty = queue.current() == null;
    if (queue.append(song) && empty) load();
    else {
      refreshPrefetch();
      listener.changed();
    }
  }

  void queueChanged() {
    refreshPrefetch();
    listener.changed();
  }

  void select(int index) {
    if (queue.select(index)) load();
  }

  void next() {
    if (queue.next(repeatEnabled)) load();
    else {
      stop();
      listener.ended();
    }
  }

  void previous() {
    if (canReadMedia() && position() > 5000) {
      seek(0);
      listener.changed();
      return;
    }
    if (queue.previous()) load();
  }

  void toggle() {
    switch (state) {
      case PLAYING -> pauseSafely();
      case PAUSED -> startSafely(generation, media);
      case IDLE -> {
        if (queue.current() != null) load();
      }
      default -> {
        return;
      }
    }
    listener.changed();
  }

  void seek(int millis) {
    if (activeSong == null || state == State.IDLE || state == State.RELEASED) return;
    pendingSeek.request(millis, duration());
    resumePosition = pendingSeek.target();
    if (canReadMedia() && media != null) applyPendingSeek(media, generation);
    listener.progress();
  }

  private void applyPendingSeek(MediaPlayer value, int expected) {
    int target = pendingSeek.begin(duration());
    if (target < 0) return;
    try {
      int nativeDuration = value.getDuration();
      if (streamPosition.requiresServerSeek(
          target, nativeDuration, !localAttempt && activeSource == null)) {
        Log.i(TAG, "Seeking stream on server positionMs=" + target + " nativeDuration=" + nativeDuration);
        handler.removeCallbacksAndMessages(null);
        invalidateMedia();
        closePendingSource();
        resumePosition = streamPosition.startAt(target);
        pendingSeek.request(resumePosition, duration());
        beginAttempt(++generation);
        return;
      }
      value.seekTo(streamPosition.relative(target), MediaPlayer.SEEK_CLOSEST);
    } catch (IllegalStateException e) {
      fail(value, expected, "seek", 0, 0, e);
    }
  }

  int position() {
    if (pendingSeek.target() >= 0) return pendingSeek.target();
    if (!canReadMedia() || media == null) return 0;
    try {
      return streamPosition.absolute(media.getCurrentPosition());
    } catch (IllegalStateException e) {
      return 0;
    }
  }

  int duration() {
    int fallbackDuration = queue.current() == null ? 0 : queue.current().duration * 1000;
    if (!canReadMedia() || media == null) return fallbackDuration;
    try {
      int value = media.getDuration();
      return streamPosition.duration(value, fallbackDuration);
    } catch (IllegalStateException e) {
      return fallbackDuration;
    }
  }

  boolean playing() {
    return state == State.PLAYING;
  }

  boolean loading() {
    return state == State.PREPARING;
  }

  boolean repeatEnabled() {
    return repeatEnabled;
  }

  void toggleRepeat() {
    repeatEnabled = !repeatEnabled;
    listener.changed();
  }

  boolean shuffleEnabled() {
    return queue.shuffleEnabled();
  }

  void toggleShuffle() {
    queue.toggleShuffle();
    refreshPrefetch();
    listener.changed();
  }

  private void load() {
    if (server == null || queue.current() == null || state == State.RELEASED) return;
    handler.removeCallbacksAndMessages(null);
    invalidateMedia();
    closePendingSource();
    abandonFocus();
    int expected = ++generation;
    activeSong = queue.current();
    attempts = new PlaybackRules.Attempts(profile);
    localFile = offline.savedFile(server, activeSong.id);
    localAttempt = localFile != null;
    pendingSource =
        localAttempt ? null : prefetch.take(prefetchKey(activeSong, attempts.current()));
    submitted = false;
    lastPosition = 0;
    lastDuration = 0;
    resumePosition = 0;
    pendingSeek.clear();
    streamPosition.reset();
    playWhenPrepared = true;
    retryRound = 0;
    if (!localAttempt && !NetworkMonitor.connected(context)) {
      state = State.IDLE;
      listener.error("This track is not saved for offline listening.");
      listener.changed();
      return;
    }
    if (!localAttempt) api.scrobble(server, activeSong.id, false);
    beginAttempt(expected);
  }

  private void beginAttempt(int expected) {
    if (expected != generation || activeSong == null || attempts == null || state == State.RELEASED)
      return;
    holdPreparationWakeLock(120000);
    pendingSeek.retry();
    lastPosition = 0;
    lastDuration = 0;
    state = State.PREPARING;
    listener.error("");
    listener.changed();
    MediaPlayer candidate = new MediaPlayer();
    media = candidate;
    try {
      candidate.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK);
      candidate.setAudioAttributes(
          new AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
              .build());
      candidate.setOnPreparedListener(
          value -> {
            if (!current(value, expected)) {
              releaseDetached(value);
              return;
            }
            state = State.PAUSED;
            if (pendingSeek.target() < 0 && resumePosition > 0)
              pendingSeek.request(resumePosition, duration());
            // The server already performed this seek. Seeking the new duration-less
            // MediaPlayer again would clamp back to the start (or reopen forever).
            if (streamPosition.startsAt(pendingSeek.target())) {
              pendingSeek.clear();
              lastPosition = streamPosition.offset();
              resumePosition = 0;
            } else applyPendingSeek(value, expected);
            if (!current(value, expected)) return;
            if (playWhenPrepared) startSafely(expected, value);
            else releasePreparationWakeLock();
            listener.changed();
          });
      candidate.setOnSeekCompleteListener(
          value -> {
            if (!current(value, expected)) return;
            pendingSeek.completed();
            if (pendingSeek.target() >= 0) applyPendingSeek(value, expected);
            else {
              lastPosition = position();
              resumePosition = 0;
            }
            listener.progress();
          });
      candidate.setOnCompletionListener(value -> complete(value, expected));
      candidate.setOnErrorListener(
          (value, what, extra) -> {
            fail(value, expected, "onError", what, extra, null);
            return true;
          });
      if (localAttempt && localFile != null) candidate.setDataSource(localFile.getAbsolutePath());
      else if (pendingSource != null) {
        activeSource = pendingSource;
        pendingSource = null;
        candidate.setDataSource(activeSource);
      } else
        candidate.setDataSource(
            api.stream(server, activeSong, attempts.current(), streamPosition.offset()));
      candidate.prepareAsync();
    } catch (Exception e) {
      fail(candidate, expected, "source/prepare", 0, 0, e);
    }
  }

  private boolean current(MediaPlayer value, int expected) {
    return expected == generation && value == media && state != State.RELEASED;
  }

  private boolean canReadMedia() {
    return state == State.PAUSED || state == State.PLAYING;
  }

  private void startSafely(int expected, MediaPlayer value) {
    if (!current(value, expected) || state != State.PAUSED) return;
    if (!requestFocus()) return;
    try {
      value.start();
      if (!current(value, expected)) return;
      releasePreparationWakeLock();
      state = State.PLAYING;
      playWhenPrepared = true;
      attemptStartPosition = Math.max(0, resumePosition);
      refreshPrefetch();
      scheduleTick(expected, value);
    } catch (Exception e) {
      fail(value, expected, "start", 0, 0, e);
    }
  }

  private void pauseSafely() {
    if (state != State.PLAYING || media == null) return;
    try {
      media.pause();
      state = State.PAUSED;
      playWhenPrepared = false;
    } catch (IllegalStateException e) {
      fail(media, generation, "pause", 0, 0, e);
    } finally {
      abandonFocus();
    }
  }

  private void scheduleTick(int expected, MediaPlayer expectedMedia) {
    handler.removeCallbacksAndMessages(null);
    handler.postDelayed(() -> tick(expected, expectedMedia), 500);
  }

  private void tick(int expected, MediaPlayer expectedMedia) {
    if (!current(expectedMedia, expected) || state != State.PLAYING) return;
    int duration = duration(), position = position();
    lastDuration = duration;
    lastPosition = position;
    if (position - attemptStartPosition >= 30000) retryRound = 0;
    if (pendingSeek.target() < 0
        && resumePosition > 0
        && position >= Math.max(0, resumePosition - 1000)) resumePosition = 0;
    if (pendingSeek.target() < 0
        && !submitted
        && position >= PlaybackRules.scrobbleThresholdMs(duration)) {
      submitted = true;
      if (server != null && activeSong != null) api.scrobble(server, activeSong.id, true);
    }
    listener.progress();
    if (current(expectedMedia, expected) && state == State.PLAYING)
      handler.postDelayed(() -> tick(expected, expectedMedia), 500);
  }

  private boolean requestFocus() {
    if (focus == null)
      focus =
          new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
              .setAudioAttributes(
                  new AudioAttributes.Builder()
                      .setUsage(AudioAttributes.USAGE_MEDIA)
                      .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                      .build())
              .setOnAudioFocusChangeListener(this)
              .build();
    return audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
  }

  public void onAudioFocusChange(int change) {
    if (change == AudioManager.AUDIOFOCUS_LOSS
        || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
      playWhenPrepared = false;
      pauseSafely();
      listener.changed();
    }
  }

  void stop() {
    reset();
  }

  void release() {
    reset();
    prefetch.shutdown();
    state = State.RELEASED;
  }

  private void reset() {
    generation++;
    handler.removeCallbacksAndMessages(null);
    prefetch.cancel();
    invalidateMedia();
    closePendingSource();
    abandonFocus();
    releasePreparationWakeLock();
    state = State.IDLE;
    activeSong = null;
    attempts = null;
    submitted = false;
    lastPosition = 0;
    lastDuration = 0;
    resumePosition = 0;
    pendingSeek.clear();
    streamPosition.reset();
    playWhenPrepared = true;
    retryRound = 0;
  }

  private void complete(MediaPlayer value, int expected) {
    if (!current(value, expected)) return;
    handler.removeCallbacksAndMessages(null);
    releaseCurrent(value);
    abandonFocus();
    releasePreparationWakeLock();
    state = State.IDLE;
    resumePosition = 0;
    pendingSeek.clear();
    if (queue.next(repeatEnabled)) load();
    else {
      listener.error("");
      listener.ended();
    }
  }

  private void fail(
      MediaPlayer value, int expected, String stage, int what, int extra, Exception exception) {
    if (expected != generation) {
      if (value != null) releaseDetached(value);
      return;
    }
    if (value != null && !current(value, expected)) {
      releaseDetached(value);
      return;
    }
    int failedAt = lastPosition;
    if (value != null)
      try {
        failedAt = Math.max(failedAt, streamPosition.absolute(value.getCurrentPosition()));
      } catch (Exception ignored) {
      }
    // A pending backward seek (including zero) must win over the old playback position.
    resumePosition =
        pendingSeek.target() >= 0 ? pendingSeek.target() : Math.max(resumePosition, failedAt);
    logFailure(stage, what, extra, exception);
    if (value != null) releaseCurrent(value);
    else invalidateMedia();
    abandonFocus();
    state = State.PREPARING;
    if (localAttempt) {
      localAttempt = false;
      offline.invalidate(server, activeSong.id, "Downloaded file could not be played.");
      if (NetworkMonitor.connected(context)) {
        beginAttempt(expected);
        return;
      }
    }
    if (!NetworkMonitor.connected(context)) {
      state = State.IDLE;
      releasePreparationWakeLock();
      listener.error("This track is not available offline.");
      listener.changed();
      return;
    }
    if (attempts != null && attempts.retryAfterFailure()) {
      beginAttempt(expected);
      return;
    }
    attempts = new PlaybackRules.Attempts(profile);
    int delay = PlaybackRules.retryDelayMs(++retryRound);
    holdPreparationWakeLock(delay + 120000L);
    listener.error("Retrying " + (activeSong == null ? "track" : activeSong.title) + "...");
    listener.changed();
    handler.postDelayed(() -> beginAttempt(expected), delay);
  }

  private void logFailure(String stage, int what, int extra, Exception exception) {
    Models.Song song = activeSong;
    String attempt =
        attempts == null ? "unknown" : attempts.current().name().toLowerCase(java.util.Locale.US);
    String exceptionClass = exception == null ? "none" : exception.getClass().getSimpleName();
    Log.w(
        TAG,
        "Playback failure songId="
            + logValue(song == null ? "" : song.id)
            + " title="
            + logValue(song == null ? "" : song.title)
            + " suffix="
            + logValue(song == null ? "" : song.suffix)
            + " contentType="
            + logValue(song == null ? "" : song.contentType)
            + " bitRate="
            + (song == null ? 0 : song.bitRate)
            + " attempt="
            + attempt
            + " stage="
            + stage
            + " position="
            + resumePosition
            + " what="
            + what
            + " extra="
            + extra
            + " exception="
            + exceptionClass);
  }

  private String logValue(String value) {
    if (value == null) return "";
    String sanitized = value.replaceAll("[\\p{Cntrl}]", " ");
    return sanitized.substring(0, Math.min(sanitized.length(), 160));
  }

  private void refreshPrefetch() {
    if (server == null || state == State.RELEASED) {
      prefetch.cancel();
      return;
    }
    Models.Song next = queue.nextSong();
    if (next == null) {
      prefetch.cancel();
      return;
    }
    PlaybackRules.Attempt attempt = new PlaybackRules.Attempts(profile).current();
    int activeBytes = activeSource == null ? 0 : activeSource.length();
    prefetch.start(
        prefetchKey(next, attempt),
        api.stream(server, next, attempt),
        MemoryPrefetch.MAX_BYTES - activeBytes);
  }

  private String prefetchKey(Models.Song song, PlaybackRules.Attempt attempt) {
    return server.id + "\u0000" + song.id + "\u0000" + attempt.name();
  }

  private void abandonFocus() {
    if (focus != null) {
      audio.abandonAudioFocusRequest(focus);
      focus = null;
    }
  }

  private void invalidateMedia() {
    MediaPlayer value = media;
    media = null;
    if (value != null) releaseDetached(value);
    closeActiveSource();
  }

  private void releaseCurrent(MediaPlayer value) {
    if (media == value) {
      media = null;
      releaseDetached(value);
      closeActiveSource();
    } else releaseDetached(value);
  }

  private void closeActiveSource() {
    if (activeSource != null) {
      activeSource.close();
      activeSource = null;
    }
  }

  private void closePendingSource() {
    if (pendingSource != null) {
      pendingSource.close();
      pendingSource = null;
    }
  }

  private void holdPreparationWakeLock(long timeout) {
    releasePreparationWakeLock();
    preparationWakeLock.acquire(timeout);
  }

  private void releasePreparationWakeLock() {
    if (preparationWakeLock.isHeld()) preparationWakeLock.release();
  }

  private void releaseDetached(MediaPlayer value) {
    try {
      value.setOnPreparedListener(null);
      value.setOnErrorListener(null);
      value.setOnCompletionListener(null);
      value.setOnSeekCompleteListener(null);
      value.release();
    } catch (Exception ignored) {
    }
  }
}

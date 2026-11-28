package com.samhuckaby.music;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import java.util.ArrayList;
import java.util.List;

public final class PlaybackService extends Service implements MusicPlayer.Listener {
  private static final String CHANNEL = "music_playback";
  private static final int NOTIFICATION_ID = 41;
  private static final String ACTION_PLAY = "com.samhuckaby.music.PLAY";
  private static final String ACTION_PAUSE = "com.samhuckaby.music.PAUSE";
  private static final String ACTION_PREVIOUS = "com.samhuckaby.music.PREVIOUS";
  private static final String ACTION_NEXT = "com.samhuckaby.music.NEXT";
  private static final String ACTION_STOP = "com.samhuckaby.music.STOP";
  private static final String ACTION_START = "com.samhuckaby.music.START";
  private static final String EXTRA_GENERATION = "generation";

  interface Client {
    void changed();

    void progress();

    void error(String message);
  }

  final class LocalBinder extends Binder {
    PlaybackService service() {
      return PlaybackService.this;
    }
  }

  private final LocalBinder binder = new LocalBinder();
  private final ArrayList<Client> clients = new ArrayList<>();
  private QueueManager queue;
  private Subsonic api;
  private MusicPlayer player;
  private OfflineStore offline;
  private MediaSession session;
  private boolean foreground;
  private int foregroundGeneration;
  private String error = "";

  @Override
  public void onCreate() {
    super.onCreate();
    queue = new QueueManager();
    api = new Subsonic();
    offline = new OfflineStore(this);
    player = new MusicPlayer(getApplicationContext(), api, queue, offline, this);
    player.setServer(new ServerStore(this).active());
    createChannel();
    session = new MediaSession(this, "Music");
    session.setCallback(
        new MediaSession.Callback() {
          @Override
          public void onPlay() {
            resume();
          }

          @Override
          public void onPause() {
            if (player.playing()) player.toggle();
          }

          @Override
          public void onSkipToPrevious() {
            previous();
          }

          @Override
          public void onSkipToNext() {
            next();
          }

          @Override
          public void onSeekTo(long position) {
            player.seek((int) Math.min(Integer.MAX_VALUE, Math.max(0, position)));
          }

          @Override
          public void onStop() {
            stopPlayback();
          }
        });
    session.setActive(true);
    updateSession();
  }

  @Override
  public IBinder onBind(Intent intent) {
    return binder;
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {
    String action = intent == null ? null : intent.getAction();
    if (ACTION_STOP.equals(action)) {
      stopPlayback();
      return START_NOT_STICKY;
    }
    if (ACTION_START.equals(action)) {
      if (intent.getIntExtra(EXTRA_GENERATION, -1) != foregroundGeneration) {
        stopSelf(startId);
        return START_NOT_STICKY;
      }
      foreground = true;
      startForeground(NOTIFICATION_ID, notification());
      return START_NOT_STICKY;
    }
    if (ACTION_PLAY.equals(action)) resume();
    else if (ACTION_PAUSE.equals(action)) {
      if (player.playing()) player.toggle();
    } else if (ACTION_PREVIOUS.equals(action)) previous();
    else if (ACTION_NEXT.equals(action)) next();
    if (foreground) startForeground(NOTIFICATION_ID, notification());
    return START_NOT_STICKY;
  }

  QueueManager queue() {
    return queue;
  }

  void addClient(Client client) {
    if (!clients.contains(client)) clients.add(client);
    client.changed();
    if (!error.isEmpty()) client.error(error);
  }

  void removeClient(Client client) {
    clients.remove(client);
  }

  void setServer(Models.Server server) {
    Models.Song before = queue.current();
    player.setServer(server);
    if (before != null && queue.current() == null) stopForegroundState();
  }

  void playList(List<Models.Song> songs, int index) {
    ensureForeground();
    player.playList(songs, index);
  }

  void playGenre(List<Models.Song> songs) {
    ensureForeground();
    player.playGenre(songs);
  }

  void append(Models.Song song) {
    if (queue.current() == null) ensureForeground();
    player.append(song);
  }

  void queueChanged() {
    player.queueChanged();
  }

  void select(int index) {
    ensureForeground();
    player.select(index);
  }

  void next() {
    if (queue.current() == null) return;
    if (player.repeatEnabled() || queue.nextSong() != null) ensureForeground();
    player.next();
  }

  void previous() {
    ensureForeground();
    player.previous();
  }

  void toggle() {
    if (!player.playing()) ensureForeground();
    player.toggle();
  }

  void seek(int millis) {
    player.seek(millis);
  }

  void stop() {
    stopPlayback();
  }

  int position() {
    return player.position();
  }

  int duration() {
    return player.duration();
  }

  boolean playing() {
    return player.playing();
  }

  boolean loading() {
    return player.loading();
  }

  boolean repeatEnabled() {
    return player.repeatEnabled();
  }

  void toggleRepeat() {
    player.toggleRepeat();
  }

  boolean shuffleEnabled() {
    return player.shuffleEnabled();
  }

  void toggleShuffle() {
    player.toggleShuffle();
  }

  private void resume() {
    if (!player.playing()) {
      ensureForeground();
      player.toggle();
    }
  }

  private void ensureForeground() {
    if (!foreground) {
      int generation = ++foregroundGeneration;
      Intent keep =
          new Intent(this, PlaybackService.class)
              .setAction(ACTION_START)
              .putExtra(EXTRA_GENERATION, generation);
      if (Build.VERSION.SDK_INT >= 26) startForegroundService(keep);
      else startService(keep);
      foreground = true;
    }
    startForeground(NOTIFICATION_ID, notification());
  }

  private void stopPlayback() {
    player.stop();
    changed();
    stopForegroundState();
  }

  private void stopForegroundState() {
    foregroundGeneration++;
    if (foreground) {
      stopForeground(true);
      foreground = false;
    }
    session.setPlaybackState(playbackState(PlaybackState.STATE_STOPPED));
    stopSelf();
  }

  @Override
  public void changed() {
    error = "";
    updateSession();
    if (foreground)
      getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
    for (Client client : new ArrayList<>(clients)) client.changed();
  }

  @Override
  public void progress() {
    updateSession();
    for (Client client : new ArrayList<>(clients)) client.progress();
  }

  @Override
  public void error(String message) {
    error = message == null ? "" : message;
    for (Client client : new ArrayList<>(clients)) client.error(error);
  }

  @Override
  public void ended() {
    error = "";
    updateSession();
    for (Client client : new ArrayList<>(clients)) client.changed();
    stopForegroundState();
  }

  private void updateSession() {
    Models.Song song = queue.current();
    if (song != null)
      session.setMetadata(
          new MediaMetadata.Builder()
              .putString(MediaMetadata.METADATA_KEY_TITLE, song.title)
              .putString(MediaMetadata.METADATA_KEY_ARTIST, song.artist)
              .putString(MediaMetadata.METADATA_KEY_ALBUM, song.album)
              .putLong(MediaMetadata.METADATA_KEY_DURATION, player.duration())
              .build());
    int state =
        player.loading()
            ? PlaybackState.STATE_BUFFERING
            : player.playing() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
    session.setPlaybackState(playbackState(state));
  }

  private PlaybackState playbackState(int state) {
    long actions =
        PlaybackState.ACTION_PLAY
            | PlaybackState.ACTION_PAUSE
            | PlaybackState.ACTION_PLAY_PAUSE
            | PlaybackState.ACTION_SKIP_TO_PREVIOUS
            | PlaybackState.ACTION_SKIP_TO_NEXT
            | PlaybackState.ACTION_SEEK_TO
            | PlaybackState.ACTION_STOP;
    return new PlaybackState.Builder()
        .setActions(actions)
        .setState(
            state,
            player == null ? 0 : player.position(),
            state == PlaybackState.STATE_PLAYING ? 1f : 0f)
        .build();
  }

  private Notification notification() {
    Models.Song song = queue.current();
    String title = song == null ? "Music" : song.title;
    String artist = song == null ? "Preparing playback" : song.artist;
    PendingIntent content =
        PendingIntent.getActivity(
            this,
            0,
            new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    Notification.Action previous =
        new Notification.Action.Builder(
                R.drawable.ic_skip_back, "Previous", action(ACTION_PREVIOUS, 1))
            .build();
    boolean playing = player.playing();
    Notification.Action playPause =
        new Notification.Action.Builder(
                playing ? R.drawable.ic_pause : R.drawable.ic_play,
                playing ? "Pause" : "Play",
                action(playing ? ACTION_PAUSE : ACTION_PLAY, 2))
            .build();
    Notification.Action next =
        new Notification.Action.Builder(R.drawable.ic_skip_forward, "Next", action(ACTION_NEXT, 3))
            .build();
    Notification.Action stop =
        new Notification.Action.Builder(R.drawable.ic_x, "Stop", action(ACTION_STOP, 4)).build();
    return new Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText(artist)
        .setContentIntent(content)
        .setCategory(Notification.CATEGORY_TRANSPORT)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .addAction(previous)
        .addAction(playPause)
        .addAction(next)
        .addAction(stop)
        .setStyle(
            new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2))
        .build();
  }

  private PendingIntent action(String action, int request) {
    return PendingIntent.getService(
        this,
        request,
        new Intent(this, PlaybackService.class).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  private void createChannel() {
    NotificationChannel channel =
        new NotificationChannel(CHANNEL, "Music playback", NotificationManager.IMPORTANCE_LOW);
    channel.setDescription("Playback controls");
    channel.setSound(null, null);
    getSystemService(NotificationManager.class).createNotificationChannel(channel);
  }

  @Override
  public void onDestroy() {
    clients.clear();
    player.release();
    api.shutdown();
    offline.close();
    session.release();
    super.onDestroy();
  }
}

package com.samhuckaby.music;

import android.content.Context;
import android.content.Intent;
import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;

public final class DownloadWorker extends Worker {
  private static final String SERVER_ID = "server_id", SONG_JSON = "song_json";

  public DownloadWorker(@NonNull Context context, @NonNull WorkerParameters params) {
    super(context, params);
  }

  static void enqueue(Context context, Models.Server server, Models.Song song) {
    String key = OfflineStore.serverKey(server), name = workName(key, song.id);
    Data input =
        new Data.Builder()
            .putString(SERVER_ID, server.id)
            .putString(SONG_JSON, song.json().toString())
            .build();
    Constraints constraints =
        new Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresStorageNotLow(true)
            .build();
    OneTimeWorkRequest request =
        new OneTimeWorkRequest.Builder(DownloadWorker.class)
            .setInputData(input)
            .setConstraints(constraints)
            .addTag(tag(key))
            .build();
    WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request);
  }

  static void cancelSong(Context context, Models.Server server, String songId) {
    WorkManager.getInstance(context)
        .cancelUniqueWork(workName(OfflineStore.serverKey(server), songId));
  }

  static void cancelServer(Context context, Models.Server server) {
    WorkManager.getInstance(context).cancelAllWorkByTag(tag(OfflineStore.serverKey(server)));
  }

  private static String tag(String key) {
    return "offline-server-" + Subsonic.md5(key);
  }

  private static String workName(String key, String songId) {
    return "offline-song-" + Subsonic.md5(key + "\u0000" + songId);
  }

  @NonNull
  @Override
  public Result doWork() {
    Context context = getApplicationContext();
    OfflineStore store = new OfflineStore(context);
    String serverId = getInputData().getString(SERVER_ID),
        songJson = getInputData().getString(SONG_JSON);
    Models.Server server = new ServerStore(context).find(serverId);
    if (server == null || songJson == null) return Result.failure();
    Models.Song song;
    try {
      song = new Models.Song(new JSONObject(songJson));
    } catch (Exception e) {
      return Result.failure();
    }
    String key = OfflineStore.serverKey(server);
    if (!store.wanted(key, song.id)) return Result.success();
    store.downloading(key, song.id);
    changed(context);
    File target = store.audioFile(key, song.id), part = new File(target.getPath() + ".part");
    HttpURLConnection connection = null;
    Subsonic api = new Subsonic();
    try {
      connection =
          (HttpURLConnection)
              new URL(api.stream(server, song, PlaybackRules.Attempt.MP3_192_STREAM))
                  .openConnection();
      connection.setConnectTimeout(15000);
      connection.setReadTimeout(30000);
      connection.setUseCaches(false);
      int status = connection.getResponseCode();
      if (status < 200 || status >= 300) throw new Exception("Server returned HTTP " + status);
      try (BufferedInputStream in = new BufferedInputStream(connection.getInputStream());
          FileOutputStream file = new FileOutputStream(part);
          BufferedOutputStream out = new BufferedOutputStream(file)) {
        byte[] buffer = new byte[64 * 1024];
        int count;
        long total = 0;
        while ((count = in.read(buffer)) != -1) {
          if (isStopped() || !store.wanted(key, song.id)) {
            part.delete();
            return Result.success();
          }
          out.write(buffer, 0, count);
          total += count;
          if (total % (1024 * 1024) < buffer.length)
            setProgressAsync(new Data.Builder().putLong("bytes", total).build());
        }
        out.flush();
        file.getFD().sync();
      }
      if (part.length() == 0) throw new Exception("The server returned an empty audio file.");
      if (target.exists() && !target.delete())
        throw new Exception("Could not replace the previous download.");
      if (!part.renameTo(target)) throw new Exception("Could not finish the download.");
      store.saved(key, song.id, target);
      downloadArtwork(api, server, song, store, key);
      changed(context);
      return Result.success();
    } catch (Exception e) {
      part.delete();
      if (!isStopped()) {
        store.failed(key, song.id, e.getMessage());
        changed(context);
      }
      return getRunAttemptCount() < 2 ? Result.retry() : Result.failure();
    } finally {
      if (connection != null) connection.disconnect();
      api.shutdown();
      store.close();
    }
  }

  private void downloadArtwork(
      Subsonic api, Models.Server server, Models.Song song, OfflineStore store, String key) {
    if (song.coverArt == null || song.coverArt.isEmpty()) return;
    File target = store.artworkFile(key, song.coverArt);
    if (target.isFile() && target.length() > 0) return;
    File part = new File(target.getPath() + ".part");
    HttpURLConnection connection = null;
    try {
      connection =
          (HttpURLConnection)
              new URL(api.artwork(server, song.coverArt, 512).url()).openConnection();
      connection.setConnectTimeout(10000);
      connection.setReadTimeout(20000);
      if (connection.getResponseCode() < 200 || connection.getResponseCode() >= 300) return;
      try (BufferedInputStream in = new BufferedInputStream(connection.getInputStream());
          BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(part))) {
        byte[] buffer = new byte[16 * 1024];
        int count, total = 0;
        while ((count = in.read(buffer)) != -1 && total <= 6 * 1024 * 1024) {
          out.write(buffer, 0, count);
          total += count;
        }
      }
      if (part.length() > 0 && part.length() <= 6 * 1024 * 1024) {
        if (target.exists()) target.delete();
        part.renameTo(target);
      }
    } catch (Exception ignored) {
    } finally {
      if (connection != null) connection.disconnect();
      part.delete();
    }
  }

  private static void changed(Context context) {
    context.sendBroadcast(
        new Intent(OfflineStore.ACTION_CHANGED).setPackage(context.getPackageName()));
  }
}

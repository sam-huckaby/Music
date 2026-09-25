package com.samhuckaby.music;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class ImageLoader {
  private static final int MAX_IMAGE_BYTES = 6 * 1024 * 1024;
  private final LruCache<String, Bitmap> cache =
      new LruCache<>(8 * 1024 * 1024) {
        protected int sizeOf(String k, Bitmap b) {
          return b.getAllocationByteCount();
        }
      };
  private final ThreadPoolExecutor pool =
      new ThreadPoolExecutor(
          3,
          3,
          0,
          TimeUnit.MILLISECONDS,
          new ArrayBlockingQueue<>(48),
          new ThreadPoolExecutor.AbortPolicy());
  private final ConcurrentHashMap<String, Work> inFlight = new ConcurrentHashMap<>();
  private final Handler main = new Handler(Looper.getMainLooper());
  private volatile int generation;
  private final OfflineStore offline;

  ImageLoader() {
    offline = null;
  }

  ImageLoader(OfflineStore offline) {
    this.offline = offline;
  }

  void load(ImageView view, Subsonic.ArtworkRequest request, int requested) {
    String key = request == null ? "" : request.key();
    view.setTag(key);
    view.setImageDrawable(null);
    if (key.isEmpty()) return;
    Bitmap found = cache.get(key);
    if (found != null) {
      view.setImageBitmap(found);
      return;
    }
    Work candidate = new Work(request, Math.max(1, requested), generation);
    Work work = inFlight.putIfAbsent(key, candidate);
    if (work == null) {
      work = candidate;
      work.add(view);
      try {
        pool.execute(work);
      } catch (RejectedExecutionException ignored) {
        inFlight.remove(key, work);
      }
    } else work.add(view);
  }

  static int sample(int width, int height, int requested) {
    int s = 1;
    while (width / (s * 2) >= requested && height / (s * 2) >= requested) s *= 2;
    return s;
  }

  void cancel(ImageView view) {
    view.setTag(null);
    view.setImageDrawable(null);
  }

  void clear() {
    generation++;
    for (Work work : inFlight.values()) work.cancel();
    inFlight.clear();
    pool.getQueue().clear();
    cache.evictAll();
  }

  void shutdown() {
    clear();
    pool.shutdownNow();
  }

  private final class Work implements Runnable {
    private final Subsonic.ArtworkRequest request;
    private final int requested, expectedGeneration;
    private final CopyOnWriteArrayList<WeakReference<ImageView>> views =
        new CopyOnWriteArrayList<>();
    private volatile boolean cancelled;
    private volatile HttpURLConnection connection;

    Work(Subsonic.ArtworkRequest request, int requested, int expectedGeneration) {
      this.request = request;
      this.requested = requested;
      this.expectedGeneration = expectedGeneration;
    }

    void add(ImageView view) {
      views.add(new WeakReference<>(view));
    }

    void cancel() {
      cancelled = true;
      HttpURLConnection c = connection;
      if (c != null) c.disconnect();
      views.clear();
    }

    public void run() {
      HttpURLConnection c = null;
      Bitmap bitmap = null;
      try {
        if (cancelled || expectedGeneration != generation) return;
        File local =
            offline == null ? null : offline.localArtwork(request.server(), request.coverId());
        byte[] bytes;
        if (local != null) bytes = java.nio.file.Files.readAllBytes(local.toPath());
        else {
          c = (HttpURLConnection) new URL(request.url()).openConnection();
          connection = c;
          c.setConnectTimeout(8000);
          c.setReadTimeout(12000);
          c.setUseCaches(false);
          int declared = c.getContentLength();
          if (declared > MAX_IMAGE_BYTES) return;
          bytes = read(c);
        }
        if (bytes == null) return;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample(bounds.outWidth, bounds.outHeight, requested);
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (bitmap != null && !cancelled && expectedGeneration == generation)
          cache.put(request.key(), bitmap);
      } catch (Exception ignored) {
      } finally {
        connection = null;
        if (c != null) c.disconnect();
        inFlight.remove(request.key(), this);
      }
      if (bitmap != null && !cancelled && expectedGeneration == generation) {
        Bitmap ready = bitmap;
        main.post(
            () -> {
              if (cancelled || expectedGeneration != generation) return;
              for (WeakReference<ImageView> ref : views) {
                ImageView view = ref.get();
                if (view != null && request.key().equals(view.getTag())) view.setImageBitmap(ready);
              }
              views.clear();
            });
      } else views.clear();
    }

    private byte[] read(HttpURLConnection c) throws Exception {
      int declared = c.getContentLength();
      ByteArrayOutputStream out =
          new ByteArrayOutputStream(
              Math.max(1024, Math.min(Math.max(0, declared), MAX_IMAGE_BYTES)));
      try (BufferedInputStream input = new BufferedInputStream(c.getInputStream())) {
        byte[] buffer = new byte[8192];
        int count, total = 0;
        while ((count = input.read(buffer)) != -1) {
          if (cancelled || expectedGeneration != generation) return null;
          total += count;
          if (total > MAX_IMAGE_BYTES) return null;
          out.write(buffer, 0, count);
        }
      }
      return out.toByteArray();
    }
  }
}

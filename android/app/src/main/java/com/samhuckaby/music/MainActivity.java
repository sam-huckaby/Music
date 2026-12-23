package com.samhuckaby.music;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Surface;
import android.view.TextureView;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.ContextCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

public final class MainActivity extends android.app.Activity
    implements PlaybackService.Client, Ui.SongActions {
  private record Route(String screen, String id, int page) {}

  private static final int HEADER = 56, LIBRARY_PAGE_SIZE = 40;
  private static final long ARTIST_PAGE_DELAY_MS = 1000;
  private final Handler main = new Handler(Looper.getMainLooper());
  private ServerStore store;
  private Subsonic api;
  private AudiobookPlayer audiobookPlayer;
  private ImageLoader images;
  private OfflineStore offline;
  private NetworkMonitor networkMonitor;
  private QueueManager queue;
  private PlaybackService player;
  private DrawerLayout drawer;
  private FrameLayout content, mini;
  private LinearLayout queuePanel;
  private int generation;
  private final ArrayList<Subsonic.Call> calls = new ArrayList<>();
  private TextView miniTitle, miniArtist, nowTime, nowRemaining, nowError, topSearchLabel;
  private ImageView miniArt, topSearchIcon;
  private ImageButton
      miniPlay,
      nowPlay,
      miniPrevious,
      miniNext,
      nowRepeat,
      nowShuffle,
      queueRepeat,
      queueShuffle,
      topSettings;
  private ProgressBar miniLoading, nowLoading;
  private SeekBar nowSeek;
  private SeekBar audiobookSeek;
  private final List<View> audiobookChapterIndicators = new ArrayList<>();
  private ChapterPosition audiobookChapterPosition;
  private boolean audiobookSeeking;
  private TextView audiobookTime, audiobookRemaining, audiobookChapter, audiobookError;
  private ImageButton audiobookPlay;
  private Button audiobookPrevious, audiobookBackTen, audiobookForward, audiobookNext;
  private Models.Album displayedAudiobook;
  private Models.AudiobookProgress displayedAudiobookProgress;
  private View miniProgress, topSearch;
  private FrameLayout visualizationOverlay;
  private TextClock visualizationClock;
  private ImageView visualizationCover;
  private MediaPlayer visualizationPlayer;
  private Surface visualizationSurface;
  private int visualizationSystemUiVisibility;
  private Boolean pendingPlaying;
  private final Runnable pendingToggle = this::runPendingToggle;
  private RecyclerView queueList;
  private Ui.QueueAdapter queueAdapter;
  private String screen = "home", library = "Music", miniArtworkIdentity;
  private long boundQueueRevision = -1, nowOccurrence = -1;
  private Route currentRoute = new Route("home", null, 0),
      nowReturnRoute,
      restoredRoute;
  private final ArrayDeque<Route> detailBackStack = new ArrayDeque<>();
  private PlaylistEdit playlistEdit;
  private boolean bound, initialized, bindingRequested, offlineMode;
  private volatile boolean destroyed;
  private final BroadcastReceiver offlineChanges =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
          if (!initialized || content == null) return;
          if (screen.equals("album") || screen.equals("settings")) navigate(currentRoute);
          else refreshSongLists(content);
        }
      };
  private final ServiceConnection playbackConnection =
      new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
          if (!bindingRequested) return;
          player = ((PlaybackService.LocalBinder) service).service();
          queue = player.queue();
          player.setServer(store.active());
          bound = true;
          updateKeepScreenOn();
          if (!initialized) {
            initialized = true;
            if (store.all().isEmpty()) showSetup();
            else {
              buildShell("home");
              if (!restoredRoute.screen().equals("home")) navigate(restoredRoute);
            }
          }
          player.addClient(MainActivity.this);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
          bound = false;
          player = null;
          queue = null;
          updateKeepScreenOn();
        }
      };

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    immersive();
    Ui.calibrate(this);
    store = new ServerStore(this);
    api = new Subsonic();
    audiobookPlayer =
        new AudiobookPlayer(
            this,
            api,
            new AudiobookPlayer.Listener() {
              public void changed() {
                runOnUiThread(() -> {
                  updateKeepScreenOn();
                  refreshAudiobookPlayer();
                });
              }

              public void error(String message) {
                runOnUiThread(
                    () -> {
                      if (audiobookError != null) audiobookError.setText(message);
                      else Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                    });
              }
            });
    offline = new OfflineStore(this);
    images = new ImageLoader(offline);
    offlineMode = !NetworkMonitor.connected(this);
    api.setNetworkListener(
        new Subsonic.NetworkListener() {
          public void reachable() {
            runOnUiThread(() -> setOfflineMode(false));
          }

          public void unreachable() {
            runOnUiThread(() -> setOfflineMode(true));
          }
        });
    ContextCompat.registerReceiver(
        this,
        offlineChanges,
        new IntentFilter(OfflineStore.ACTION_CHANGED),
        ContextCompat.RECEIVER_NOT_EXPORTED);
    networkMonitor =
        new NetworkMonitor(
            this,
            connected ->
                runOnUiThread(
                    () -> {
                      if (!connected) setOfflineMode(true);
                      else if (offlineMode && server() != null)
                        track(api.ping(server(), x -> setOfflineMode(false), x -> {}));
                    }));
    restoredRoute =
        state == null
            ? new Route("home", null, 0)
            : new Route(
                 state.getString("screen", "home"), state.getString("id"), state.getInt("page", 0));
    library = state == null ? "Music" : state.getString("library", "Music");
    FrameLayout loading = new FrameLayout(this);
    loading.setBackgroundColor(Ui.BG);
    setContentView(loading);
  }

  @Override
  protected void onStart() {
    super.onStart();
    updateKeepScreenOn();
    bindingRequested =
        bindService(
            new Intent(this, PlaybackService.class), playbackConnection, Context.BIND_AUTO_CREATE);
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    out.putString("screen", currentRoute.screen());
    out.putString("id", currentRoute.id());
    out.putInt("page", currentRoute.page());
    out.putString("library", library);
  }

  private void immersive() {
    if (visualizationOverlay != null) {
      getWindow()
          .getDecorView()
          .setSystemUiVisibility(
              View.SYSTEM_UI_FLAG_FULLSCREEN
                  | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                  | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                  | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                  | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                  | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
      return;
    }
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
  }

  @Override
  public void onWindowFocusChanged(boolean focus) {
    super.onWindowFocusChanged(focus);
    if (focus) immersive();
  }

  private void updateKeepScreenOn() {
    boolean keepAwake = visualizationOverlay != null
        || player != null && player.playing()
        || audiobookPlayer != null && audiobookPlayer.playing();
    if (keepAwake) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  }

  private void buildShell(String destination) {
    // Connectivity changes replace the entire drawer while the activity is still running.
    closeVisualization();
    screen = destination;
    drawer = new DrawerLayout(this);
    drawer.setBackgroundColor(Ui.BG);
    drawer.setScrimColor(Color.argb(128, 0, 0, 0));
    FrameLayout app = new FrameLayout(this);
    drawer.addView(app, new DrawerLayout.LayoutParams(-1, -1));
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    app.addView(body, new FrameLayout.LayoutParams(-1, -1));
    body.addView(topBar(), new LinearLayout.LayoutParams(-1, Ui.dp(this, HEADER)));
    if (offlineMode)
      body.addView(offlineBanner(), new LinearLayout.LayoutParams(-1, Ui.dp(this, 34)));
    content = new FrameLayout(this);
    GradientDrawable glow = new GradientDrawable();
    glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
    glow.setGradientCenter(.85f, 0f);
    glow.setGradientRadius(Ui.px(360));
    glow.setColors(new int[] {Color.argb(31, 113, 88, 45), Ui.BG});
    content.setBackground(glow);
    body.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
    mini = new FrameLayout(this);
    FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(-1, Ui.dp(this, 64), Gravity.BOTTOM);
    mp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 8));
    app.addView(mini, mp);
    if (musicMode()) buildMini();
    else mini.setVisibility(View.GONE);
    queuePanel = new LinearLayout(this);
    queuePanel.setOrientation(LinearLayout.VERTICAL);
    queuePanel.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 18));
    queuePanel.setBackgroundColor(Color.rgb(23, 23, 20));
    queuePanel.setElevation(Ui.dp(this, 22));
    DrawerLayout.LayoutParams qp = new DrawerLayout.LayoutParams(Ui.dp(this, 390), -1, Gravity.END);
    qp.topMargin = Ui.dp(this, HEADER + (offlineMode ? 34 : 0));
    drawer.addView(queuePanel, qp);
    setContentView(drawer);
    show(destination);
  }

  private View topBar() {
    LinearLayout bar = new LinearLayout(this);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 12), 0);
    bar.setBackground(Ui.background(Color.rgb(17, 17, 15), 0, Ui.LINE, 1, this));
    LinearLayout brand = new LinearLayout(this);
    brand.setGravity(Gravity.CENTER_VERTICAL);
    brand.setContentDescription(library + " home");
    brand.setOnClickListener(v -> show("home"));
    TextView mark = brandMark(34);
    brand.addView(mark, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
    TextView word = Ui.heading(this, library, 23);
    LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-2, -1);
    wp.leftMargin = Ui.dp(this, 11);
    brand.addView(word, wp);
    bar.addView(brand, new LinearLayout.LayoutParams(Ui.dp(this, musicMode() ? 143 : 190), -1));
    View spacer = new View(this);
    bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
    bar.addView(libraryPicker(), new LinearLayout.LayoutParams(Ui.dp(this, 150), Ui.dp(this, 40)));
    LinearLayout search = new LinearLayout(this);
    search.setGravity(Gravity.CENTER);
    search.setPadding(Ui.dp(this, 13), 0, Ui.dp(this, 13), 0);
    search.setContentDescription("Search");
    search.setOnClickListener(v -> show("search"));
    topSearchIcon = new ImageView(this);
    topSearchIcon.setImageResource(R.drawable.ic_search);
    search.addView(topSearchIcon, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
    topSearchLabel = Ui.weighted(this, "Search", 14, Ui.MUTED, 500);
    topSearchLabel.setSingleLine(true);
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, Ui.dp(this, 20));
    slp.leftMargin = Ui.dp(this, 8);
    search.addView(topSearchLabel, slp);
    topSearch = search;
    bar.addView(search, new LinearLayout.LayoutParams(Ui.dp(this, 105), Ui.dp(this, 44)));
    topSettings = Ui.icon(this, R.drawable.ic_settings, "Settings");
    topSettings.setOnClickListener(v -> show("settings"));
    bar.addView(topSettings, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
    updateTopNav();
    return bar;
  }

  private View libraryPicker() {
    FrameLayout picker = new FrameLayout(this);
    picker.setBackground(Ui.background(Ui.SURFACE, 8, Ui.LINE, 1, this));
    picker.setContentDescription("Library type, " + library);
    picker.setClickable(true);
    picker.setFocusable(true);
    TextView label = Ui.weighted(this, library, 13, Ui.MUTED, 400);
    label.setGravity(Gravity.CENTER_VERTICAL);
    label.setPadding(Ui.dp(this, 13), 0, Ui.dp(this, 35), 0);
    picker.addView(label, new FrameLayout.LayoutParams(-1, -1));
    ImageView down = new ImageView(this);
    down.setImageResource(R.drawable.ic_chevron_down);
    down.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
    FrameLayout.LayoutParams downParams =
        new FrameLayout.LayoutParams(
            Ui.dp(this, 22), Ui.dp(this, 22), Gravity.END | Gravity.CENTER_VERTICAL);
    downParams.rightMargin = Ui.dp(this, 8);
    picker.addView(down, downParams);
    picker.setOnClickListener(v -> showLibraryMenu(picker));
    return picker;
  }

  private void showLibraryMenu(View anchor) {
    LinearLayout menu = new LinearLayout(this);
    menu.setOrientation(LinearLayout.VERTICAL);
    menu.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
    menu.setBackground(
        Ui.background(Color.rgb(39, 39, 32), 10, Color.argb(33, 255, 255, 255), 1, this));
    PopupWindow popup =
        new PopupWindow(menu, Ui.dp(this, 150), ViewGroup.LayoutParams.WRAP_CONTENT, true);
    popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    popup.setElevation(Ui.dp(this, 18));
    popup.setOutsideTouchable(true);
    for (String option : List.of("Music", "Audiobooks")) {
      boolean selected = option.equals(library);
      TextView item = Ui.weighted(this, option, 13, selected ? Ui.GOLD : Ui.INK, 500);
      item.setGravity(Gravity.CENTER_VERTICAL);
      item.setPadding(Ui.dp(this, 11), 0, Ui.dp(this, 11), 0);
      item.setBackground(
          Ui.ripple(
              this,
              selected ? Color.argb(20, 230, 184, 92) : Color.TRANSPARENT,
              7,
              Color.TRANSPARENT));
      item.setOnClickListener(
          v -> {
            popup.dismiss();
            selectLibrary(option);
          });
      menu.addView(item, new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));
    }
    popup.showAsDropDown(anchor, 0, Ui.dp(this, 6));
  }

  private void selectLibrary(String selected) {
    if (selected.equals(library)) return;
    library = selected;
    if (musicMode()) audiobookPlayer.pause();
    else pauseMusic();
    detailBackStack.clear();
    cancelCalls();
    buildShell("home");
  }

  private View offlineBanner() {
    LinearLayout banner = new LinearLayout(this);
    banner.setGravity(Gravity.CENTER_VERTICAL);
    banner.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 10), 0);
    banner.setBackgroundColor(Color.rgb(68, 48, 25));
    TextView copy = Ui.weighted(this, "Offline - downloaded music only", 12, Ui.GOLD, 700);
    banner.addView(copy, new LinearLayout.LayoutParams(0, -1, 1));
    Button retry = Ui.button(this, "Retry", false);
    retry.setOnClickListener(
        v -> {
          if (server() != null)
            track(
                api.ping(
                    server(),
                    x -> setOfflineMode(false),
                    x ->
                        Toast.makeText(this, "Server is still unreachable.", Toast.LENGTH_SHORT)
                            .show()));
        });
    banner.addView(retry, new LinearLayout.LayoutParams(Ui.dp(this, 82), Ui.dp(this, 32)));
    return banner;
  }

  private void setOfflineMode(boolean value) {
    if (offlineMode == value || !initialized || store.all().isEmpty()) {
      offlineMode = value;
      return;
    }
    offlineMode = value;
    Route route = currentRoute;
    ArrayDeque<Route> parents = new ArrayDeque<>(detailBackStack);
    cancelCalls();
    buildShell("home");
    detailBackStack.clear();
    detailBackStack.addAll(parents);
    if (!route.screen().equals("home")) navigate(route);
  }

  private TextView brandMark(int size) {
    TextView mark = Ui.heading(this, "M", Math.round(size * .62f));
    mark.setTextColor(Ui.GOLD);
    mark.setGravity(Gravity.CENTER);
    mark.setRotation(-4);
    mark.setBackground(
        Ui.background(Color.rgb(24, 23, 17), size / 2f, Color.rgb(148, 112, 53), 1, this));
    return mark;
  }

  private void show(String destination) {
    if (destination.equals("now") && !screen.equals("now")) nowReturnRoute = currentRoute;
    if (!destination.equals("now")) detailBackStack.clear();
    setScreen(destination);
    cancelCalls();
    content.removeAllViews();
    switch (destination) {
      case "search" -> showSearch();
      case "artists" -> {
        if (musicMode()) showArtists(0);
        else showAudiobookAuthors(0);
      }
      case "albums" -> {
        if (musicMode()) showAlbums(0);
        else showAudiobooks(0, null);
      }
      case "genres" -> {
        if (musicMode()) showGenres(0);
        else showAudiobookGenres(0);
      }
      case "playlists" -> showPlaylists();
      case "settings" -> showSettings();
      case "now" -> showNowPlaying();
      default -> showHome();
    }
  }

  private void setScreen(String destination) {
    if (screen.equals("audiobook") && !destination.equals("audiobook")) audiobookPlayer.pause();
    screen = destination;
    if (!destination.equals("audiobook")) {
      displayedAudiobook = null;
      displayedAudiobookProgress = null;
      audiobookSeek = null;
      audiobookChapterIndicators.clear();
      audiobookChapterPosition = null;
      audiobookSeeking = false;
      audiobookTime = null;
      audiobookRemaining = null;
      audiobookChapter = null;
      audiobookError = null;
      audiobookPlay = null;
      audiobookPrevious = null;
      audiobookBackTen = null;
      audiobookForward = null;
      audiobookNext = null;
    }
    updateTopNav();
    refreshMiniVisibility();
  }

  private void refreshMiniVisibility() {
    if (mini == null) return;
    mini.setVisibility(
        musicMode() && Ui.miniPlayerVisible(screen, queue != null && queue.current() != null)
            ? View.VISIBLE
            : View.GONE);
  }

  private void updateTopNav() {
    if (topSearch == null || topSettings == null) return;
    boolean searchActive = screen.equals("search");
    topSearch.setBackground(Ui.background(searchActive ? Ui.RAISED : Color.TRANSPARENT, 8, this));
    topSearchLabel.setTextColor(searchActive ? Ui.INK : Ui.MUTED);
    topSearchIcon.setColorFilter(searchActive ? Ui.INK : Ui.MUTED);
    boolean settingsActive = screen.equals("settings");
    topSettings.setBackground(
        Ui.background(settingsActive ? Ui.RAISED : Color.TRANSPARENT, 22, this));
    topSettings.setColorFilter(settingsActive ? Ui.INK : Ui.MUTED);
  }

  private void cancelCalls() {
    if (!screen.equals("playlistEdit") && !screen.equals("playlistNew") && playlistEdit != null) {
      if (playlistEdit.nameTimer != null) main.removeCallbacks(playlistEdit.nameTimer);
      if (playlistEdit.searchTimer != null) main.removeCallbacks(playlistEdit.searchTimer);
      if (playlistEdit.searchCall != null) playlistEdit.searchCall.cancel();
      playlistEdit = null;
    }
    generation++;
    for (Subsonic.Call c : calls) c.cancel();
    calls.clear();
  }

  private int guard() {
    return generation;
  }

  @SuppressWarnings("unchecked")
  private <T> Subsonic.Success<Object> ok(int g, java.util.function.Consumer<T> consumer) {
    return value ->
        runOnUiThread(
            () -> {
              if (g == generation) consumer.accept((T) value);
            });
  }

  private Subsonic.Failure fail(int g, ViewGroup host) {
    return message ->
        runOnUiThread(
            () -> {
              if (g == generation) error(host, message, null);
            });
  }

  private void track(Subsonic.Call c) {
    calls.add(c);
    c.onComplete(() -> main.post(() -> calls.remove(c)));
  }

  private Models.Server server() {
    return store.active();
  }

  private boolean musicMode() {
    return !"Audiobooks".equals(library);
  }

  private void musicArtists(
      int g, java.util.function.Consumer<List<Models.Artist>> complete, Subsonic.Failure failure) {
    track(
        api.artists(
            server(),
            ok(g, (List<Models.Artist> artists) -> filterMusicArtists(g, artists, complete)),
            failure));
  }

  private void filterMusicArtists(
      int g, List<Models.Artist> artists, java.util.function.Consumer<List<Models.Artist>> complete) {
    if (artists.isEmpty()) {
      complete.accept(artists);
      return;
    }
    track(
        api.audiobookAuthors(
            server(),
            ok(
                g,
                (List<Models.Artist> authors) ->
                    nextMusicArtist(g, artists, authors, new ArrayList<>(), 0, complete)),
            ignored -> main.post(() -> {
              if (g == generation) complete.accept(artists);
            })));
  }

  private void nextMusicArtist(
      int g,
      List<Models.Artist> artists,
      List<Models.Artist> authors,
      ArrayList<Models.Artist> included,
      int index,
      java.util.function.Consumer<List<Models.Artist>> complete) {
    if (g != generation) return;
    if (index == artists.size()) {
      complete.accept(List.copyOf(included));
      return;
    }
    Models.Artist artist = artists.get(index);
    Runnable next = () -> main.post(() -> nextMusicArtist(g, artists, authors, included, index + 1, complete));
    Models.Artist author = MusicArtistRules.matchingAuthor(artist, authors);
    if (author == null) {
      included.add(artist);
      next.run();
      return;
    }
    Runnable keep = () -> {
      included.add(artist);
      next.run();
    };
    track(
        api.artist(
            server(),
            artist.id,
            ok(
                g,
                (Subsonic.ArtistResult details) ->
                    collectBookIds(
                        g,
                        author.id,
                        0,
                        new HashSet<>(),
                        bookIds -> {
                          if (MusicArtistRules.hasMusicAlbum(details.albums(), bookIds)) keep.run();
                          else searchMusicCredits(
                              g, artist, bookIds, 0, credited -> {
                                if (credited) included.add(artist);
                                next.run();
                              });
                        },
                        keep)),
            ignored -> main.post(() -> {
              if (g == generation) keep.run();
            })));
  }

  private void collectBookIds(
      int g,
      String authorId,
      int offset,
      Set<String> bookIds,
      java.util.function.Consumer<Set<String>> complete,
      Runnable unavailable) {
    track(
        api.audiobookAuthor(
            server(),
            authorId,
            40,
            offset,
            ok(g, (Subsonic.ArtistResult page) -> {
              for (Models.Album book : page.albums()) bookIds.add(book.id);
              if (page.albums().size() < 40) complete.accept(bookIds);
              else if (offset + 40 >= 2000) unavailable.run();
              else collectBookIds(g, authorId, offset + 40, bookIds, complete, unavailable);
            }),
            ignored -> main.post(() -> {
              if (g == generation) unavailable.run();
            })));
  }

  private void searchMusicCredits(
      int g,
      Models.Artist artist,
      Set<String> bookIds,
      int offset,
      java.util.function.Consumer<Boolean> complete) {
    track(
        api.creditedSongs(
            server(),
            artist.name,
            offset,
            ok(g, (List<Models.Song> songs) -> {
              if (MusicArtistRules.hasMusicCredit(songs, artist.id, bookIds)) complete.accept(true);
              else if (songs.size() < Subsonic.ARTIST_SONG_PAGE) complete.accept(false);
              else if (offset + Subsonic.ARTIST_SONG_PAGE >= 2000) complete.accept(true);
              else searchMusicCredits(g, artist, bookIds, offset + Subsonic.ARTIST_SONG_PAGE, complete);
            }),
            ignored -> main.post(() -> {
              if (g == generation) complete.accept(true);
            })));
  }

  private void showHome() {
    if (!musicMode()) {
      showAudiobookHome();
      return;
    }
    currentRoute = new Route("home", null, 0);
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    LinearLayout recent = homeSection(page, "Recently played", "albums"),
        artists = homeSection(page, "Across your library", "artists"),
        genres = homeSection(page, "Pick a genre", "genres"),
        playlists = homeSection(page, "Playlists", "playlists"),
        newest = homeSection(page, "New to the shelf", "albums");
    fillPlaylistCards(playlists, offline.cachedPlaylists(server()));
    if (offlineMode) {
      List<Models.Album> saved = offline.albums(server());
      List<Models.Artist> savedArtists = offline.artists(server());
      fillCards(recent, saved.subList(0, Math.min(16, saved.size())), false);
      fillCards(artists, savedArtists.subList(0, Math.min(16, savedArtists.size())), true);
      List<Models.Genre> savedGenres = offline.genres(server());
      fillGenreCards(genres, savedGenres.subList(0, Math.min(16, savedGenres.size())));
      fillCards(newest, saved.subList(0, Math.min(16, saved.size())), false);
      if (saved.isEmpty()) page.addView(emptyOffline(), 0);
      return;
    }
    Runnable retry = () -> show("home");
    int g = guard();
    AtomicReference<List<Models.Album>> recentAlbums = new AtomicReference<>();
    AtomicReference<List<Models.Genre>> allGenres = new AtomicReference<>();
    Runnable renderGenres =
        () -> {
          if (recentAlbums.get() != null && allGenres.get() != null)
            fillGenreCards(genres, GenreRules.home(recentAlbums.get(), allGenres.get(), 16));
        };
    track(
        api.albums(
            server(),
            "recent",
            100,
            0,
            ok(
                g,
                (List<Models.Album> x) -> {
                  recentAlbums.set(x);
                  fillCards(recent, x.subList(0, Math.min(16, x.size())), false);
                  renderGenres.run();
                }),
            message -> {
              runOnUiThread(
                  () -> {
                    if (g == generation) {
                      recentAlbums.set(List.of());
                      renderGenres.run();
                    }
                  });
              homeFail(g, page, retry).accept(message);
            }));
    musicArtists(
        g,
        (List<Models.Artist> x) -> {
                  if (x.size() > 16) {
                    ArrayList<Models.Artist> spread = new ArrayList<>();
                    double step = x.size() / 16d;
                    for (int i = 0; i < 16; i++) spread.add(x.get((int) (i * step)));
                    x = spread;
                  }
                  fillCards(artists, x, true);
        },
        homeFail(g, page, retry));
    track(
        api.genres(
            server(),
            ok(
                g,
                (List<Models.Genre> x) -> {
                  allGenres.set(x);
                  renderGenres.run();
                }),
            homeFail(g, page, retry)));
    Models.Server playlistServer = server();
    track(api.playlists(playlistServer, ok(g, (List<Models.Playlist> values) -> {
      offline.cachePlaylists(playlistServer, values);
      fillPlaylistCards(playlists, values);
      cachePlaylistEntries(playlistServer, values, 0);
    }), homeFail(g, page, retry)));
    track(
        api.albums(
            server(),
            "newest",
            16,
            0,
            ok(g, (List<Models.Album> x) -> fillCards(newest, x, false)),
            homeFail(g, page, retry)));
  }

  private void showAudiobookHome() {
    currentRoute = new Route("home", null, 0);
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    LinearLayout recent = homeSection(page, "Recently played", "albums"),
        authors = homeSection(page, "Across your library", "artists"),
        genres = homeSection(page, "Pick a genre", "genres"),
        newest = homeSection(page, "New to the shelf", "albums");
    if (offlineMode) {
      page.addView(
          errorPanel("Audiobooks require a connection to your Navidrome server.", null), 0);
      recent.removeAllViews();
      authors.removeAllViews();
      genres.removeAllViews();
      newest.removeAllViews();
      return;
    }
    int g = guard();
    Runnable retry = () -> show("home");
    track(
        api.audiobooks(
            server(),
            "recent",
            16,
            0,
            null,
            ok(g, (List<Models.Album> x) -> fillAudiobookCards(recent, x)),
            homeFail(g, page, retry)));
    track(
        api.audiobookAuthors(
            server(),
            ok(
                g,
                (List<Models.Artist> x) ->
                    fillAudiobookAuthorCards(authors, x.subList(0, Math.min(16, x.size())))),
            homeFail(g, page, retry)));
    track(
        api.audiobookGenres(
            server(),
            ok(
                g,
                (List<Models.Genre> x) ->
                    fillAudiobookGenreCards(genres, x.subList(0, Math.min(16, x.size())))),
            homeFail(g, page, retry)));
    track(
        api.audiobooks(
            server(),
            "newest",
            16,
            0,
            null,
            ok(g, (List<Models.Album> x) -> fillAudiobookCards(newest, x)),
            homeFail(g, page, retry)));
  }

  private void fillAudiobookCards(LinearLayout holder, List<Models.Album> books) {
    RecyclerView list = new RecyclerView(this);
    list.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
    list.setAdapter(
        new Ui.CardAdapter<>(
            books,
            images,
            api,
            server(),
            false,
            store.reducedArtwork(),
            book -> {
              detailBackStack.addLast(currentRoute);
              showAudiobook(book.id);
            }));
    holder.removeAllViews();
    holder.addView(list, new LinearLayout.LayoutParams(-1, -1));
  }

  private void fillAudiobookAuthorCards(LinearLayout holder, List<Models.Artist> authors) {
    RecyclerView list = new RecyclerView(this);
    list.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
    list.setAdapter(
        new Ui.CardAdapter<>(
            authors,
            images,
            api,
            server(),
            true,
            store.reducedArtwork(),
            author -> {
              detailBackStack.addLast(currentRoute);
              showAudiobookAuthor(author.id, 0);
            }));
    holder.removeAllViews();
    holder.addView(list, new LinearLayout.LayoutParams(-1, -1));
  }

  private void fillAudiobookGenreCards(LinearLayout holder, List<Models.Genre> genres) {
    RecyclerView list = new RecyclerView(this);
    list.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
    list.setAdapter(
        new Ui.GenreAdapter(
            genres,
            genre -> {
              detailBackStack.addLast(currentRoute);
              showAudiobookGenre(genre.value, genre.name, 0);
            }));
    holder.removeAllViews();
    holder.addView(list, new LinearLayout.LayoutParams(-1, -1));
  }

  private void showAudiobooks(int pageNumber, String genre) {
    setScreen(genre == null ? "bookAlbums" : "bookGenre");
    int selected = Math.max(0, pageNumber);
    currentRoute = new Route(genre == null ? "bookAlbums" : "bookGenre", genre, selected);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    String title = genre == null ? "Audiobooks" : audiobookGenreLabel(genre);
    page.addView(
        libraryHeading(title, genre == null ? "Alphabetical collection" : "Audiobook genre"),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    ProgressBar loading = progress(page, "Opening the audiobook shelves...");
    RecyclerView grid = grid();
    page.addView(grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(0))));
    addPagedBookControls(page, selected, false, p -> showAudiobooks(p, genre), controls -> {
      int g = guard();
      track(
          api.audiobooks(
              server(),
              genre == null ? "alphabeticalByName" : "byGenre",
              LIBRARY_PAGE_SIZE + 1,
              selected * LIBRARY_PAGE_SIZE,
              genre,
              ok(
                  g,
                  (List<Models.Album> values) -> {
                    page.removeView(loading);
                    int count = Math.min(LIBRARY_PAGE_SIZE, values.size());
                    grid.setAdapter(audiobookGridAdapter(values.subList(0, count)));
                    setGridHeight(grid, count);
                    controls.accept(values.size() > LIBRARY_PAGE_SIZE);
                  }),
              fail(g, page)));
    });
  }

  private Ui.CardAdapter<Models.Album> audiobookGridAdapter(List<Models.Album> books) {
    return new Ui.CardAdapter<>(
        new ArrayList<>(books),
        images,
        api,
        server(),
        false,
        store.reducedArtwork(),
        book -> {
          detailBackStack.addLast(currentRoute);
          showAudiobook(book.id);
        });
  }

  private interface PageLoader {
    void load(java.util.function.Consumer<Boolean> hasNext);
  }

  private void addPagedBookControls(
      LinearLayout page,
      int selected,
      boolean ignored,
      java.util.function.IntConsumer select,
      PageLoader loader) {
    LinearLayout controls = new LinearLayout(this);
    controls.setGravity(Gravity.CENTER);
    Button previous = Ui.button(this, "Previous", false), next = Ui.button(this, "Next", false);
    setPaginationEnabled(previous, selected > 0);
    setPaginationEnabled(next, false);
    previous.setOnClickListener(v -> select.accept(selected - 1));
    next.setOnClickListener(v -> select.accept(selected + 1));
    controls.addView(previous, new LinearLayout.LayoutParams(Ui.dp(this, 118), Ui.dp(this, 46)));
    TextView number = Ui.text(this, "Page " + (selected + 1), 12, Ui.MUTED);
    number.setGravity(Gravity.CENTER);
    controls.addView(number, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 46)));
    controls.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 105), Ui.dp(this, 46)));
    page.addView(controls, new LinearLayout.LayoutParams(-1, Ui.dp(this, 74)));
    loader.load(hasNext -> setPaginationEnabled(next, hasNext));
  }

  private void showAudiobookAuthors(int pageNumber) {
    setScreen("bookAuthors");
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(
        libraryHeading("Authors", "Audiobook authors"),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    ProgressBar loading = progress(page, "Opening the author index...");
    int g = guard();
    track(
        api.audiobookAuthors(
            server(),
            ok(
                g,
                (List<Models.Artist> values) -> {
                  page.removeView(loading);
                  int last = Math.max(0, (values.size() - 1) / LIBRARY_PAGE_SIZE);
                  int selected = Math.max(0, Math.min(pageNumber, last));
                  currentRoute = new Route("bookAuthors", null, selected);
                  int from = Math.min(values.size(), selected * LIBRARY_PAGE_SIZE);
                  int to = Math.min(values.size(), from + LIBRARY_PAGE_SIZE);
                  RecyclerView grid = grid();
                  grid.setAdapter(
                      new Ui.CardAdapter<>(
                          new ArrayList<>(values.subList(from, to)),
                          images,
                          api,
                          server(),
                          true,
                          store.reducedArtwork(),
                          author -> {
                            detailBackStack.addLast(currentRoute);
                            showAudiobookAuthor(author.id, 0);
                          }));
                  page.addView(
                      grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(to - from))));
                  addOfflinePagination(page, selected, last, this::showAudiobookAuthors);
                }),
            fail(g, page)));
  }

  private void showAudiobookAuthor(String id, int pageNumber) {
    setScreen("bookAuthor");
    if (detailBackStack.isEmpty()) detailBackStack.addLast(new Route("bookAuthors", null, 0));
    int selected = Math.max(0, pageNumber);
    currentRoute = new Route("bookAuthor", id, selected);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(backButton());
    ProgressBar loading = progress(page, "Finding this author...");
    int g = guard();
    track(
        api.audiobookAuthor(
            server(),
            id,
            LIBRARY_PAGE_SIZE + 1,
            selected * LIBRARY_PAGE_SIZE,
            ok(
                g,
                (Subsonic.ArtistResult result) -> {
                  page.removeView(loading);
                  LinearLayout hero = column();
                  hero.setPadding(Ui.dp(this, 44), Ui.dp(this, 18), Ui.dp(this, 44), Ui.dp(this, 24));
                  hero.addView(Ui.eyebrow(this, "Audiobook author"));
                  hero.addView(
                      Ui.heading(this, result.artist().name, 50),
                      new LinearLayout.LayoutParams(-1, Ui.dp(this, 62)));
                  page.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 115)));
                  int count = Math.min(LIBRARY_PAGE_SIZE, result.albums().size());
                  RecyclerView grid = grid();
                  grid.setAdapter(audiobookGridAdapter(result.albums().subList(0, count)));
                  page.addView(
                      grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(count))));
                  addPagedBookControls(
                      page,
                      selected,
                      false,
                      p -> showAudiobookAuthor(id, p),
                      hasNext -> hasNext.accept(result.albums().size() > LIBRARY_PAGE_SIZE));
                }),
            fail(g, page)));
  }

  private void showAudiobookGenres(int pageNumber) {
    setScreen("bookGenres");
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(
        libraryHeading("Genres", "Audiobook subjects"),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    ProgressBar loading = progress(page, "Opening the genre index...");
    int g = guard();
    track(
        api.audiobookGenres(
            server(),
            ok(
                g,
                (List<Models.Genre> values) -> {
                  page.removeView(loading);
                  int last = Math.max(0, (values.size() - 1) / LIBRARY_PAGE_SIZE);
                  int selected = Math.max(0, Math.min(pageNumber, last));
                  currentRoute = new Route("bookGenres", null, selected);
                  int from = Math.min(values.size(), selected * LIBRARY_PAGE_SIZE);
                  int to = Math.min(values.size(), from + LIBRARY_PAGE_SIZE);
                  RecyclerView grid = grid();
                  grid.setAdapter(
                      new Ui.GenreAdapter(
                          new ArrayList<>(values.subList(from, to)),
                          genre -> {
                            detailBackStack.addLast(currentRoute);
                            showAudiobookGenre(genre.value, genre.name, 0);
                          }));
                  page.addView(
                      grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(to - from))));
                  addOfflinePagination(page, selected, last, this::showAudiobookGenres);
                }),
            fail(g, page)));
  }

  private void showAudiobookGenre(String value, String label, int pageNumber) {
    showAudiobooks(pageNumber, value);
  }

  private String audiobookGenreLabel(String value) {
    return "__audiobook_uncategorized__".equals(value) ? "Uncategorized" : value;
  }

  private Subsonic.Failure homeFail(int g, LinearLayout page, Runnable retry) {
    return message ->
        runOnUiThread(
            () -> {
              if (g == generation && page.findViewWithTag("error") == null) {
                View panel = errorPanel(message, retry);
                panel.setTag("error");
                page.addView(panel, 0);
              }
            });
  }

  private LinearLayout homeSection(LinearLayout page, String title, String route) {
    LinearLayout heading = new LinearLayout(this);
    heading.setGravity(Gravity.CENTER_VERTICAL);
    TextView h = Ui.heading(this, title, 23);
    heading.addView(h, new LinearLayout.LayoutParams(0, Ui.dp(this, 33), 1));
    TextView all = Ui.weighted(this, "See all", 13, Ui.MUTED, 600);
    all.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    all.setSingleLine(true);
    android.graphics.drawable.Drawable arrow = getDrawable(R.drawable.ic_arrow_right);
    arrow.setBounds(0, 0, Ui.dp(this, 16), Ui.dp(this, 16));
    all.setCompoundDrawables(null, null, arrow, null);
    all.setCompoundDrawablePadding(Ui.dp(this, 7));
    all.setOnClickListener(v -> show(route));
    heading.addView(all, new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 33)));
    page.addView(heading);
    LinearLayout holder = new LinearLayout(this);
    holder.setOrientation(LinearLayout.HORIZONTAL);
    for (int i = 0; i < 7; i++) {
      View skeleton = new View(this);
      skeleton.setBackground(
          Ui.verticalGradient(this, Color.rgb(28, 28, 25), Color.rgb(41, 40, 35), 5));
      LinearLayout.LayoutParams p =
          new LinearLayout.LayoutParams(Ui.dp(this, 116), Ui.dp(this, 149));
      p.rightMargin = Ui.dp(this, 13);
      holder.addView(skeleton, p);
    }
    LinearLayout.LayoutParams holderParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 166));
    holderParams.topMargin = Ui.dp(this, 4);
    holderParams.bottomMargin = Ui.dp(this, 24);
    page.addView(holder, holderParams);
    return holder;
  }

  private <T> void fillCards(LinearLayout holder, List<T> items, boolean artist) {
    RecyclerView list = new RecyclerView(this);
    list.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
    list.setAdapter(
        new Ui.CardAdapter<>(
            items,
            images,
            api,
            server(),
            artist,
            store.reducedArtwork(),
            item -> {
              detailBackStack.addLast(currentRoute);
              if (artist) showArtist(((Models.Artist) item).id);
              else showAlbum(((Models.Album) item).id);
            }));
    list.setBackgroundColor(Color.TRANSPARENT);
    holder.removeAllViews();
    holder.addView(list, new LinearLayout.LayoutParams(-1, -1));
  }

  private void fillGenreCards(LinearLayout holder, List<Models.Genre> genres) {
    RecyclerView list = new RecyclerView(this);
    list.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
    list.setAdapter(
        new Ui.GenreAdapter(
            genres,
            genre -> {
              detailBackStack.addLast(currentRoute);
              showGenre(genre.name, 0);
            }));
    list.setBackgroundColor(Color.TRANSPARENT);
    holder.removeAllViews();
    holder.addView(list, new LinearLayout.LayoutParams(-1, -1));
  }

  private void fillPlaylistCards(LinearLayout holder, List<Models.Playlist> playlists) {
    RecyclerView list = new RecyclerView(this);
    list.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
    list.setAdapter(new Ui.PlaylistAdapter(playlists, () -> {
      if (offlineMode) { Toast.makeText(this, "Reconnect to create a playlist.", Toast.LENGTH_SHORT).show(); return; }
      detailBackStack.addLast(currentRoute);
      showPlaylistEditor(null);
    }, playlist -> {
      detailBackStack.addLast(currentRoute);
      showPlaylist(playlist.id);
    }));
    holder.removeAllViews();
    holder.addView(list, new LinearLayout.LayoutParams(-1, -1));
  }

  private void cachePlaylistEntries(Models.Server active, List<Models.Playlist> playlists, int index) {
    if (destroyed || index >= playlists.size()) return;
    api.playlist(active, playlists.get(index).id, value -> {
      if (destroyed) return;
      offline.cachePlaylistEntries(active, (Models.Playlist) value);
      cachePlaylistEntries(active, playlists, index + 1);
    }, ignored -> { /* Preserve successfully cached entries if the server becomes unavailable. */ });
  }

  private void showPlaylists() {
    setScreen("playlists");
    currentRoute = new Route("playlists", null, 0);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(libraryHeading("Playlists", offlineMode ? "Cached playlists" : "Your collection"),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    List<Models.Playlist> cached = offline.cachedPlaylists(server());
    RecyclerView grid = grid();
    page.addView(grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(cached.size() + 1))));
    java.util.function.Consumer<List<Models.Playlist>> display = values -> {
      grid.setAdapter(new Ui.PlaylistAdapter(values, () -> {
        if (offlineMode) { Toast.makeText(this, "Reconnect to create a playlist.", Toast.LENGTH_SHORT).show(); return; }
        detailBackStack.addLast(currentRoute);
        showPlaylistEditor(null);
      }, playlist -> {
        detailBackStack.addLast(currentRoute);
        showPlaylist(playlist.id);
      }));
      setGridHeight(grid, values.size() + 1);
    };
    display.accept(cached);
    if (offlineMode) return;
    int g = guard();
    Models.Server active = server();
    track(api.playlists(active, ok(g, (List<Models.Playlist> values) -> {
      offline.cachePlaylists(active, values);
      display.accept(values);
      cachePlaylistEntries(active, values, 0);
    }), fail(g, page)));
  }

  private void showGenres(int pageNumber) {
    setScreen("genres");
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(
        libraryHeading("Genres", offlineMode ? "Downloaded music" : "Alphabetical collection"),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    ProgressBar loading = progress(page, "Opening the genre index...");
    java.util.function.Consumer<List<Models.Genre>> render =
        values -> {
          page.removeView(loading);
          List<Models.Genre> all = GenreRules.alphabetical(values);
          int lastPage = Math.max(0, (all.size() - 1) / LIBRARY_PAGE_SIZE);
          int selected = Math.max(0, Math.min(pageNumber, lastPage));
          currentRoute = new Route("genres", null, selected);
          int from = Math.min(all.size(), selected * LIBRARY_PAGE_SIZE);
          int to = Math.min(all.size(), from + LIBRARY_PAGE_SIZE);
          RecyclerView grid = grid();
          grid.setAdapter(
              new Ui.GenreAdapter(
                  new ArrayList<>(all.subList(from, to)),
                  genre -> {
                    detailBackStack.addLast(currentRoute);
                    showGenre(genre.name, 0);
                  }));
          page.addView(grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(to - from))));
          if (all.isEmpty() && offlineMode) page.addView(emptyOffline());
          addOfflinePagination(page, selected, lastPage, this::showGenres);
        };
    if (offlineMode) {
      render.accept(offline.genres(server()));
      return;
    }
    currentRoute = new Route("genres", null, Math.max(0, pageNumber));
    int g = guard();
    track(api.genres(server(), ok(g, render), fail(g, page)));
  }

  private void showGenre(String name, int pageNumber) {
    setScreen("genre");
    if (detailBackStack.isEmpty()) detailBackStack.addLast(new Route("genres", null, 0));
    int selected = Math.max(0, pageNumber);
    currentRoute = new Route("genre", name, selected);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(backButton(), new LinearLayout.LayoutParams(Ui.dp(this, 160), Ui.dp(this, 44)));
    LinearLayout hero = new LinearLayout(this);
    hero.setGravity(Gravity.CENTER_VERTICAL);
    TextView circle = Ui.weighted(this, GenreRules.initials(name), 25, Ui.INK, 700);
    circle.setGravity(Gravity.CENTER);
    circle.setBackground(Ui.background(GenreRules.color(name), 42, this));
    hero.addView(circle, new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84)));
    LinearLayout copy = column();
    copy.setPadding(Ui.dp(this, 20), 0, 0, 0);
    copy.addView(Ui.eyebrow(this, "Genre"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    copy.addView(Ui.heading(this, name, 44), new LinearLayout.LayoutParams(-1, Ui.dp(this, 52)));
    hero.addView(copy, new LinearLayout.LayoutParams(0, -1, 1));
    page.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 104)));

    Button playGenre = Ui.button(this, "Play genre", true);
    page.addView(playGenre, new LinearLayout.LayoutParams(Ui.dp(this, 200), Ui.dp(this, 48)));
    playGenre.setOnClickListener(v -> startGenre(name, playGenre));

    page.addView(Ui.heading(this, "Albums", 28), sectionTitleParams());
    ProgressBar albumLoading = progress(page, "Opening genre albums...");
    RecyclerView albumGrid = grid();
    page.addView(albumGrid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(0))));
    page.addView(Ui.heading(this, "Songs", 28), sectionTitleParams());
    ProgressBar songLoading = progress(page, "Opening genre songs...");
    RecyclerView songs = list();
    songs.setNestedScrollingEnabled(false);
    page.addView(songs, new LinearLayout.LayoutParams(-1, 0));
    LinearLayout controls = new LinearLayout(this);
    controls.setGravity(Gravity.CENTER);
    Button previous = Ui.button(this, "Previous", false), next = Ui.button(this, "Next", false);
    TextView number = Ui.text(this, "Page " + (selected + 1), 12, Ui.MUTED);
    number.setGravity(Gravity.CENTER);
    setPaginationEnabled(previous, selected > 0);
    setPaginationEnabled(next, false);
    previous.setOnClickListener(v -> showGenre(name, selected - 1));
    next.setOnClickListener(v -> showGenre(name, selected + 1));
    controls.addView(previous, new LinearLayout.LayoutParams(Ui.dp(this, 118), Ui.dp(this, 46)));
    controls.addView(number, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 46)));
    controls.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 105), Ui.dp(this, 46)));
    page.addView(controls, new LinearLayout.LayoutParams(-1, Ui.dp(this, 74)));

    boolean[] more = {false, false};
    Runnable updateNext = () -> setPaginationEnabled(next, more[0] || more[1]);
    java.util.function.Consumer<List<Models.Album>> renderAlbums =
        values -> {
          page.removeView(albumLoading);
          more[0] = values.size() > LIBRARY_PAGE_SIZE;
          int count = Math.min(LIBRARY_PAGE_SIZE, values.size());
          albumGrid.setAdapter(
              new Ui.CardAdapter<>(
                  new ArrayList<>(values.subList(0, count)),
                  images,
                  api,
                  server(),
                  false,
                  store.reducedArtwork(),
                  album -> {
                    detailBackStack.addLast(currentRoute);
                    showAlbum(album.id);
                  }));
          setGridHeight(albumGrid, count);
          updateNext.run();
        };
    java.util.function.Consumer<List<Models.Song>> renderSongs =
        values -> {
          page.removeView(songLoading);
          more[1] = values.size() > LIBRARY_PAGE_SIZE;
          int count = Math.min(LIBRARY_PAGE_SIZE, values.size());
          List<Models.Song> visible = new ArrayList<>(values.subList(0, count));
          songs.setAdapter(new Ui.SongAdapter(visible, this, null));
          setSongListHeight(songs, count);
          updateNext.run();
        };
    if (offlineMode) {
      List<Models.Album> albums = offline.albumsByGenre(server(), name);
      List<Models.Song> genreSongs = offline.songsByGenre(server(), name);
      int albumFrom = Math.min(albums.size(), selected * LIBRARY_PAGE_SIZE);
      int songFrom = Math.min(genreSongs.size(), selected * LIBRARY_PAGE_SIZE);
      renderAlbums.accept(
          albums.subList(albumFrom, Math.min(albums.size(), albumFrom + LIBRARY_PAGE_SIZE + 1)));
      renderSongs.accept(
          genreSongs.subList(songFrom, Math.min(genreSongs.size(), songFrom + LIBRARY_PAGE_SIZE + 1)));
      return;
    }
    int g = guard();
    track(
        api.albumsByGenre(
            server(),
            name,
            LIBRARY_PAGE_SIZE + 1,
            selected * LIBRARY_PAGE_SIZE,
            ok(g, renderAlbums),
            fail(g, page)));
    track(
        api.songsByGenre(
            server(),
            name,
            LIBRARY_PAGE_SIZE + 1,
            selected * LIBRARY_PAGE_SIZE,
            ok(g, renderSongs),
            fail(g, page)));
  }

  private void startGenre(String name, Button button) {
    int g = guard();
    Models.Server selectedServer = server();
    button.setEnabled(false);
    button.setText("Loading genre…");
    java.util.function.Consumer<List<Models.Album>> finish = albums -> {
      button.setEnabled(true);
      button.setText("Play genre");
      List<Models.Song> tracks = GenrePlayback.tracks(albums);
      if (tracks.isEmpty()) {
        Toast.makeText(this, "There are no playable songs in this genre.", Toast.LENGTH_LONG).show();
        return;
      }
      audiobookPlayer.stop();
      player.playGenre(tracks);
    };
    if (offlineMode) {
      ArrayList<Models.Album> albums = new ArrayList<>();
      for (Models.Album album : offline.albumsByGenre(selectedServer, name)) {
        Models.Album saved = offline.album(selectedServer, album.id);
        if (saved != null) albums.add(saved);
      }
      finish.accept(albums);
      return;
    }
    Subsonic.Failure failure = message -> runOnUiThread(() -> {
      if (g != generation) return;
      button.setEnabled(true);
      button.setText("Play genre");
      Toast.makeText(this, message + " Tap Play genre to retry.", Toast.LENGTH_LONG).show();
    });
    // Keep requests bounded and tied to this screen's cancellation generation.
    class Loader {
      final LinkedHashMap<String, Models.Album> albums = new LinkedHashMap<>();
      final ArrayList<Models.Album> details = new ArrayList<>();

      void page(int offset) {
        track(api.albumsByGenre(selectedServer, name, 200, offset,
            MainActivity.this.<List<Models.Album>>ok(g, values -> {
              for (Models.Album album : values) albums.putIfAbsent(album.id, album);
              if (values.size() == 200) page(offset + 200);
              else detail(new ArrayList<>(albums.values()), 0);
            }), failure));
      }

      void detail(List<Models.Album> source, int index) {
        if (index == source.size()) { finish.accept(details); return; }
        track(api.album(selectedServer, source.get(index).id,
            MainActivity.this.<Models.Album>ok(g, album -> {
              details.add(album);
              detail(source, index + 1);
            }), failure));
      }
    }
    new Loader().page(0);
  }

  private void showArtists(int pageNumber) {
    if (offlineMode) {
      showOfflineArtists(pageNumber);
      return;
    }
    setScreen("artists");
    int requestedPage = Math.max(0, pageNumber);
    currentRoute = new Route("artists", null, requestedPage);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    LinearLayout heading = libraryHeading("Artists", "0 in your collection");
    TextView count = (TextView) heading.findViewWithTag("count");
    EditText filter = filterInput("Filter artists");
    heading.addView(filter, new LinearLayout.LayoutParams(Ui.dp(this, 240), Ui.dp(this, 44)));
    page.addView(heading, new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    ProgressBar loading = progress(page, "Opening the artist index...");
    RecyclerView grid = grid();
    page.addView(grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(0))));
    LinearLayout controls = new LinearLayout(this);
    controls.setGravity(Gravity.CENTER);
    Button previous = Ui.button(this, "Previous", false), next = Ui.button(this, "Next", false);
    previous.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_chevron_left, 0, 0, 0);
    next.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_chevron_right, 0);
    setPaginationEnabled(previous, false);
    setPaginationEnabled(next, false);
    controls.addView(previous, new LinearLayout.LayoutParams(Ui.dp(this, 118), Ui.dp(this, 46)));
    TextView number = Ui.text(this, "Page " + (requestedPage + 1), 12, Ui.MUTED);
    number.setGravity(Gravity.CENTER);
    controls.addView(number, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 46)));
    controls.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 105), Ui.dp(this, 46)));
    LinearLayout.LayoutParams controlsParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 74));
    controlsParams.topMargin = Ui.dp(this, 28);
    page.addView(controls, controlsParams);
    int g = guard();
    musicArtists(
        g,
        (List<Models.Artist> all) -> {
                  loading.setVisibility(View.GONE);
                  count.setText(all.size() + " in your collection");
                  ArrayList<Models.Artist> filtered = new ArrayList<>(all);
                  int[] selectedPage = {
                    Math.min(requestedPage, Math.max(0, (filtered.size() - 1) / LIBRARY_PAGE_SIZE))
                  };
                  Ui.CardAdapter<Models.Artist> adapter =
                      new Ui.CardAdapter<>(
                          List.of(),
                          images,
                          api,
                          server(),
                          true,
                          store.reducedArtwork(),
                          a -> {
                            detailBackStack.addLast(currentRoute);
                            showArtist(a.id);
                          });
                  grid.setAdapter(adapter);
                  Runnable render =
                      () -> {
                        int lastPage = Math.max(0, (filtered.size() - 1) / LIBRARY_PAGE_SIZE);
                        selectedPage[0] = Math.max(0, Math.min(selectedPage[0], lastPage));
                        int from = Math.min(filtered.size(), selectedPage[0] * LIBRARY_PAGE_SIZE),
                            to = Math.min(filtered.size(), from + LIBRARY_PAGE_SIZE);
                        adapter.setItems(new ArrayList<>(filtered.subList(from, to)));
                        setGridHeight(grid, to - from);
                        number.setText("Page " + (selectedPage[0] + 1));
                        setPaginationEnabled(previous, selectedPage[0] > 0);
                        setPaginationEnabled(next, selectedPage[0] < lastPage);
                        loading.setVisibility(View.GONE);
                        grid.setVisibility(View.VISIBLE);
                        controls.setVisibility(View.VISIBLE);
                        filter.setEnabled(true);
                        currentRoute = new Route("artists", null, selectedPage[0]);
                      };
                  Runnable[] pending = {null};
                  previous.setOnClickListener(
                      v -> {
                        selectedPage[0]--;
                        render.run();
                        scroll.smoothScrollTo(0, 0);
                      });
                  next.setOnClickListener(
                      v -> {
                        if (pending[0] != null) return;
                        setPaginationEnabled(previous, false);
                        setPaginationEnabled(next, false);
                        filter.setEnabled(false);
                        grid.setVisibility(View.GONE);
                        controls.setVisibility(View.GONE);
                        loading.setContentDescription("Opening the next artist page...");
                        loading.setVisibility(View.VISIBLE);
                        scroll.scrollTo(0, 0);
                        pending[0] =
                            () -> {
                              if (g != generation) return;
                              selectedPage[0]++;
                              pending[0] = null;
                              render.run();
                            };
                        main.postDelayed(pending[0], ARTIST_PAGE_DELAY_MS);
                      });
                  filter.addTextChangedListener(
                      watcher(
                          () -> {
                            String q = filter.getText().toString().toLowerCase(Locale.ROOT);
                            filtered.clear();
                            for (Models.Artist a : all)
                              if (a.name.toLowerCase(Locale.ROOT).contains(q)) filtered.add(a);
                            selectedPage[0] = 0;
                            render.run();
                            scroll.smoothScrollTo(0, 0);
                          }));
                  render.run();
        },
        fail(g, page));
  }

  private void showAlbums(int pageNumber) {
    if (offlineMode) {
      showOfflineAlbums(pageNumber);
      return;
    }
    setScreen("albums");
    currentRoute = new Route("albums", null, pageNumber);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(
        libraryHeading("Albums", "Alphabetical collection"),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    ProgressBar loading = progress(page, "Opening the album shelves...");
    RecyclerView grid = grid();
    page.addView(grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(0))));
    LinearLayout controls = new LinearLayout(this);
    controls.setGravity(Gravity.CENTER);
    Button previous = Ui.button(this, "Previous", false), next = Ui.button(this, "Next", false);
    previous.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_chevron_left, 0, 0, 0);
    next.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_chevron_right, 0);
    setPaginationEnabled(previous, pageNumber > 0);
    setPaginationEnabled(next, false);
    controls.addView(previous, new LinearLayout.LayoutParams(Ui.dp(this, 118), Ui.dp(this, 46)));
    TextView number = Ui.text(this, "Page " + (pageNumber + 1), 12, Ui.MUTED);
    number.setGravity(Gravity.CENTER);
    controls.addView(number, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 46)));
    controls.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 105), Ui.dp(this, 46)));
    LinearLayout.LayoutParams controlsParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 74));
    controlsParams.topMargin = Ui.dp(this, 28);
    page.addView(controls, controlsParams);
    previous.setOnClickListener(v -> showAlbums(pageNumber - 1));
    next.setOnClickListener(v -> showAlbums(pageNumber + 1));
    int g = guard();
    track(
        api.albums(
            server(),
            "alphabeticalByName",
            LIBRARY_PAGE_SIZE + 1,
            pageNumber * LIBRARY_PAGE_SIZE,
            ok(
                g,
                (List<Models.Album> albums) -> {
                  page.removeView(loading);
                  int visibleCount = Math.min(LIBRARY_PAGE_SIZE, albums.size());
                  ArrayList<Models.Album> visible =
                      new ArrayList<>(albums.subList(0, visibleCount));
                  grid.setAdapter(
                      new Ui.CardAdapter<>(
                          visible,
                          images,
                          api,
                          server(),
                          false,
                          store.reducedArtwork(),
                          a -> {
                            detailBackStack.addLast(currentRoute);
                            showAlbum(a.id);
                          }));
                  setGridHeight(grid, visibleCount);
                  setPaginationEnabled(next, albums.size() > LIBRARY_PAGE_SIZE);
                }),
            fail(g, page)));
  }

  private LinearLayout libraryHeading(String title, String subtitle) {
    LinearLayout heading = new LinearLayout(this);
    heading.setGravity(Gravity.BOTTOM);
    heading.setPadding(0, 0, 0, Ui.dp(this, 14));
    heading.setBackground(Ui.bottomBorder(this));
    LinearLayout copy = column();
    copy.addView(Ui.eyebrow(this, "Library"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 20)));
    copy.addView(Ui.heading(this, title, 38), new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
    TextView count = Ui.text(this, subtitle, 13, Ui.MUTED);
    count.setTag("count");
    copy.addView(count, new LinearLayout.LayoutParams(-1, Ui.dp(this, 21)));
    heading.addView(copy, new LinearLayout.LayoutParams(0, -1, 1));
    return heading;
  }

  private void showOfflineArtists(int pageNumber) {
    setScreen("artists");
    cancelCalls();
    content.removeAllViews();
    List<Models.Artist> all = offline.artists(server());
    int lastPage = Math.max(0, (all.size() - 1) / LIBRARY_PAGE_SIZE);
    int selected = Math.max(0, Math.min(pageNumber, lastPage));
    currentRoute = new Route("artists", null, selected);
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(
        libraryHeading("Artists", all.size() + " with downloaded music"),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    int from = Math.min(all.size(), selected * LIBRARY_PAGE_SIZE),
        to = Math.min(all.size(), from + LIBRARY_PAGE_SIZE);
    RecyclerView grid = grid();
    grid.setAdapter(
        new Ui.CardAdapter<>(
            new ArrayList<>(all.subList(from, to)),
            images,
            api,
            server(),
            true,
            store.reducedArtwork(),
            a -> {
              detailBackStack.addLast(currentRoute);
              showArtist(a.id);
            }));
    page.addView(grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(to - from))));
    if (all.isEmpty()) page.addView(emptyOffline());
    addOfflinePagination(page, selected, lastPage, this::showOfflineArtists);
  }

  private void showOfflineAlbums(int pageNumber) {
    setScreen("albums");
    cancelCalls();
    content.removeAllViews();
    List<Models.Album> all = offline.albums(server());
    int lastPage = Math.max(0, (all.size() - 1) / LIBRARY_PAGE_SIZE);
    int selected = Math.max(0, Math.min(pageNumber, lastPage));
    currentRoute = new Route("albums", null, selected);
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(
        libraryHeading("Albums", all.size() + " downloaded or partial"),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    int from = Math.min(all.size(), selected * LIBRARY_PAGE_SIZE),
        to = Math.min(all.size(), from + LIBRARY_PAGE_SIZE);
    RecyclerView grid = grid();
    grid.setAdapter(
        new Ui.CardAdapter<>(
            new ArrayList<>(all.subList(from, to)),
            images,
            api,
            server(),
            false,
            store.reducedArtwork(),
            a -> {
              detailBackStack.addLast(currentRoute);
              showAlbum(a.id);
            }));
    page.addView(grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(to - from))));
    if (all.isEmpty()) page.addView(emptyOffline());
    addOfflinePagination(page, selected, lastPage, this::showOfflineAlbums);
  }

  private void addOfflinePagination(
      LinearLayout page, int selected, int lastPage, java.util.function.IntConsumer select) {
    if (lastPage == 0) return;
    LinearLayout controls = new LinearLayout(this);
    controls.setGravity(Gravity.CENTER);
    Button previous = Ui.button(this, "Previous", false), next = Ui.button(this, "Next", false);
    setPaginationEnabled(previous, selected > 0);
    setPaginationEnabled(next, selected < lastPage);
    previous.setOnClickListener(v -> select.accept(selected - 1));
    next.setOnClickListener(v -> select.accept(selected + 1));
    controls.addView(previous, new LinearLayout.LayoutParams(Ui.dp(this, 118), Ui.dp(this, 46)));
    TextView number = Ui.text(this, "Page " + (selected + 1), 12, Ui.MUTED);
    number.setGravity(Gravity.CENTER);
    controls.addView(number, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 46)));
    controls.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 105), Ui.dp(this, 46)));
    page.addView(controls, new LinearLayout.LayoutParams(-1, Ui.dp(this, 74)));
  }

  private View emptyOffline() {
    LinearLayout empty = column();
    empty.setGravity(Gravity.CENTER);
    TextView title = Ui.heading(this, "Nothing saved yet", 28);
    title.setGravity(Gravity.CENTER);
    empty.addView(title, new LinearLayout.LayoutParams(-1, Ui.dp(this, 42)));
    TextView copy =
        Ui.text(this, "Reconnect and use Save for offline on a song or album.", 13, Ui.MUTED);
    copy.setGravity(Gravity.CENTER);
    empty.addView(copy, new LinearLayout.LayoutParams(-1, Ui.dp(this, 30)));
    return empty;
  }

  private void showSearch() {
    currentRoute = new Route("search", null, 0);
    LinearLayout page = page(false);
    content.addView(page);
    LinearLayout box = new LinearLayout(this);
    box.setGravity(Gravity.CENTER_VERTICAL);
    box.setPadding(Ui.dp(this, 17), 0, Ui.dp(this, 5), 0);
    box.setBackground(
        Ui.background(Color.argb(250, 29, 29, 25), 8, Color.rgb(76, 73, 63), 1, this));
    box.setElevation(Ui.dp(this, 16));
    ImageView icon = new ImageView(this);
    icon.setImageResource(R.drawable.ic_search);
    icon.setColorFilter(Ui.GOLD);
    box.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
    EditText query = plainInput(musicMode() ? "Songs, albums, and artists" : "Titles and authors", 21);
    query.setContentDescription("Search your library");
    box.addView(query, new LinearLayout.LayoutParams(0, -1, 1));
    ImageButton clear = Ui.icon(this, R.drawable.ic_x, "Clear search");
    clear.setVisibility(View.GONE);
    box.addView(clear, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
    page.addView(box, new LinearLayout.LayoutParams(-1, Ui.dp(this, 52)));
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    showSearchPrompt(body);
    clear.setOnClickListener(v -> query.setText(""));
    Runnable[] pending = new Runnable[1];
    query.addTextChangedListener(
        watcher(
            () -> {
              if (pending[0] != null) main.removeCallbacks(pending[0]);
              String q = query.getText().toString().trim();
              clear.setVisibility(query.length() > 0 ? View.VISIBLE : View.GONE);
              if (q.length() < 2) {
                cancelCalls();
                body.removeAllViews();
                showSearchPrompt(body);
                return;
              }
              pending[0] = () -> searchNow(body, q);
              main.postDelayed(pending[0], 350);
            }));
    query.requestFocus();
  }

  private void showSearchPrompt(LinearLayout body) {
    LinearLayout prompt = column();
    prompt.setGravity(Gravity.CENTER);
    TextView mark = Ui.heading(this, "⌁", 70);
    mark.setTextColor(Ui.GOLD);
    mark.setRotation(-10);
    mark.setGravity(Gravity.CENTER);
    prompt.addView(mark, new LinearLayout.LayoutParams(-1, Ui.dp(this, 72)));
    TextView title = Ui.heading(this, "Find something worth hearing.", 38);
    title.setGravity(Gravity.CENTER);
    prompt.addView(title, new LinearLayout.LayoutParams(-1, Ui.dp(this, 50)));
    TextView copy =
        Ui.text(
            this,
            musicMode()
                ? "Search across your entire Navidrome library."
                : "Search your audiobook shelves.",
            14,
            Ui.MUTED);
    copy.setGravity(Gravity.CENTER);
    prompt.addView(copy, new LinearLayout.LayoutParams(-1, Ui.dp(this, 30)));
    body.addView(prompt, new LinearLayout.LayoutParams(-1, 0, 1));
  }

  private void searchNow(LinearLayout body, String query) {
    cancelCalls();
    body.removeAllViews();
    TextView loading = Ui.text(this, "Searching your shelves...", 14, Ui.MUTED);
    loading.setGravity(Gravity.CENTER);
    body.addView(loading, new LinearLayout.LayoutParams(-1, 0, 1));
    if (!musicMode()) {
      searchAudiobooksNow(body, query, 0);
      return;
    }
    if (offlineMode) {
      renderSearchResults(body, offline.search(server(), query));
      return;
    }
    int g = guard();
    Subsonic.SearchResult[] direct = {null};
    AtomicReference<List<Models.Genre>> matchedGenres = new AtomicReference<>(List.of());
    LinkedHashMap<String, List<Models.Album>> albumsByGenre = new LinkedHashMap<>();
    LinkedHashMap<String, List<Models.Song>> songsByGenre = new LinkedHashMap<>();
    Runnable render =
        () -> {
          if (direct[0] != null) {
            ArrayList<Models.Album> genreAlbums = new ArrayList<>();
            ArrayList<Models.Song> genreSongs = new ArrayList<>();
            for (Models.Genre genre : matchedGenres.get()) {
              genreAlbums.addAll(albumsByGenre.getOrDefault(genre.name, List.of()));
              genreSongs.addAll(songsByGenre.getOrDefault(genre.name, List.of()));
            }
            renderSearchResults(
                body, GenreRules.mergeSearch(direct[0], genreAlbums, genreSongs));
          }
        };
    track(
        api.search(
            server(),
            query,
            30,
            0,
            ok(
                g,
                (Subsonic.SearchResult r) -> {
                  filterMusicArtists(
                      g,
                      r.artists(),
                      musicArtists -> {
                        direct[0] = new Subsonic.SearchResult(musicArtists, r.albums(), r.songs());
                        render.run();
                      });
                }),
            message ->
                runOnUiThread(
                    () -> {
                      if (g == generation) {
                        body.removeAllViews();
                        body.addView(errorPanel(message, () -> searchNow(body, query)));
                      }
                    })));
    track(
        api.genres(
            server(),
            ok(
                g,
                (List<Models.Genre> genres) -> {
                  matchedGenres.set(GenreRules.matches(genres, query, 5));
                  for (Models.Genre genre : matchedGenres.get()) {
                    track(
                        api.albumsByGenre(
                            server(),
                            genre.name,
                            30,
                            0,
                            ok(
                                g,
                                (List<Models.Album> albums) -> {
                                  albumsByGenre.put(genre.name, albums);
                                  render.run();
                                }),
                            ignored -> {}));
                    track(
                        api.songsByGenre(
                            server(),
                            genre.name,
                            30,
                            0,
                            ok(
                                g,
                                (List<Models.Song> songs) -> {
                                  songsByGenre.put(genre.name, songs);
                                  render.run();
                                }),
                            ignored -> {}));
                  }
                }),
            ignored -> {}));
  }

  private void searchAudiobooksNow(LinearLayout body, String query, int pageNumber) {
    cancelCalls();
    body.removeAllViews();
    TextView loading = Ui.text(this, "Searching audiobook shelves...", 14, Ui.MUTED);
    loading.setGravity(Gravity.CENTER);
    body.addView(loading, new LinearLayout.LayoutParams(-1, 0, 1));
    int selected = Math.max(0, pageNumber), g = guard();
    track(
        api.searchAudiobooks(
            server(),
            query,
            LIBRARY_PAGE_SIZE + 1,
            selected * LIBRARY_PAGE_SIZE,
            ok(
                g,
                (List<Models.Album> values) -> {
                  body.removeAllViews();
                  if (values.isEmpty() && selected == 0) {
                    LinearLayout empty = column();
                    empty.setGravity(Gravity.CENTER);
                    TextView title = Ui.heading(this, "No matches", 28);
                    title.setGravity(Gravity.CENTER);
                    empty.addView(title);
                    body.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
                    return;
                  }
                  ScrollView scroll = scroll();
                  LinearLayout results = page(true);
                  scroll.addView(results);
                  int count = Math.min(LIBRARY_PAGE_SIZE, values.size());
                  results.addView(
                      Ui.heading(this, "Audiobooks", 28),
                      new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));
                  RecyclerView grid = grid();
                  grid.setAdapter(audiobookGridAdapter(values.subList(0, count)));
                  results.addView(
                      grid, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(count))));
                  addPagedBookControls(
                      results,
                      selected,
                      false,
                      p -> searchAudiobooksNow(body, query, p),
                      next -> next.accept(values.size() > LIBRARY_PAGE_SIZE));
                  body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
                }),
            message ->
                runOnUiThread(
                    () -> {
                      if (g == generation) {
                        body.removeAllViews();
                        body.addView(
                            errorPanel(message, () -> searchAudiobooksNow(body, query, selected)));
                      }
                    })));
  }

  private void renderSearchResults(LinearLayout body, Subsonic.SearchResult r) {
    body.removeAllViews();
    if (r.artists().isEmpty() && r.albums().isEmpty() && r.songs().isEmpty()) {
      LinearLayout empty = column();
      empty.setGravity(Gravity.CENTER);
      TextView h = Ui.heading(this, "No matches", 28);
      h.setGravity(Gravity.CENTER);
      empty.addView(h, new LinearLayout.LayoutParams(-1, Ui.dp(this, 45)));
      TextView p = Ui.text(this, "Try a different title, artist, or album.", 14, Ui.MUTED);
      p.setGravity(Gravity.CENTER);
      empty.addView(p);
      body.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
      return;
    }
    ScrollView scroll = scroll();
    LinearLayout results = column();
    results.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 80));
    scroll.addView(results);
    if (!r.artists().isEmpty()) resultCards(results, "Artists", r.artists(), true);
    if (!r.albums().isEmpty()) resultCards(results, "Albums", r.albums(), false);
    if (!r.songs().isEmpty()) {
      results.addView(
          Ui.heading(this, "Songs", 28), new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
      RecyclerView songs = list();
      songs.setNestedScrollingEnabled(false);
      songs.setAdapter(new Ui.SongAdapter(r.songs(), this, null));
       results.addView(songs, new LinearLayout.LayoutParams(-1, Ui.songListHeight(this, r.songs().size())));
    }
    body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
  }

  private <T> void resultCards(LinearLayout host, String title, List<T> data, boolean artist) {
    host.addView(Ui.heading(this, title, 28), new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
    RecyclerView row = new RecyclerView(this);
    row.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
    row.setAdapter(
        new Ui.CardAdapter<>(
            data,
            images,
            api,
            server(),
            artist,
            store.reducedArtwork(),
            x -> {
              detailBackStack.addLast(currentRoute);
              if (artist) showArtist(((Models.Artist) x).id);
              else showAlbum(((Models.Album) x).id);
            }));
    host.addView(row, new LinearLayout.LayoutParams(-1, Ui.dp(this, 174)));
  }

  private void showArtist(String id) {
    if (offlineMode) {
      showOfflineArtist(id);
      return;
    }
    setScreen("artist");
    if (detailBackStack.isEmpty()) detailBackStack.addLast(new Route("artists", null, 0));
    currentRoute = new Route("artist", id, 0);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(backButton());
    ProgressBar loading = progress(page, "Finding this artist...");
    int g = guard();
    track(
        api.artist(
            server(),
            id,
            ok(
                g,
                (Subsonic.ArtistResult result) -> {
                  page.removeView(loading);
                  LinearLayout hero = column();
                  hero.setGravity(Gravity.BOTTOM);
                  hero.setPadding(
                      Ui.dp(this, 44), Ui.dp(this, 18), Ui.dp(this, 44), Ui.dp(this, 24));
                  hero.setBackground(
                      new GradientDrawable(
                          GradientDrawable.Orientation.BL_TR,
                          new int[] {Color.argb(72, 183, 128, 55), Color.TRANSPARENT}));
                  hero.addView(
                      Ui.eyebrow(this, "Artist"),
                      new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
                  hero.addView(
                      Ui.heading(this, result.artist().name, 54),
                      new LinearLayout.LayoutParams(-1, Ui.dp(this, 58)));
                  TextView meta = Ui.text(this, result.albums().size() + " albums", 13, Ui.MUTED);
                  hero.addView(meta, new LinearLayout.LayoutParams(-1, Ui.dp(this, 24)));
                  page.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 150)));
                  if (!result.albums().isEmpty()) {
                    page.addView(Ui.heading(this, "Albums", 28), sectionTitleParams());
                    RecyclerView albumGrid = grid();
                    albumGrid.setAdapter(
                        new Ui.CardAdapter<>(
                            result.albums(),
                            images,
                            api,
                            server(),
                            false,
                            store.reducedArtwork(),
                            a -> {
                              detailBackStack.addLast(currentRoute);
                              showAlbum(a.id);
                            }));
                    page.addView(
                        albumGrid,
                        new LinearLayout.LayoutParams(
                            -1, Ui.dp(this, Ui.gridHeight(result.albums().size()))));
                  }
                  TextView appearsTitle = Ui.heading(this, "Appears on", 28);
                  appearsTitle.setVisibility(View.GONE);
                  page.addView(appearsTitle, sectionTitleParams());
                  RecyclerView appears = grid();
                  ArrayList<Models.Album> appearances = new ArrayList<>();
                  Ui.CardAdapter<Models.Album> appearanceAdapter =
                      new Ui.CardAdapter<>(
                          appearances,
                          images,
                          api,
                          server(),
                          false,
                          store.reducedArtwork(),
                          a -> {
                            detailBackStack.addLast(currentRoute);
                            showAlbum(a.id);
                          });
                  appears.setAdapter(appearanceAdapter);
                  appears.setVisibility(View.GONE);
                  page.addView(
                      appears, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(0))));
                  page.addView(Ui.heading(this, "Connected songs", 28), sectionTitleParams());
                  RecyclerView songs = list();
                  songs.setNestedScrollingEnabled(false);
                  ArrayList<Models.Song> found = new ArrayList<>();
                  Ui.SongAdapter adapter =
                      new Ui.SongAdapter(found, this, s -> connectedSubtitle(s, id));
                  songs.setAdapter(adapter);
                  page.addView(
                       songs, new LinearLayout.LayoutParams(-1, Ui.songListHeight(this, 0)));
                  Button more = Ui.button(this, "Load more connected songs", true);
                  LinearLayout.LayoutParams moreParams =
                      new LinearLayout.LayoutParams(-2, Ui.dp(this, 46));
                  moreParams.gravity = Gravity.CENTER;
                  moreParams.topMargin = Ui.dp(this, 20);
                  page.addView(more, moreParams);
                  int[] offset = {0};
                  boolean[] broad = {false};
                  Set<String> owned = new HashSet<>();
                  for (Models.Album album : result.albums()) owned.add(album.id);
                  more.setOnClickListener(
                      v ->
                          loadArtistSongs(
                              page,
                              result.artist().name,
                              id,
                              found,
                              adapter,
                              songs,
                              more,
                              offset,
                              broad,
                              owned,
                              appearances,
                              appearanceAdapter,
                              appearsTitle,
                              appears));
                  loadArtistSongs(
                      page,
                      result.artist().name,
                      id,
                      found,
                      adapter,
                      songs,
                      more,
                      offset,
                      broad,
                      owned,
                      appearances,
                      appearanceAdapter,
                      appearsTitle,
                      appears);
                }),
            fail(g, page)));
  }

  private void showOfflineArtist(String id) {
    setScreen("artist");
    if (detailBackStack.isEmpty()) detailBackStack.addLast(new Route("artists", null, 0));
    currentRoute = new Route("artist", id, 0);
    cancelCalls();
    content.removeAllViews();
    Subsonic.ArtistResult result = offline.artist(server(), id);
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    page.addView(backButton());
    if (result == null) {
      page.addView(emptyOffline());
      return;
    }
    LinearLayout hero = column();
    hero.setPadding(Ui.dp(this, 44), Ui.dp(this, 18), Ui.dp(this, 44), Ui.dp(this, 24));
    hero.addView(Ui.eyebrow(this, "Artist"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    hero.addView(
        Ui.heading(this, result.artist().name, 54),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 58)));
    hero.addView(
        Ui.text(this, result.albums().size() + " downloaded albums", 13, Ui.MUTED),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 24)));
    page.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 130)));
    RecyclerView albums = grid();
    albums.setAdapter(
        new Ui.CardAdapter<>(
            result.albums(),
            images,
            api,
            server(),
            false,
            store.reducedArtwork(),
            a -> {
              detailBackStack.addLast(currentRoute);
              showAlbum(a.id);
            }));
    page.addView(
        albums,
        new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.gridHeight(result.albums().size()))));
    ArrayList<Models.Song> songs = new ArrayList<>();
    for (Models.Song song : offline.songs(server()))
      if (id.equals(song.artistId) || ("name:" + song.artist).equals(id)) songs.add(song);
    if (!songs.isEmpty()) {
      page.addView(Ui.heading(this, "Downloaded songs", 28), sectionTitleParams());
      RecyclerView list = list();
      list.setNestedScrollingEnabled(false);
      list.setAdapter(new Ui.SongAdapter(songs, this, null));
      page.addView(
           list, new LinearLayout.LayoutParams(-1, Ui.songListHeight(this, songs.size())));
    }
  }

  private void loadArtistSongs(
      LinearLayout host,
      String name,
      String artistId,
      ArrayList<Models.Song> found,
      Ui.SongAdapter adapter,
      RecyclerView songs,
      Button more,
      int[] offset,
      boolean[] broad,
      Set<String> owned,
      ArrayList<Models.Album> appearances,
      Ui.CardAdapter<Models.Album> appearanceAdapter,
      View appearsTitle,
      RecyclerView appearsRow) {
    more.setEnabled(false);
    more.setText("Searching...");
    int g = guard();
    track(
        api.search(
            server(),
            broad[0] ? "" : name,
            Subsonic.ARTIST_SONG_PAGE,
            offset[0],
            ok(
                g,
                (Subsonic.SearchResult result) -> {
                  int scanned = result.songs().size();
                  Set<String> ids = new HashSet<>();
                  for (Models.Song s : found) ids.add(s.id);
                  for (Models.Song s : result.songs())
                    if (!ids.contains(s.id) && !roles(s, artistId).isEmpty()) {
                      found.add(s);
                      ids.add(s.id);
                    }
                  adapter.notifyDataSetChanged();
                  setSongListHeight(songs, found.size());
                  LinkedHashMap<String, Models.Album> derived = new LinkedHashMap<>();
                  for (Models.Song s : found)
                    if (!s.albumId.isEmpty() && !owned.contains(s.albumId))
                      derived.putIfAbsent(s.albumId, new Models.Album(songAlbumJson(s)));
                  appearances.clear();
                  appearances.addAll(derived.values());
                  appearanceAdapter.setItems(appearances);
                  appearsTitle.setVisibility(appearances.isEmpty() ? View.GONE : View.VISIBLE);
                  appearsRow.setVisibility(appearances.isEmpty() ? View.GONE : View.VISIBLE);
                  setGridHeight(appearsRow, appearances.size());
                  if (scanned == Subsonic.ARTIST_SONG_PAGE) {
                    offset[0] += Subsonic.ARTIST_SONG_PAGE;
                    more.setVisibility(View.VISIBLE);
                    more.setText("Load more connected songs");
                    more.setEnabled(true);
                  } else if (!broad[0] && found.isEmpty()) {
                    broad[0] = true;
                    offset[0] = 0;
                    more.setVisibility(View.VISIBLE);
                    more.setText("Find more credits");
                    more.setEnabled(true);
                  } else more.setVisibility(View.GONE);
                }),
            fail(g, host)));
  }

  private org.json.JSONObject songAlbumJson(Models.Song song) {
    org.json.JSONObject o = new org.json.JSONObject();
    try {
      o.put("id", song.albumId);
      o.put("name", song.album);
      o.put("artist", song.artist);
      o.put("artistId", song.artistId);
      o.put("coverArt", song.coverArt);
      o.put("year", song.year);
      o.put("genre", song.genre);
    } catch (org.json.JSONException ignored) {
    }
    return o;
  }

  private String roles(Models.Song song, String artistId) {
    ArrayList<String> roles = new ArrayList<>();
    if (artistId.equals(song.artistId)) roles.add("Primary artist");
    for (Models.Role r : song.roles)
      if (artistId.equals(r.artistId()) && !roles.contains(r.label())) roles.add(r.label());
    return String.join(" · ", roles);
  }

  private String connectedSubtitle(Models.Song song, String artistId) {
    String role = roles(song, artistId);
    return role.isEmpty() ? song.album : song.album + " · " + role;
  }

  private void showPlaylist(String id) {
    setScreen("playlist");
    if (detailBackStack.isEmpty()) detailBackStack.addLast(new Route("playlists", null, 0));
    currentRoute = new Route("playlist", id, 0);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    Button back = backButton();
    page.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 160), Ui.dp(this, 44)));
    if (offlineMode) {
      Models.Playlist cached = offline.cachedPlaylist(server(), id);
      if (cached != null) renderPlaylist(page, back, cached);
      else page.addView(errorPanel("This playlist has not been cached yet. Reconnect to open it.", null));
      return;
    }
    ProgressBar loading = progress(page, "Opening your playlist...");
    int g = guard();
    Models.Server active = server();
    track(api.playlist(active, id, ok(g, (Models.Playlist playlist) -> {
      offline.cachePlaylist(active, playlist);
      page.removeView(loading);
      renderPlaylist(page, back, playlist);
    }), message -> runOnUiThread(() -> {
      if (g != generation) return;
      page.removeView(loading);
      Models.Playlist cached = offline.cachedPlaylist(active, id);
      if (cached != null) renderPlaylist(page, back, cached);
      else page.addView(errorPanel(message, () -> showPlaylist(id)));
    })));
  }

  private void renderPlaylist(LinearLayout page, Button back, Models.Playlist playlist) {
    page.removeView(back);
    LinearLayout hero = new LinearLayout(this);
    hero.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout left = column();
    left.addView(back, new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));
    TextView circle = playlistCircle(playlist.name, 160);
    LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Ui.dp(this, 160), Ui.dp(this, 160));
    cp.topMargin = Ui.dp(this, 12);
    left.addView(circle, cp);
    hero.addView(left, new LinearLayout.LayoutParams(Ui.dp(this, 160), Ui.dp(this, 216)));
    LinearLayout copy = column();
    copy.setPadding(Ui.dp(this, 24), 0, 0, 0);
    copy.addView(Ui.eyebrow(this, "Playlist"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    TextView title = Ui.heading(this, playlist.name, 44);
    title.setMaxLines(2);
    copy.addView(title, new LinearLayout.LayoutParams(-1, 0, 1));
    List<Models.Song> available = offlineMode
        ? PlaylistRules.playableOffline(playlist.songs, song -> offline.savedFile(server(), song.id) != null)
        : playlist.songs;
    String metadata = playlist.songs.size() + (playlist.songs.size() == 1 ? " song" : " songs")
        + (playlist.duration > 0 ? " · " + Format.time(playlist.duration) : "")
        + (offlineMode ? " · " + available.size() + " downloaded" : "");
    copy.addView(Ui.text(this, metadata, 13, Ui.MUTED), new LinearLayout.LayoutParams(-1, Ui.dp(this, 27)));
    LinearLayout actions = new LinearLayout(this);
    Button playAll = Ui.button(this, "Play playlist", true);
    playAll.setEnabled(!available.isEmpty());
    playAll.setOnClickListener(v -> play(available, 0));
    actions.addView(playAll, new LinearLayout.LayoutParams(Ui.dp(this, 156), Ui.dp(this, 42)));
    if (!offlineMode && !playlist.readonly) {
      Button edit = Ui.button(this, "Edit", false);
      LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(Ui.dp(this, 90), Ui.dp(this, 42));
      ep.leftMargin = Ui.dp(this, 12);
      actions.addView(edit, ep);
      edit.setOnClickListener(v -> showPlaylistEditor(playlist.id));
    }
    copy.addView(actions, new LinearLayout.LayoutParams(-1, Ui.dp(this, 42)));
    hero.addView(copy, new LinearLayout.LayoutParams(0, Ui.dp(this, 216), 1));
    page.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 229)));
    if (!playlist.entriesCached) page.addView(Ui.text(this, "Playlist songs are not available offline yet.", 13, Ui.MUTED));
    RecyclerView list = list();
    list.setNestedScrollingEnabled(false);
    list.setAdapter(new Ui.SongAdapter(available, this, null));
    page.addView(list, new LinearLayout.LayoutParams(-1, Ui.songListHeight(this, available.size())));
    if (offlineMode && available.isEmpty())
      page.addView(Ui.text(this, "No songs from this playlist are downloaded.", 13, Ui.MUTED));
  }

  private TextView playlistCircle(String name, int size) {
    TextView circle = Ui.weighted(this, PlaylistRules.initials(name), size / 3, Ui.INK, 700);
    circle.setGravity(Gravity.CENTER);
    circle.setBackground(Ui.background(GenreRules.color(name), size / 2f, this));
    circle.setContentDescription("Playlist " + name);
    return circle;
  }

  private record PlaylistChange(String name, Models.Song add, Integer remove) {}

  private static final class PlaylistEdit {
    String id, savedName;
    Models.Playlist playlist;
    final ArrayDeque<PlaylistChange> changes = new ArrayDeque<>();
    List<Models.Song> results = List.of();
    boolean working, done, deleting, searchLoaded;
    int searchRevision;
    Runnable nameTimer, searchTimer;
    Subsonic.Call searchCall;
    EditText nameInput, searchInput;
    TextView circle, status, count;
    Button doneButton, deleteButton;
    LinearLayout songsHost;
    AlertDialog deleteDialog;

    PlaylistEdit(String id, Models.Playlist playlist) {
      this.id = id;
      this.playlist = playlist;
      savedName = playlist == null ? "" : playlist.name;
    }

    List<Models.Song> songs() { return playlist == null ? List.of() : playlist.songs; }
  }

  private void showPlaylistEditor(String id) {
    if (offlineMode) {
      Toast.makeText(this, "Reconnect to edit playlists.", Toast.LENGTH_SHORT).show();
      if (id != null) showPlaylist(id);
      else showPlaylists();
      return;
    }
    if (playlistEdit != null) {
      if (playlistEdit.nameTimer != null) main.removeCallbacks(playlistEdit.nameTimer);
      if (playlistEdit.searchTimer != null) main.removeCallbacks(playlistEdit.searchTimer);
      if (playlistEdit.searchCall != null) playlistEdit.searchCall.cancel();
      playlistEdit = null;
    }
    setScreen(id == null ? "playlistNew" : "playlistEdit");
    currentRoute = new Route(screen, id, 0);
    cancelCalls();
    content.removeAllViews();
    if (id == null) {
      playlistEdit = new PlaylistEdit(null, null);
      renderPlaylistEditor(playlistEdit);
      return;
    }
    LinearLayout page = page(true);
    content.addView(page);
    ProgressBar loading = progress(page, "Opening playlist editor...");
    int g = guard();
    Models.Server active = server();
    track(api.playlist(active, id, ok(g, (Models.Playlist value) -> {
      if (value.readonly) { page.removeView(loading); page.addView(errorPanel("This playlist cannot be edited.", null)); return; }
      offline.cachePlaylist(active, value);
      content.removeAllViews();
      playlistEdit = new PlaylistEdit(id, value);
      renderPlaylistEditor(playlistEdit);
    }), fail(g, page)));
  }

  private void renderPlaylistEditor(PlaylistEdit state) {
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    LinearLayout toolbar = new LinearLayout(this);
    toolbar.setGravity(Gravity.CENTER_VERTICAL);
    state.doneButton = Ui.button(this, state.id == null ? "Back" : "Done", false);
    state.doneButton.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_chevron_left, 0, 0, 0);
    state.doneButton.setContentDescription(state.id == null ? "Back" : "Done");
    state.doneButton.setOnClickListener(v -> finishPlaylistEdit());
    toolbar.addView(state.doneButton, new LinearLayout.LayoutParams(Ui.dp(this, 125), Ui.dp(this, 44)));
    toolbar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
    state.deleteButton = Ui.button(this, "Delete", false);
    state.deleteButton.setTextColor(Ui.DANGER);
    state.deleteButton.setVisibility(state.id == null ? View.GONE : View.VISIBLE);
    state.deleteButton.setOnClickListener(v -> confirmDeletePlaylist(state));
    toolbar.addView(state.deleteButton, new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 42)));
    page.addView(toolbar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));

    LinearLayout hero = new LinearLayout(this);
    hero.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 120));
    hp.bottomMargin = Ui.dp(this, 14);
    state.circle = playlistCircle(state.savedName, 100);
    hero.addView(state.circle, new LinearLayout.LayoutParams(Ui.dp(this, 100), Ui.dp(this, 100)));
    LinearLayout info = column();
    info.setPadding(Ui.dp(this, 22), 0, 0, 0);
    state.nameInput = input("Name your playlist");
    state.nameInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(22));
    state.nameInput.setContentDescription("Playlist name");
    state.nameInput.setText(state.savedName);
    info.addView(state.nameInput, new LinearLayout.LayoutParams(-1, Ui.dp(this, 52)));
    state.status = Ui.text(this, state.id == null ? "Your playlist saves automatically" : "Saved to your library", 13, Ui.MUTED);
    info.addView(state.status, new LinearLayout.LayoutParams(-1, Ui.dp(this, 21)));
    state.count = Ui.text(this, songCount(state.songs().size()), 13, Ui.INK);
    info.addView(state.count, new LinearLayout.LayoutParams(-1, Ui.dp(this, 21)));
    hero.addView(info, new LinearLayout.LayoutParams(0, -1, 1));
    page.addView(hero, hp);

    state.searchInput = filterInput("Search songs");
    page.addView(state.searchInput, new LinearLayout.LayoutParams(-1, Ui.dp(this, 52)));
    state.songsHost = column();
    page.addView(state.songsHost);
    renderEditorSongs(state);
    state.nameInput.addTextChangedListener(watcher(() -> {
      if (playlistEdit != state) return;
      String name = state.nameInput.getText().toString();
      state.circle.setText(PlaylistRules.initials(name));
      state.circle.setBackground(Ui.background(GenreRules.color(name), 50, this));
      if (state.nameTimer != null) main.removeCallbacks(state.nameTimer);
      state.nameTimer = () -> queuePlaylistName(state);
      main.postDelayed(state.nameTimer, 500);
    }));
    state.nameInput.setOnFocusChangeListener((v, focused) -> {
      if (!focused && playlistEdit == state && !state.deleting) queuePlaylistName(state);
    });
    state.searchInput.addTextChangedListener(watcher(() -> searchPlaylistSongs(state)));
  }

  private String songCount(int count) { return count + (count == 1 ? " song" : " songs"); }

  private void searchPlaylistSongs(PlaylistEdit state) {
    if (state.searchTimer != null) main.removeCallbacks(state.searchTimer);
    if (state.searchCall != null) state.searchCall.cancel();
    int revision = ++state.searchRevision;
    String query = state.searchInput.getText().toString().trim();
    state.results = List.of();
    state.searchLoaded = false;
    renderEditorSongs(state);
    if (query.length() < 2) return;
    state.searchTimer = () -> {
      Models.Server active = server();
      state.searchCall = api.searchSongs(active, query, value -> runOnUiThread(() -> {
        if (playlistEdit != state || revision != state.searchRevision) return;
        state.results = (List<Models.Song>) value;
        state.searchLoaded = true;
        renderEditorSongs(state);
      }), message -> runOnUiThread(() -> {
        if (playlistEdit == state && revision == state.searchRevision) {
          state.searchLoaded = true;
          state.status.setText(message);
          renderEditorSongs(state);
        }
      }));
    };
    main.postDelayed(state.searchTimer, 350);
  }

  private void renderEditorSongs(PlaylistEdit state) {
    if (state.songsHost == null) return;
    state.songsHost.removeAllViews();
    String query = state.searchInput == null ? "" : state.searchInput.getText().toString().trim();
    if (query.isEmpty()) {
      state.songsHost.addView(Ui.weighted(this, "Current playlist", 13, Ui.MUTED, 600), spaced(38, 14));
      if (state.songs().isEmpty()) state.songsHost.addView(Ui.text(this, "Search for songs above to start your playlist.", 13, Ui.MUTED));
      for (int i = 0; i < state.songs().size(); i++) {
        int index = i;
        Models.Song song = state.songs().get(i);
        LinearLayout row = playlistSongRow(song, String.valueOf(i + 1));
        ImageButton remove = Ui.icon(this, R.drawable.ic_trash, "Remove occurrence " + (i + 1) + " of " + song.title);
        remove.setOnClickListener(v -> {
          if (!state.working) {
            state.changes.addLast(new PlaylistChange(null, null, index));
            runPlaylistChanges(state);
          }
        });
        row.addView(remove, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 48)));
        state.songsHost.addView(row, new LinearLayout.LayoutParams(-1, Ui.dp(this, 54)));
        state.songsHost.addView(Ui.divider(this), new LinearLayout.LayoutParams(-1, Ui.dp(this, 1)));
      }
    } else {
      if (query.length() < 2) state.songsHost.addView(Ui.text(this, "Type at least two characters to search.", 13, Ui.MUTED), spaced(36, 12));
      else if (state.results.isEmpty()) state.songsHost.addView(Ui.text(this, state.searchLoaded ? "No songs found." : "Searching songs...", 13, Ui.MUTED), spaced(36, 12));
      for (Models.Song song : state.results) {
        LinearLayout row = playlistSongRow(song, "");
        boolean present = state.songs().stream().anyMatch(item -> item.id.equals(song.id));
        TextView check = Ui.weighted(this, present ? "✓" : "+", 22, Ui.GOLD, 600);
        check.setGravity(Gravity.CENTER);
        row.addView(check, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        row.setContentDescription("Add " + song.title + " to playlist" + (present ? ", in playlist" : ""));
        row.setOnClickListener(v -> {
          if (state.nameInput.getText().toString().trim().isEmpty()) {
            state.status.setText("Name your playlist before adding songs.");
            return;
          }
          queuePlaylistName(state);
          state.changes.addLast(new PlaylistChange(null, song, null));
          runPlaylistChanges(state);
        });
        state.songsHost.addView(row, new LinearLayout.LayoutParams(-1, Ui.dp(this, 54)));
        state.songsHost.addView(Ui.divider(this), new LinearLayout.LayoutParams(-1, Ui.dp(this, 1)));
      }
    }
  }

  private LinearLayout playlistSongRow(Models.Song song, String number) {
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    TextView position = Ui.text(this, number, 12, Ui.QUIET);
    position.setGravity(Gravity.CENTER);
    row.addView(position, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 52)));
    LinearLayout copy = column();
    copy.setGravity(Gravity.CENTER_VERTICAL);
    TextView title = Ui.weighted(this, song.title, 14, Ui.INK, 600);
    title.setSingleLine();
    TextView subtitle = Ui.text(this, song.artist, 12, Ui.MUTED);
    subtitle.setSingleLine();
    copy.addView(title, new LinearLayout.LayoutParams(-1, Ui.dp(this, 19)));
    copy.addView(subtitle, new LinearLayout.LayoutParams(-1, Ui.dp(this, 17)));
    row.addView(copy, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1));
    return row;
  }

  private void queuePlaylistName(PlaylistEdit state) {
    if (playlistEdit != state || state.deleting) return;
    if (state.nameTimer != null) main.removeCallbacks(state.nameTimer);
    String name = state.nameInput.getText().toString().trim();
    if (name.isEmpty()) return;
    PlaylistChange last = state.changes.peekLast();
    if (name.equals(state.savedName) || (last != null && name.equals(last.name()))) return;
    state.changes.addLast(new PlaylistChange(name, null, null));
    runPlaylistChanges(state);
  }

  private void runPlaylistChanges(PlaylistEdit state) {
    if (playlistEdit != state || state.working) return;
    PlaylistChange change = state.changes.pollFirst();
    if (change == null) {
      state.status.setText(state.id == null ? "Your playlist saves automatically" : "Saved to your library");
      if (state.deleting) deletePlaylistNow(state);
      else if (state.done) exitPlaylistEditor(state);
      return;
    }
    if (state.id == null && change.name() == null) {
      String name = state.nameInput.getText().toString().trim();
      if (name.isEmpty()) { state.status.setText("Name your playlist before adding songs."); return; }
      state.changes.addFirst(change);
      change = new PlaylistChange(name, null, null);
    }
    state.working = true;
    state.status.setText("Saving…");
    int g = guard();
    Models.Server active = server();
    PlaylistChange action = change;
    Subsonic.Success<Object> success = result -> runOnUiThread(() -> {
      if (playlistEdit != state || g != generation) return;
      if (state.id == null) {
        state.playlist = (Models.Playlist) result;
        state.id = state.playlist.id;
        currentRoute = new Route("playlistEdit", state.id, 0);
        setScreen("playlistEdit");
        state.doneButton.setText("Done");
        state.doneButton.setContentDescription("Done");
        state.deleteButton.setVisibility(View.VISIBLE);
      } else {
        state.playlist = PlaylistRules.appliedChange(state.playlist, action.name(), action.add(), action.remove());
      }
      if (action.name() != null) state.savedName = action.name();
      offline.cachePlaylist(active, state.playlist);
      state.count.setText(songCount(state.songs().size()));
      state.working = false;
      renderEditorSongs(state);
      if (!state.nameInput.getText().toString().trim().equals(state.savedName) && !state.deleting)
        queuePlaylistName(state);
      runPlaylistChanges(state);
    });
    Subsonic.Failure failure = message -> runOnUiThread(() -> {
      if (playlistEdit != state || g != generation) return;
      state.working = false;
      state.done = false;
      state.deleting = false;
      state.changes.clear();
      state.status.setText(message);
      if (state.deleteDialog != null && state.deleteDialog.isShowing()) {
        state.deleteDialog.setMessage(message);
        state.deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
      }
    });
    if (state.id == null)
      track(api.createPlaylist(active, action.name(), success, failure));
    else track(api.updatePlaylist(active, state.id, action.name(),
        action.add() == null ? List.of() : List.of(action.add().id),
        action.remove() == null ? List.of() : List.of(action.remove()), success, failure));
  }

  private void finishPlaylistEdit() {
    PlaylistEdit state = playlistEdit;
    if (state == null) {
      if (currentRoute.id() != null) showPlaylist(currentRoute.id());
      else navigate(detailBackStack.isEmpty() ? new Route("playlists", null, 0) : detailBackStack.removeLast());
      return;
    }
    queuePlaylistName(state);
    state.done = true;
    runPlaylistChanges(state);
  }

  private void exitPlaylistEditor(PlaylistEdit state) {
    if (state.nameTimer != null) main.removeCallbacks(state.nameTimer);
    if (state.searchTimer != null) main.removeCallbacks(state.searchTimer);
    if (state.searchCall != null) state.searchCall.cancel();
    playlistEdit = null;
    if (state.id == null) navigate(detailBackStack.isEmpty() ? new Route("playlists", null, 0) : detailBackStack.removeLast());
    else showPlaylist(state.id);
  }

  private void confirmDeletePlaylist(PlaylistEdit state) {
    if (state.id == null || state.deleting) return;
    queuePlaylistName(state);
    AlertDialog dialog = new AlertDialog.Builder(this)
        .setTitle("Delete playlist?")
        .setMessage("Delete “" + state.nameInput.getText() + "” from your library? This cannot be undone.")
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Delete playlist", null).create();
    state.deleteDialog = dialog;
    dialog.setOnShowListener(ignored -> {
      if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Ui.SURFACE));
      TextView message = dialog.findViewById(android.R.id.message);
      if (message != null) message.setTextColor(Ui.MUTED);
      dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Ui.MUTED);
      Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
      confirm.setTextColor(Ui.DANGER);
      confirm.setOnClickListener(v -> {
        if (state.deleting) return;
        state.deleting = true;
        confirm.setEnabled(false);
        runPlaylistChanges(state);
      });
    });
    dialog.show();
  }

  private void deletePlaylistNow(PlaylistEdit state) {
    if (state.id == null) return;
    state.working = true;
    int g = guard();
    Models.Server active = server();
    track(api.deletePlaylist(active, state.id, ignored -> runOnUiThread(() -> {
      if (playlistEdit != state || g != generation) return;
      offline.removePlaylist(active, state.id);
      if (state.deleteDialog != null) state.deleteDialog.dismiss();
      playlistEdit = null;
      detailBackStack.clear();
      showPlaylists();
    }), message -> runOnUiThread(() -> {
      if (playlistEdit != state || g != generation) return;
      state.working = false;
      state.deleting = false;
      if (state.deleteDialog != null) {
        state.deleteDialog.setMessage(message);
        state.deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
      }
    })));
  }

  private void showPlaylistPicker(Models.Song song) {
    if (offlineMode || !musicMode()) {
      Toast.makeText(this, "Reconnect to add songs to playlists.", Toast.LENGTH_SHORT).show();
      return;
    }
    Models.Server active = server();
    LinearLayout body = column();
    body.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 12));
    EditText filter = filterInput("Find a playlist");
    body.addView(filter, new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));
    TextView status = Ui.text(this, "Loading playlists...", 12, Ui.MUTED);
    body.addView(status, spaced(32, 4));
    ScrollView scroll = scroll();
    LinearLayout results = column();
    scroll.addView(results);
    body.addView(scroll, new LinearLayout.LayoutParams(-1, Ui.dp(this, 260)));
    AlertDialog dialog = new AlertDialog.Builder(this)
        .setTitle("Add to playlist")
        .setView(body)
        .setNegativeButton("Close", null).create();
    dialog.setOnShowListener(ignored -> {
      if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Ui.SURFACE));
      dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Ui.MUTED);
    });
    List<Models.Playlist>[] values = new List[] {offline.cachedPlaylists(active)};
    Runnable render = () -> {
      results.removeAllViews();
      String search = filter.getText().toString().trim().toLowerCase(Locale.ROOT);
      int matches = 0;
      for (Models.Playlist playlist : values[0]) {
        if (playlist.readonly || !playlist.name.toLowerCase(Locale.ROOT).contains(search)) continue;
        matches++;
        TextView item = Ui.weighted(this, playlist.name + " · " + songCount(playlist.songCount), 14, Ui.INK, 600);
        item.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        item.setBackground(Ui.ripple(this, Color.TRANSPARENT, 6, Ui.LINE));
        item.setOnClickListener(v -> {
          item.setEnabled(false);
          status.setText("Adding to " + playlist.name + "...");
          api.updatePlaylist(active, playlist.id, null, List.of(song.id), List.of(), ignored -> {
            api.playlist(active, playlist.id, detail -> {
              offline.cachePlaylist(active, (Models.Playlist) detail);
              runOnUiThread(() -> {
                if (!dialog.isShowing()) return;
                status.setText("Added to " + playlist.name);
                item.setEnabled(true);
              });
            }, message -> runOnUiThread(() -> {
              if (dialog.isShowing()) { status.setText("Added, but could not refresh: " + message); item.setEnabled(true); }
            }));
          }, message -> runOnUiThread(() -> {
            if (dialog.isShowing()) { status.setText(message); item.setEnabled(true); }
          }));
        });
        results.addView(item, new LinearLayout.LayoutParams(-1, Ui.dp(this, 50)));
      }
      if (matches == 0) results.addView(Ui.text(this, "No matching editable playlists.", 13, Ui.MUTED));
    };
    filter.addTextChangedListener(watcher(render));
    render.run();
    dialog.show();
    api.playlists(active, found -> runOnUiThread(() -> {
      if (!dialog.isShowing()) return;
      values[0] = (List<Models.Playlist>) found;
      offline.cachePlaylists(active, values[0]);
      status.setText("Select a playlist to add this song.");
      render.run();
    }), message -> runOnUiThread(() -> {
      if (dialog.isShowing()) status.setText(message);
    }));
  }

  private void showAlbum(String id) {
    setScreen("album");
    if (detailBackStack.isEmpty()) detailBackStack.addLast(new Route("albums", null, 0));
    currentRoute = new Route("album", id, 0);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    Button back = backButton();
    page.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 160), Ui.dp(this, 44)));
    ProgressBar loading = progress(page, "Taking this album off the shelf...");
    if (offlineMode) {
      Models.Album album = offline.album(server(), id);
      if (album == null) {
        page.removeView(loading);
        page.addView(emptyOffline());
      } else renderAlbum(page, back, loading, album);
      return;
    }
    int g = guard();
    track(
        api.album(
            server(),
            id,
            ok(g, (Models.Album album) -> renderAlbum(page, back, loading, album)),
            fail(g, page)));
  }

  private void showAudiobook(String id) {
    displayedAudiobook = null;
    displayedAudiobookProgress = null;
    audiobookChapterIndicators.clear();
    audiobookChapterPosition = null;
    audiobookSeeking = false;
    if (audiobookPlayer.book() != null && !audiobookPlayer.hasBook(server(), id))
      audiobookPlayer.stop();
    setScreen("audiobook");
    if (detailBackStack.isEmpty()) detailBackStack.addLast(new Route("bookAlbums", null, 0));
    currentRoute = new Route("audiobook", id, 0);
    cancelCalls();
    content.removeAllViews();
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    FrameLayout heading = new FrameLayout(this);
    int clockSize = nowPlayingClockSize();
    int clockHeight = clockSize > 0 ? clockSize + 20 : 44;
    heading.addView(
        playbackClock(clockSize > 0 ? clockSize : 25),
        new FrameLayout.LayoutParams(-1, Ui.dp(this, clockHeight), Gravity.TOP));
    heading.addView(
        backButton(),
        new FrameLayout.LayoutParams(Ui.dp(this, 160), Ui.dp(this, 44), Gravity.START | Gravity.TOP));
    page.addView(heading, new LinearLayout.LayoutParams(-1, Ui.dp(this, clockHeight)));
    ProgressBar loading = progress(page, "Taking this audiobook off the shelf...");
    AtomicReference<Models.Album> book = new AtomicReference<>();
    AtomicReference<Models.AudiobookProgress> progress = new AtomicReference<>();
    Runnable render =
        () -> {
          if (book.get() != null && progress.get() != null)
            renderAudiobook(page, loading, book.get(), progress.get());
        };
    int g = guard();
    track(
        api.audiobook(
            server(),
            id,
            ok(
                g,
                (Models.Album value) -> {
                  book.set(value);
                  render.run();
                }),
            fail(g, page)));
    track(
        api.audiobookProgress(
            server(),
            id,
            ok(
                g,
                (Models.AudiobookProgress value) -> {
                  progress.set(value);
                  render.run();
                }),
            ignored ->
                runOnUiThread(
                    () -> {
                      if (g == generation) {
                        progress.set(new Models.AudiobookProgress(id, "", 0, false));
                        render.run();
                      }
                    })));
  }

  private void renderAudiobook(
      LinearLayout page,
      View loading,
      Models.Album book,
      Models.AudiobookProgress savedProgress) {
    page.removeView(loading);
    LinearLayout hero = new LinearLayout(this);
    hero.setGravity(Gravity.TOP);
    Ui.ArtworkView art = new Ui.ArtworkView(this, false);
    art.setContentDescription(book.name + " cover");
    images.load(
        art,
        api.artwork(server(), book.coverArt, store.reducedArtwork() ? 320 : 512),
        store.reducedArtwork() ? 320 : 512);
    hero.addView(art, new LinearLayout.LayoutParams(Ui.dp(this, 130), Ui.dp(this, 130)));
    LinearLayout copy = column();
    copy.setPadding(Ui.dp(this, 25), 0, 0, 0);
    copy.addView(Ui.eyebrow(this, "Audiobook"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    TextView title = Ui.heading(this, book.name, 43);
    title.setSingleLine(true);
    title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
    title.setMarqueeRepeatLimit(-1);
    title.setHorizontallyScrolling(true);
    title.setSelected(true);
    copy.addView(title, new LinearLayout.LayoutParams(-1, Ui.dp(this, 55)));
    TextView author = Ui.weighted(this, book.artist, 14, Ui.GOLD, 600);
    author.setOnClickListener(
        v -> {
          if (!book.artistId.isEmpty()) {
            detailBackStack.addLast(currentRoute);
            showAudiobookAuthor(book.artistId, 0);
          }
        });
    copy.addView(author, new LinearLayout.LayoutParams(-1, Ui.dp(this, 27)));
    copy.addView(
        Ui.text(
            this,
            book.navigation().size()
                + (book.navigation().size() == 1 ? " chapter" : " chapters")
                + (book.duration > 0 ? " · " + Format.time(book.duration) : ""),
            13,
            Ui.MUTED),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 24)));
    hero.addView(copy, new LinearLayout.LayoutParams(0, Ui.dp(this, 130), 1));
    page.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(this, 145)));

    LinearLayout playerCard = column();
    playerCard.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));
    playerCard.setBackground(Ui.background(Ui.SURFACE, 9, Ui.LINE, 1, this));
    audiobookChapter = Ui.weighted(this, "Ready to listen", 15, Ui.INK, 600);
    audiobookChapter.setSingleLine();
    playerCard.addView(audiobookChapter, new LinearLayout.LayoutParams(-1, Ui.dp(this, 24)));
    audiobookSeek = new SeekBar(this);
    audiobookSeek.setProgressTintList(ColorStateList.valueOf(Ui.GOLD));
    audiobookSeek.setThumbTintList(ColorStateList.valueOf(Ui.GOLD));
    audiobookSeek.setContentDescription("Chapter position");
    ChapterPosition[] seekWindow = {null};
    audiobookSeek.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
            if (fromUser && !audiobookSeeking && audiobookPageIsActive() && audiobookChapterPosition != null)
              audiobookPlayer.seekTo(audiobookChapterPosition.filePosition(value));
          }

          public void onStartTrackingTouch(SeekBar bar) {
            audiobookSeeking = true;
            seekWindow[0] = audiobookChapterPosition;
          }

          public void onStopTrackingTouch(SeekBar bar) {
            audiobookSeeking = false;
            if (audiobookPageIsActive() && seekWindow[0] != null)
              audiobookPlayer.seekTo(seekWindow[0].filePosition(bar.getProgress()));
            refreshAudiobookPlayer();
          }
        });
    playerCard.addView(audiobookSeek, new LinearLayout.LayoutParams(-1, Ui.dp(this, 30)));
    LinearLayout times = new LinearLayout(this);
    audiobookTime = Ui.text(this, "0:00", 11, Ui.QUIET);
    audiobookRemaining = Ui.text(this, "-0:00", 11, Ui.QUIET);
    audiobookRemaining.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    times.addView(audiobookTime, new LinearLayout.LayoutParams(0, Ui.dp(this, 18), 1));
    times.addView(audiobookRemaining, new LinearLayout.LayoutParams(0, Ui.dp(this, 18), 1));
    playerCard.addView(times);
    LinearLayout transport = new LinearLayout(this);
    transport.setGravity(Gravity.CENTER);
    Button previous = Ui.button(this, "Previous", false);
    audiobookPrevious = previous;
    previous.setOnClickListener(v -> audiobookPlayer.previous());
    transport.addView(previous, new LinearLayout.LayoutParams(Ui.dp(this, 105), Ui.dp(this, 44)));
    Button backTen = Ui.button(this, "-10 sec", false);
    audiobookBackTen = backTen;
    backTen.setOnClickListener(v -> audiobookPlayer.skipBy(-10000));
    transport.addView(backTen, new LinearLayout.LayoutParams(Ui.dp(this, 88), Ui.dp(this, 44)));
    audiobookPlay = playerButton(R.drawable.ic_play, "Play audiobook");
    audiobookPlay.setOnClickListener(
        v -> {
          pauseMusic();
          if (!audiobookPlayer.hasBook(server(), book.id)) {
            int index = audiobookResumeIndex(book.songs, savedProgress);
            int position = savedProgress.completed() ? 0 : (int) savedProgress.positionMs();
            audiobookPlayer.play(server(), book, index, position);
          } else audiobookPlayer.toggle();
        });
    LinearLayout.LayoutParams playParams =
        new LinearLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58));
    playParams.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
    transport.addView(audiobookPlay, playParams);
    Button forward = Ui.button(this, "+30 sec", false);
    audiobookForward = forward;
    forward.setOnClickListener(v -> audiobookPlayer.skipBy(30000));
    transport.addView(forward, new LinearLayout.LayoutParams(Ui.dp(this, 88), Ui.dp(this, 44)));
    Button next = Ui.button(this, "Next", false);
    audiobookNext = next;
    next.setOnClickListener(v -> audiobookPlayer.next());
    transport.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 85), Ui.dp(this, 44)));
    Spinner speed = new Spinner(this);
    List<String> speeds = List.of("0.75x", "1x", "1.25x", "1.5x", "2x");
    speed.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, speeds));
    speed.setSelection(speedIndex(audiobookPlayer.speed()));
    speed.setOnItemSelectedListener(
        new android.widget.AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(android.widget.AdapterView<?> parent) {}

          public void onItemSelected(
              android.widget.AdapterView<?> parent, View view, int position, long id) {
            audiobookPlayer.setSpeed(new float[] {.75f, 1f, 1.25f, 1.5f, 2f}[position]);
          }
        });
    transport.addView(speed, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 44)));
    playerCard.addView(transport, new LinearLayout.LayoutParams(-1, Ui.dp(this, 62)));
    audiobookError = Ui.text(this, "", 12, Ui.DANGER);
    audiobookError.setGravity(Gravity.CENTER);
    playerCard.addView(audiobookError, new LinearLayout.LayoutParams(-1, Ui.dp(this, 18)));
    page.addView(playerCard, new LinearLayout.LayoutParams(-1, Ui.dp(this, 164)));

    page.addView(Ui.heading(this, "Chapters", 28), sectionTitleParams());
    LinearLayout chapters = column();
    audiobookChapterIndicators.clear();
    audiobookSeeking = false;
    List<Models.Bookmark> markers = book.navigation();
    for (int i = 0; i < markers.size(); i++) {
      int index = i;
      Models.Bookmark chapter = markers.get(i);
      if (!chapter.bookTitle.isEmpty() && (i == 0 || !chapter.bookTitle.equals(markers.get(i - 1).bookTitle))) {
        TextView bookTitle = Ui.weighted(this, chapter.bookTitle, 18, Ui.GOLD, 600);
        bookTitle.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), 0, 0);
        bookTitle.setOnClickListener(v -> {
          pauseMusic();
          if (!audiobookPlayer.hasBook(server(), book.id))
            audiobookPlayer.play(server(), book, chapter.fileIndex, chapter.startMs);
          else audiobookPlayer.selectMarker(index);
        });
        chapters.addView(bookTitle, new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));
      }
      LinearLayout row = new LinearLayout(this);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(0, 0, Ui.dp(this, 12), 0);
      row.setBackground(Ui.ripple(this, Color.TRANSPARENT, 4, Ui.LINE));
      View indicator = new View(this);
      LinearLayout.LayoutParams indicatorParams = new LinearLayout.LayoutParams(Ui.dp(this, 5), -1);
      indicatorParams.setMargins(0, 0, Ui.dp(this, 7), 0);
      row.addView(indicator, indicatorParams);
      audiobookChapterIndicators.add(indicator);
      TextView number = Ui.text(this, String.valueOf(i + 1), 12, Ui.QUIET);
      number.setGravity(Gravity.CENTER);
      row.addView(number, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 52)));
      TextView chapterTitle = Ui.weighted(this, chapter.title, 14, Ui.INK, 600);
      chapterTitle.setSingleLine();
      row.addView(chapterTitle, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1));
      TextView duration = Ui.text(this, Format.time((chapter.endMs - chapter.startMs) / 1000d), 12, Ui.QUIET);
      duration.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
      row.addView(duration, new LinearLayout.LayoutParams(Ui.dp(this, 70), Ui.dp(this, 52)));
      row.setOnClickListener(
          v -> {
            pauseMusic();
            if (!audiobookPlayer.hasBook(server(), book.id))
              audiobookPlayer.play(server(), book, chapter.fileIndex, chapter.startMs);
            else audiobookPlayer.selectMarker(index);
          });
      chapters.addView(row, new LinearLayout.LayoutParams(-1, Ui.dp(this, 53)));
    }
    page.addView(chapters);
    displayedAudiobook = book;
    displayedAudiobookProgress = savedProgress;
    refreshAudiobookPlayer();
  }

  static int audiobookResumeIndex(
      List<Models.Song> chapters, Models.AudiobookProgress progress) {
    if (progress.completed()) return 0;
    for (int i = 0; i < chapters.size(); i++)
      if (chapters.get(i).id.equals(progress.trackId())) return i;
    return 0;
  }

  private int speedIndex(float speed) {
    if (speed < .9f) return 0;
    if (speed < 1.12f) return 1;
    if (speed < 1.37f) return 2;
    if (speed < 1.75f) return 3;
    return 4;
  }

  private void pauseMusic() {
    if (player != null && player.playing()) player.toggle();
  }

  private void refreshAudiobookPlayer() {
    if (!screen.equals("audiobook") || audiobookSeek == null || displayedAudiobook == null
        || !displayedAudiobook.id.equals(currentRoute.id())) return;
    boolean active = audiobookPageIsActive();
    int duration, position;
    Models.Bookmark marker;
    if (active) {
      duration = audiobookPlayer.duration();
      position = audiobookPlayer.position();
      List<Models.Bookmark> markers = displayedAudiobook.navigation();
      marker = markers.isEmpty() ? null : markers.get(audiobookPlayer.markerIndex());
    } else {
      int index = audiobookResumeIndex(displayedAudiobook.songs, displayedAudiobookProgress);
      Models.Song track = displayedAudiobook.songs.isEmpty() ? null : displayedAudiobook.songs.get(index);
      duration = track == null ? 0 : (int) Math.min(Integer.MAX_VALUE, (long) track.duration * 1000);
      position = displayedAudiobookProgress.completed() ? 0 :
          (int) Math.max(0, Math.min((long) duration, displayedAudiobookProgress.positionMs()));
      marker = null;
      for (Models.Bookmark item : displayedAudiobook.navigation()) {
        if (item.fileIndex == index && item.startMs <= position) marker = item;
      }
    }
    audiobookChapterPosition = new ChapterPosition(marker, position, duration);
    if (!audiobookSeeking) {
      audiobookSeek.setMax(audiobookChapterPosition.durationMs);
      audiobookSeek.setProgress(audiobookChapterPosition.positionMs);
    }
    audiobookSeek.setEnabled(active && audiobookChapterPosition.durationMs > 0);
    List<Models.Bookmark> navigation = displayedAudiobook.navigation();
    for (int i = 0; i < audiobookChapterIndicators.size(); i++) {
      Models.Bookmark entry = navigation.get(i);
      boolean current = marker != null && entry.id.equals(marker.id) && entry.trackId.equals(marker.trackId);
      View indicator = audiobookChapterIndicators.get(i);
      indicator.setBackgroundColor(current ? Ui.GOLD : Color.TRANSPARENT);
      ((View) indicator.getParent()).setSelected(current);
    }
    audiobookPrevious.setEnabled(active);
    audiobookBackTen.setEnabled(active);
    audiobookForward.setEnabled(active);
    audiobookNext.setEnabled(active);
    audiobookTime.setText(Format.time(audiobookChapterPosition.positionMs / 1000d));
    audiobookRemaining.setText(Format.time(audiobookChapterPosition.durationMs / 1000d));
    audiobookChapter.setText(marker == null ? "Ready to listen" :
        (marker.bookTitle.isEmpty() ? "" : marker.bookTitle + " · ") + marker.title);
    audiobookPlay.setImageResource(
        active && audiobookPlayer.playing() ? R.drawable.ic_pause : R.drawable.ic_play);
    audiobookPlay.setContentDescription(active && audiobookPlayer.playing() ? "Pause audiobook" : "Play audiobook");
    audiobookPlay.setAlpha(active && audiobookPlayer.loading() ? .45f : 1f);
  }

  private boolean audiobookPageIsActive() {
    return displayedAudiobook != null && displayedAudiobook.id.equals(currentRoute.id())
        && audiobookPlayer.hasBook(server(), displayedAudiobook.id);
  }

  private void renderAlbum(LinearLayout page, Button back, View loading, Models.Album album) {
    page.removeView(back);
    page.removeView(loading);
    LinearLayout hero = new LinearLayout(this);
    hero.setGravity(Gravity.TOP);
    LinearLayout left = column();
    left.addView(back, new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));
    Ui.ArtworkView art = new Ui.ArtworkView(this, false);
    art.setContentDescription(album.name + " cover");
    images.load(
        art,
        api.artwork(server(), album.coverArt, store.reducedArtwork() ? 320 : 512),
        store.reducedArtwork() ? 320 : 512);
    LinearLayout.LayoutParams artParams =
        new LinearLayout.LayoutParams(Ui.dp(this, 160), Ui.dp(this, 160));
    artParams.topMargin = Ui.dp(this, 12);
    left.addView(art, artParams);
    hero.addView(left, new LinearLayout.LayoutParams(Ui.dp(this, 160), Ui.dp(this, 216)));
    LinearLayout copy = column();
    copy.setPadding(Ui.dp(this, 24), 0, 0, 0);
    copy.addView(Ui.eyebrow(this, "Album"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    TextView title = Ui.heading(this, album.name, 44);
    title.setMaxLines(2);
    LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, 0, 1);
    titleParams.topMargin = Ui.dp(this, 8);
    copy.addView(title, titleParams);
    TextView artist = Ui.weighted(this, album.artist, 14, Ui.GOLD, 600);
    artist.setContentDescription("Open artist " + album.artist);
    artist.setOnClickListener(
        v -> {
          if (!album.artistId.isEmpty()) {
            detailBackStack.addLast(currentRoute);
            showArtist(album.artistId);
          }
        });
    LinearLayout.LayoutParams artistParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 25));
    artistParams.topMargin = Ui.dp(this, 8);
    copy.addView(artist, artistParams);
    TextView metadata =
        Ui.text(
            this, albumMetadata(album) + (offlineMode ? " · downloaded only" : ""), 13, Ui.MUTED);
    LinearLayout.LayoutParams metadataParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 22));
    metadataParams.topMargin = Ui.dp(this, 8);
    copy.addView(metadata, metadataParams);
    LinearLayout actions = new LinearLayout(this);
    Button playAll = Ui.button(this, "Play album", true);
    playAll.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_play, 0, 0, 0);
    playAll.setCompoundDrawablePadding(Ui.dp(this, 8));
    playAll.setOnClickListener(v -> player.playList(album.songs, 0));
    actions.addView(playAll, new LinearLayout.LayoutParams(Ui.dp(this, 142), Ui.dp(this, 42)));
    String state = offline.albumState(server(), album.id);
    boolean saved = OfflineStore.SAVED.equals(state);
    Button save =
        Ui.button(
            this,
            saved
                ? "Remove offline"
                : OfflineStore.FAILED.equals(state) ? "Retry album" : "Save offline",
            false);
    save.setCompoundDrawablesWithIntrinsicBounds(
        saved ? R.drawable.ic_trash : R.drawable.ic_download, 0, 0, 0);
    save.setCompoundDrawablePadding(Ui.dp(this, 7));
    save.setEnabled(!OfflineStore.DOWNLOADING.equals(state));
    save.setOnClickListener(
        v -> {
          if (saved) {
            for (Models.Song song : album.songs) DownloadWorker.cancelSong(this, server(), song.id);
            offline.removeAlbum(server(), album.id);
            showAlbum(album.id);
          } else saveAlbum(album);
        });
    LinearLayout.LayoutParams saveParams =
        new LinearLayout.LayoutParams(Ui.dp(this, 150), Ui.dp(this, 42));
    saveParams.leftMargin = Ui.dp(this, 10);
    actions.addView(save, saveParams);
    LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 42));
    actionParams.topMargin = Ui.dp(this, 12);
    copy.addView(actions, actionParams);
    hero.addView(copy, new LinearLayout.LayoutParams(0, Ui.dp(this, 216), 1));
    LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(-1, Ui.dp(this, 216));
    heroParams.bottomMargin = Ui.dp(this, 18);
    page.addView(hero, heroParams);
    RecyclerView songs = list();
    songs.setNestedScrollingEnabled(false);
    songs.setAdapter(new Ui.SongAdapter(album.songs, this, null));
    page.addView(
        songs,
         new LinearLayout.LayoutParams(-1, Ui.songListHeight(this, album.songs.size())));
  }

  private String albumMetadata(Models.Album album) {
    ArrayList<String> values = new ArrayList<>();
    if (album.year > 0) values.add(String.valueOf(album.year));
    if (album.genre != null && !album.genre.trim().isEmpty()) values.add(album.genre);
    values.add(album.songs.size() + " songs");
    if (album.duration > 0) values.add(Format.time(album.duration));
    return String.join(" · ", values);
  }

  private void buildMini() {
    mini.removeAllViews();
    miniArtworkIdentity = null;
    if (queue.current() == null) {
      mini.setVisibility(View.GONE);
      return;
    }
    mini.setVisibility(View.VISIBLE);
    FrameLayout shell = new FrameLayout(this);
    shell.setBackground(
        Ui.background(Color.argb(250, 35, 34, 30), 9, Color.argb(36, 255, 255, 255), 1, this));
    shell.setElevation(Ui.dp(this, 15));
    LinearLayout bar = new LinearLayout(this);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 7), Ui.dp(this, 9), Ui.dp(this, 7));
    LinearLayout track = new LinearLayout(this);
    track.setGravity(Gravity.CENTER_VERTICAL);
    track.setContentDescription("Open now playing");
    track.setOnClickListener(v -> show("now"));
    miniArt = new Ui.ArtworkView(this, false);
    track.addView(miniArt, new LinearLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 50)));
    LinearLayout copy = column();
    copy.setPadding(Ui.dp(this, 13), 0, 0, 0);
    copy.setGravity(Gravity.CENTER_VERTICAL);
    miniTitle = Ui.weighted(this, "", 14, Ui.INK, 600);
    miniTitle.setSingleLine();
    miniArtist = Ui.text(this, "", 12, Ui.MUTED);
    miniArtist.setSingleLine();
    copy.addView(miniTitle, new LinearLayout.LayoutParams(-1, Ui.dp(this, 20)));
    copy.addView(miniArtist, new LinearLayout.LayoutParams(-1, Ui.dp(this, 18)));
    track.addView(copy, new LinearLayout.LayoutParams(0, -1, 1));
    bar.addView(track, new LinearLayout.LayoutParams(0, -1, 1));
    miniPrevious = Ui.icon(this, R.drawable.ic_skip_back, "Previous track");
    miniPrevious.setOnClickListener(v -> player.previous());
    bar.addView(miniPrevious, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
    FrameLayout playShell = new FrameLayout(this);
    miniPlay = playerButton(R.drawable.ic_play, "Play");
    miniPlay.setOnClickListener(this::requestToggle);
    playShell.addView(miniPlay, new FrameLayout.LayoutParams(-1, -1));
    miniLoading = spinner(20);
    FrameLayout.LayoutParams lp =
        new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER);
    playShell.addView(miniLoading, lp);
    bar.addView(playShell, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
    miniNext = Ui.icon(this, R.drawable.ic_skip_forward, "Next track");
    miniNext.setOnClickListener(v -> player.next());
    bar.addView(miniNext, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
    shell.addView(bar, new FrameLayout.LayoutParams(-1, -1));
    miniProgress = new View(this);
    miniProgress.setBackgroundColor(Ui.GOLD);
    FrameLayout.LayoutParams pp =
        new FrameLayout.LayoutParams(0, Ui.dp(this, 3), Gravity.BOTTOM | Gravity.START);
    shell.addView(miniProgress, pp);
    mini.addView(shell, new FrameLayout.LayoutParams(-1, -1));
    refreshPlayerViews();
  }

  private void showNowPlaying() {
    content.removeAllViews();
    mini.setVisibility(View.GONE);
    Models.Song song = queue.current();
    nowOccurrence = queue.currentOccurrence();
    if (song == null) {
      LinearLayout empty = column();
      empty.setGravity(Gravity.CENTER);
      ImageView icon = new ImageView(this);
      icon.setImageResource(R.drawable.ic_list_music);
      empty.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 50)));
      TextView h = Ui.heading(this, "Nothing playing yet", 38);
      h.setGravity(Gravity.CENTER);
      empty.addView(h, new LinearLayout.LayoutParams(-1, Ui.dp(this, 58)));
      TextView p = Ui.text(this, "Pick a song from an album or search result.", 14, Ui.MUTED);
      p.setGravity(Gravity.CENTER);
      empty.addView(p, new LinearLayout.LayoutParams(-1, Ui.dp(this, 35)));
      Button browse = Ui.button(this, "Browse music", true);
      browse.setOnClickListener(v -> show("home"));
      LinearLayout.LayoutParams bp =
          new LinearLayout.LayoutParams(Ui.dp(this, 140), Ui.dp(this, 46));
      bp.gravity = Gravity.CENTER;
      empty.addView(browse, bp);
      content.addView(empty, new FrameLayout.LayoutParams(-1, -1));
      return;
    }
    FrameLayout stage = new FrameLayout(this);
    content.addView(stage, new FrameLayout.LayoutParams(-1, -1));
    LinearLayout page = new LinearLayout(this);
    page.setGravity(Gravity.CENTER_VERTICAL);
    page.setPadding(Ui.dp(this, 48), Ui.dp(this, 26), Ui.dp(this, 54), Ui.dp(this, 26));
    GradientDrawable glow = new GradientDrawable();
    glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
    glow.setGradientCenter(.22f, .45f);
    glow.setGradientRadius(Ui.px(340));
    glow.setColors(new int[] {Color.argb(43, 156, 103, 43), Ui.BG});
    page.setBackground(glow);
    stage.addView(page, new FrameLayout.LayoutParams(-1, -1));
    FrameLayout artShell = new GlowFrame();
    ImageButton back = Ui.icon(this, R.drawable.ic_chevron_left, "Back");
    back.setOnClickListener(v -> dismissNowPlaying());
    FrameLayout.LayoutParams backp =
        new FrameLayout.LayoutParams(
            Ui.dp(this, 44), Ui.dp(this, 44), Gravity.START | Gravity.CENTER_VERTICAL);
    artShell.addView(back, backp);
    Ui.ArtworkView art = new Ui.ArtworkView(this, false);
    art.setContentDescription((song.album.isEmpty() ? song.title : song.album) + " cover");
    art.setElevation(Ui.dp(this, 20));
    art.setOnClickListener(v -> openVisualization(song));
    installNowPlayingSwipe(art);
    images.load(
        art,
        api.artwork(server(), song.coverArt, store.reducedArtwork() ? 420 : 700),
        store.reducedArtwork() ? 420 : 700);
    FrameLayout.LayoutParams ap =
        new FrameLayout.LayoutParams(
            Ui.dp(this, 290), Ui.dp(this, 290), Gravity.END | Gravity.CENTER_VERTICAL);
    artShell.addView(art, ap);
    page.addView(artShell, new LinearLayout.LayoutParams(Ui.dp(this, 334), Ui.dp(this, 310)));
    LinearLayout controls = column();
    controls.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -1, 1);
    cp.leftMargin = Ui.dp(this, 42);
    page.addView(controls, cp);
    int clockSize = nowPlayingClockSize();
    TextClock clock = playbackClock(clockSize > 0 ? clockSize : 25);
    if (clockSize > 0) {
      clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(clockSize));
      clock.setGravity(Gravity.CENTER);
      FrameLayout.LayoutParams clockp =
          new FrameLayout.LayoutParams(-1, Ui.dp(this, clockSize + 20), Gravity.TOP);
      clockp.topMargin = Ui.dp(this, clockSize == 70 ? 10 : 18);
      stage.addView(clock, clockp);
    } else {
      clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(25));
      clock.setGravity(Gravity.CENTER_VERTICAL);
      controls.addView(clock, new LinearLayout.LayoutParams(-1, Ui.dp(this, 31)));
    }
    controls.addView(
        Ui.eyebrow(this, "Now playing"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 23)));
    TextView title = Ui.heading(this, song.title, 46);
    title.setSingleLine(true);
    title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
    title.setMarqueeRepeatLimit(-1);
    title.setHorizontallyScrolling(true);
    title.setSelected(true);
    controls.addView(title, new LinearLayout.LayoutParams(-1, Ui.dp(this, 55)));
    LinearLayout byline = new LinearLayout(this);
    byline.setGravity(Gravity.CENTER_VERTICAL);
    TextView artist = Ui.text(this, song.artist, 13, Ui.INK);
    artist.setOnClickListener(
        v -> {
          if (!song.artistId.isEmpty()) {
            detailBackStack.addLast(new Route("now", null, 0));
            showArtist(song.artistId);
          }
        });
    byline.addView(artist);
    byline.addView(Ui.text(this, " from ", 13, Ui.MUTED));
    TextView album = Ui.text(this, song.album, 13, Ui.INK);
    album.setSingleLine();
    album.setEllipsize(android.text.TextUtils.TruncateAt.END);
    album.setOnClickListener(
        v -> {
          if (!song.albumId.isEmpty()) {
            detailBackStack.addLast(new Route("now", null, 0));
            showAlbum(song.albumId);
          }
        });
    byline.addView(album, new LinearLayout.LayoutParams(0, Ui.dp(this, 24), 1));
    controls.addView(byline, new LinearLayout.LayoutParams(-1, Ui.dp(this, 27)));
    nowSeek = new SeekBar(this);
    nowSeek.setProgressTintList(ColorStateList.valueOf(Ui.GOLD));
    nowSeek.setThumbTintList(ColorStateList.valueOf(Ui.GOLD));
    nowSeek.setContentDescription("Track position");
    nowSeek.setPadding(0, 0, 0, 0);
    nowSeek.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          private boolean dragging;

          public void onProgressChanged(SeekBar b, int progress, boolean user) {
            if (user && !dragging) player.seek(progress);
          }

          public void onStartTrackingTouch(SeekBar b) {
            dragging = true;
            b.setTag(Boolean.TRUE);
          }

          public void onStopTrackingTouch(SeekBar b) {
            dragging = false;
            b.setTag(null);
            player.seek(b.getProgress());
          }
        });
    LinearLayout.LayoutParams seekp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 25));
    seekp.topMargin = Ui.dp(this, 17);
    controls.addView(nowSeek, seekp);
    LinearLayout times = new LinearLayout(this);
    nowTime = Ui.text(this, "0:00", 11, Ui.QUIET);
    nowRemaining = Ui.text(this, "-0:00", 11, Ui.QUIET);
    times.addView(nowTime, new LinearLayout.LayoutParams(0, Ui.dp(this, 18), 1));
    nowRemaining.setGravity(Gravity.END);
    times.addView(nowRemaining, new LinearLayout.LayoutParams(0, Ui.dp(this, 18), 1));
    controls.addView(times);
    LinearLayout transport = new LinearLayout(this);
    transport.setGravity(Gravity.CENTER);
    nowRepeat = repeatButton();
    transport.addView(nowRepeat, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));
    ImageButton previous = Ui.icon(this, R.drawable.ic_skip_back, "Previous track");
    previous.setEnabled(queue.index() > 0 || player.position() >= 5000);
    previous.setAlpha(previous.isEnabled() ? 1f : .25f);
    previous.setOnClickListener(v -> player.previous());
    transport.addView(previous, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));
    FrameLayout nowPlayShell = new FrameLayout(this);
    nowPlay = playerButton(R.drawable.ic_play, "Play");
    nowPlay.setOnClickListener(this::requestToggle);
    nowPlayShell.addView(nowPlay, new FrameLayout.LayoutParams(-1, -1));
    nowLoading = spinner(24);
    nowPlayShell.addView(
        nowLoading, new FrameLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28), Gravity.CENTER));
    LinearLayout.LayoutParams npp = new LinearLayout.LayoutParams(Ui.dp(this, 66), Ui.dp(this, 66));
    npp.setMargins(Ui.dp(this, 30), 0, Ui.dp(this, 30), 0);
    transport.addView(nowPlayShell, npp);
    ImageButton next = Ui.icon(this, R.drawable.ic_skip_forward, "Next track");
    next.setEnabled(queue.index() < queue.songs().size() - 1);
    next.setAlpha(next.isEnabled() ? 1f : .25f);
    next.setOnClickListener(v -> player.next());
    transport.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));
    nowShuffle = shuffleButton();
    transport.addView(nowShuffle, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));
    controls.addView(transport, new LinearLayout.LayoutParams(-1, Ui.dp(this, 70)));
    nowError = Ui.text(this, "", 12, Ui.DANGER);
    nowError.setGravity(Gravity.CENTER);
    controls.addView(nowError, new LinearLayout.LayoutParams(-1, Ui.dp(this, 20)));
    ImageButton queueOpen = Ui.icon(this, R.drawable.ic_chevron_right, "Open queue");
    queueOpen.setColorFilter(Ui.GOLD);
    queueOpen.setBackground(Ui.background(Color.argb(250, 35, 34, 30), 32, this));
    queueOpen.setOnClickListener(v -> openQueue());
    FrameLayout.LayoutParams qop =
        new FrameLayout.LayoutParams(
            Ui.dp(this, 38), Ui.dp(this, 64), Gravity.END | Gravity.CENTER_VERTICAL);
    content.addView(queueOpen, qop);
    refreshPlayerViews();
  }

  private TextClock playbackClock(int size) {
    TextClock clock = new TextClock(this);
    clock.setFormat12Hour("h:mm");
    clock.setFormat24Hour("HH:mm");
    clock.setTextColor(Ui.INK);
    clock.setTypeface(Ui.serif(this, 500));
    clock.setIncludeFontPadding(false);
    clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(size));
    clock.setGravity(Gravity.CENTER);
    return clock;
  }

  private int nowPlayingClockSize() {
    if ("amazon".equalsIgnoreCase(android.os.Build.MANUFACTURER)) return 0;
    int height;
    if (android.os.Build.VERSION.SDK_INT >= 30) {
      height = getWindowManager().getCurrentWindowMetrics().getBounds().height();
    } else {
      android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
      getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
      height = metrics.heightPixels;
    }
    if (height >= Ui.dp(this, 700)) return 100;
    if (height >= Ui.dp(this, 600)) return 70;
    return 0;
  }

  private void openQueue() {
    queuePanel.removeAllViews();
    FrameLayout head = new FrameLayout(this);
    LinearLayout heading = column();
    heading.addView(
        Ui.eyebrow(this, "Up next"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 21)));
    heading.addView(
        Ui.text(
            this, queue.upcoming() + (queue.upcoming() == 1 ? " track" : " tracks"), 11, Ui.QUIET),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 18)));
    head.addView(
        heading,
        new FrameLayout.LayoutParams(
            Ui.dp(this, 180), Ui.dp(this, 49), Gravity.START | Gravity.CENTER_VERTICAL));
    LinearLayout queueModes = new LinearLayout(this);
    queueModes.setGravity(Gravity.CENTER);
    queueRepeat = repeatButton();
    queueModes.addView(
        queueRepeat, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
    queueShuffle = shuffleButton();
    queueModes.addView(
        queueShuffle, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
    head.addView(
        queueModes,
        new FrameLayout.LayoutParams(
            Ui.dp(this, 88), Ui.dp(this, 44), Gravity.CENTER));
    ImageButton close = Ui.icon(this, R.drawable.ic_chevron_right, "Close queue");
    close.setOnClickListener(v -> drawer.closeDrawer(Gravity.RIGHT));
    head.addView(
        close,
        new FrameLayout.LayoutParams(
            Ui.dp(this, 44), Ui.dp(this, 44), Gravity.END | Gravity.CENTER_VERTICAL));
    queuePanel.addView(head, new LinearLayout.LayoutParams(-1, Ui.dp(this, 62)));
    if (queue.current() != null)
      queuePanel.addView(
          currentQueueRow(queue.current()), new LinearLayout.LayoutParams(-1, Ui.dp(this, 58)));
    queueList = list();
    queueAdapter =
        new Ui.QueueAdapter(
            queue,
            images,
            api,
            server(),
            new Ui.QueueActions() {
              public void select(int i) {
                player.select(i);
              }

              public void remove(int i) {
                if (queue.remove(i)) player.queueChanged();
              }

              public void move(int i, int d) {
                if (queue.move(i, d)) player.queueChanged();
              }

              public boolean playlistAvailable() { return !offlineMode; }

              public void addToPlaylist(int absolute) {
                List<Models.Song> songs = queue.songs();
                if (absolute >= 0 && absolute < songs.size()) showPlaylistPicker(songs.get(absolute));
              }
            });
    queueList.setAdapter(queueAdapter);
    boundQueueRevision = queue.revision();
    queuePanel.addView(queueList, new LinearLayout.LayoutParams(-1, 0, 1));
    if (queue.upcoming() == 0) {
      LinearLayout empty = column();
      empty.setGravity(Gravity.CENTER);
      ImageView icon = new ImageView(this);
      icon.setImageResource(R.drawable.ic_list_music);
      empty.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 25), Ui.dp(this, 25)));
      TextView copy = Ui.text(this, "Nothing else queued.", 12, Ui.QUIET);
      copy.setGravity(Gravity.CENTER);
      empty.addView(copy, new LinearLayout.LayoutParams(-1, Ui.dp(this, 30)));
      queuePanel.addView(empty, new LinearLayout.LayoutParams(-1, Ui.dp(this, 80)));
    }
    Paint danger = new Paint();
    danger.setColor(Ui.DANGER);
    Paint copyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    copyPaint.setColor(Color.rgb(37, 16, 12));
    copyPaint.setTextSize(Ui.px(12));
    copyPaint.setTypeface(Ui.sans(this, 700));
    ItemTouchHelper helper =
        new ItemTouchHelper(
            new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
              public boolean onMove(
                  RecyclerView r, RecyclerView.ViewHolder a, RecyclerView.ViewHolder b) {
                return false;
              }

              public void onChildDraw(
                  Canvas c,
                  RecyclerView r,
                  RecyclerView.ViewHolder h,
                  float dx,
                  float dy,
                  int state,
                  boolean active) {
                if (dx < 0) {
                  c.drawRect(
                      h.itemView.getRight() + dx,
                      h.itemView.getTop(),
                      h.itemView.getRight(),
                      h.itemView.getBottom(),
                      danger);
                  c.drawText(
                      "Remove",
                      h.itemView.getRight() - Ui.dp(MainActivity.this, 62),
                      h.itemView.getTop() + Ui.dp(MainActivity.this, 34),
                      copyPaint);
                }
                super.onChildDraw(c, r, h, dx, dy, state, active);
              }

              public void onSwiped(RecyclerView.ViewHolder h, int d) {
                int pos = h.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && queue.remove(queue.index() + pos + 1))
                  player.queueChanged();
                else if (queueAdapter != null) queueAdapter.notifyItemChanged(Math.max(0, pos));
              }

              public int getSwipeDirs(RecyclerView r, RecyclerView.ViewHolder h) {
                return h.getBindingAdapterPosition() == RecyclerView.NO_POSITION
                    ? 0
                    : super.getSwipeDirs(r, h);
              }
            });
    helper.attachToRecyclerView(queueList);
    drawer.openDrawer(Gravity.RIGHT);
  }

  private View currentQueueRow(Models.Song song) {
    LinearLayout shell = column();
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), 0, Ui.dp(this, 4));
    row.setBackgroundColor(Color.rgb(35, 31, 22));
    TextView now = Ui.text(this, "NOW", 10, Ui.QUIET);
    now.setGravity(Gravity.CENTER);
    row.addView(now, new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 49)));
    Ui.ArtworkView art = new Ui.ArtworkView(this, false);
    LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
    ap.leftMargin = Ui.dp(this, 10);
    row.addView(art, ap);
    images.load(art, api.artwork(server(), song.coverArt, 80), 80);
    LinearLayout copy = column();
    copy.setPadding(Ui.dp(this, 10), 0, 0, 0);
    copy.setGravity(Gravity.CENTER_VERTICAL);
    copy.addView(Ui.weighted(this, song.title, 12, Ui.GOLD, 600));
    copy.addView(Ui.text(this, song.artist, 10, Ui.QUIET));
    row.addView(copy, new LinearLayout.LayoutParams(0, Ui.dp(this, 49), 1));
    shell.addView(row, new LinearLayout.LayoutParams(-1, Ui.dp(this, 57)));
    shell.addView(Ui.divider(this), new LinearLayout.LayoutParams(-1, Ui.dp(this, 1)));
    return shell;
  }

  private void showSettings() {
    currentRoute = new Route("settings", null, 0);
    ScrollView scroll = scroll();
    LinearLayout page = page(true);
    scroll.addView(page);
    content.addView(scroll);
    LinearLayout title = libraryHeading("Settings", "Preferences saved on this device.");
    ((TextView) ((LinearLayout) title.getChildAt(0)).getChildAt(0)).setText("MUSIC");
    page.addView(title, new LinearLayout.LayoutParams(-1, Ui.dp(this, 94)));
    page.addView(Ui.eyebrow(this, "This device"), spaced(20, 22));
    page.addView(
        Ui.heading(this, "Artwork", 28), new LinearLayout.LayoutParams(-1, Ui.dp(this, 36)));
    LinearLayout setting = new LinearLayout(this);
    setting.setGravity(Gravity.CENTER_VERTICAL);
    setting.setPadding(Ui.dp(this, 18), Ui.dp(this, 15), Ui.dp(this, 18), Ui.dp(this, 15));
    setting.setBackground(Ui.background(Ui.SURFACE, 8, Ui.LINE, 1, this));
    LinearLayout copy = column();
    copy.addView(
        Ui.weighted(this, "Reduced artwork quality", 14, Ui.INK, 600),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    copy.addView(
        Ui.text(
            this,
            "Request smaller images to use less memory. This applies only to this device.",
            12,
            Ui.MUTED),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    setting.addView(copy, new LinearLayout.LayoutParams(0, -1, 1));
    SwitchView reduced = new SwitchView(store.reducedArtwork());
    reduced.setContentDescription("Reduced artwork quality");
    reduced.setOnClickListener(
        v -> {
          reduced.checked = !reduced.checked;
          reduced.invalidate();
          store.setReducedArtwork(reduced.checked);
          images.clear();
        });
    setting.addView(reduced, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 27)));
    page.addView(setting, new LinearLayout.LayoutParams(-1, Ui.dp(this, 82)));
    page.addView(Ui.eyebrow(this, "Offline listening"), spaced(20, 24));
    page.addView(
        Ui.heading(this, "Downloads", 28), new LinearLayout.LayoutParams(-1, Ui.dp(this, 36)));
    LinearLayout downloads = new LinearLayout(this);
    downloads.setGravity(Gravity.CENTER_VERTICAL);
    downloads.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
    downloads.setBackground(Ui.background(Ui.SURFACE, 8, Ui.LINE, 1, this));
    int savedCount = offline.savedCount(server()),
        pendingCount = offline.pendingCount(server()),
        failedCount = offline.failedCount(server());
    LinearLayout downloadCopy = column();
    downloadCopy.addView(
        Ui.weighted(
            this,
            savedCount + " downloaded | " + formatBytes(offline.bytes(server())),
            14,
            Ui.INK,
            600),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    downloadCopy.addView(
        Ui.text(
            this,
            pendingCount + " pending | " + failedCount + " failed for " + server().name,
            12,
            Ui.MUTED),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    downloads.addView(downloadCopy, new LinearLayout.LayoutParams(0, -1, 1));
    Button clearDownloads = Ui.button(this, "Clear downloads", false);
    clearDownloads.setTextColor(Ui.DANGER);
    clearDownloads.setEnabled(savedCount + pendingCount + failedCount > 0);
    clearDownloads.setAlpha(clearDownloads.isEnabled() ? 1f : .35f);
    clearDownloads.setOnClickListener(v -> confirmClearDownloads());
    downloads.addView(
        clearDownloads, new LinearLayout.LayoutParams(Ui.dp(this, 145), Ui.dp(this, 44)));
    page.addView(downloads, new LinearLayout.LayoutParams(-1, Ui.dp(this, 76)));
    LinearLayout serverHeading = new LinearLayout(this);
    serverHeading.setGravity(Gravity.BOTTOM);
    LinearLayout scopy = column();
    scopy.addView(
        Ui.eyebrow(this, "Connections"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 20)));
    scopy.addView(
        Ui.heading(this, "Music servers", 28), new LinearLayout.LayoutParams(-1, Ui.dp(this, 35)));
    scopy.addView(
        Ui.text(this, "Choose which collection Music is using.", 13, Ui.MUTED),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    serverHeading.addView(scopy, new LinearLayout.LayoutParams(0, -1, 1));
    Button add = Ui.button(this, "Add server", true);
    add.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_plus, 0, 0, 0);
    add.setCompoundDrawablePadding(Ui.dp(this, 8));
    add.setOnClickListener(v -> serverDialog(null, false));
    serverHeading.addView(add, new LinearLayout.LayoutParams(Ui.dp(this, 125), Ui.dp(this, 46)));
    page.addView(serverHeading, spaced(84, 28));
    for (Models.Server s : store.all()) {
      LinearLayout.LayoutParams cardp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 88));
      cardp.bottomMargin = Ui.dp(this, 12);
      page.addView(serverCard(s), cardp);
    }
  }

  private View serverCard(Models.Server s) {
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14));
    boolean active = s.id.equals(server().id);
    row.setBackground(
        Ui.background(Ui.SURFACE, 8, active ? Color.argb(89, 230, 184, 92) : Ui.LINE, 1, this));
    ImageView serverIcon = new ImageView(this);
    serverIcon.setImageResource(R.drawable.ic_server);
    serverIcon.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
    row.addView(serverIcon, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
    LinearLayout copy = column();
    copy.addView(
        Ui.weighted(this, s.name, 14, Ui.INK, 600),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 22)));
    copy.addView(
        Ui.text(this, s.url, 12, Ui.MUTED), new LinearLayout.LayoutParams(-1, Ui.dp(this, 19)));
    copy.addView(
        Ui.text(
            this,
            s.username
                + (s.maxBitRate == null ? " · original quality" : " · " + s.maxBitRate + " kbps"),
            12,
            Ui.MUTED),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 19)));
    row.addView(copy, new LinearLayout.LayoutParams(0, -1, 1));
    if (active) {
      TextView badge = Ui.weighted(this, "Active", 12, Ui.GOLD, 700);
      badge.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_check, 0, 0, 0);
      badge.setCompoundDrawablePadding(Ui.dp(this, 5));
      badge.setGravity(Gravity.CENTER);
      row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 82), Ui.dp(this, 44)));
    } else {
      Button use = Ui.button(this, "Connect", false);
      use.setOnClickListener(
          v -> {
            store.select(s.id);
            showStoreError();
            audiobookPlayer.stop();
            player.setServer(store.active());
            buildShell("home");
          });
      row.addView(use, new LinearLayout.LayoutParams(Ui.dp(this, 105), Ui.dp(this, 44)));
    }
    Button edit = Ui.button(this, "Edit", false);
    edit.setTextColor(Ui.MUTED);
    edit.setBackgroundColor(Color.TRANSPARENT);
    edit.setOnClickListener(v -> serverDialog(s, false));
    row.addView(edit, new LinearLayout.LayoutParams(Ui.dp(this, 62), Ui.dp(this, 44)));
    ImageButton remove = Ui.icon(this, R.drawable.ic_trash, "Remove " + s.name);
    remove.setEnabled(store.all().size() > 1);
    remove.setAlpha(remove.isEnabled() ? 1f : .25f);
    remove.setOnClickListener(
        v -> {
          store.remove(s.id);
          showStoreError();
          player.setServer(store.active());
          show("settings");
        });
    row.addView(remove, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
    return row;
  }

  private void showSetup() {
    Ui.calibrate(this);
    LinearLayout root = new LinearLayout(this);
    root.setBackgroundColor(Ui.BG);
    LinearLayout story = new StoryLayout();
    story.setPadding(Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32));
    story.addView(brandMark(58), new LinearLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58)));
    story.addView(Ui.eyebrow(this, "Your music, where you live"), spaced(23, 10));
    TextView heading = Ui.heading(this, "Bring the library home.", 56);
    heading.setLineSpacing(Ui.px(-8), .83f);
    story.addView(heading, new LinearLayout.LayoutParams(-1, Ui.dp(this, 120)));
    TextView text =
        Ui.text(
            this,
            "Connect Music to Navidrome and turn this screen into a window onto your collection.",
            15,
            Ui.MUTED);
    text.setMaxLines(3);
    story.addView(text, new LinearLayout.LayoutParams(-1, Ui.dp(this, 76)));
    root.addView(story, new LinearLayout.LayoutParams(0, -1, .8f));
    ScrollView panelScroll = scroll();
    LinearLayout panel = column();
    panel.setPadding(Ui.dp(this, 35), Ui.dp(this, 25), Ui.dp(this, 35), Ui.dp(this, 18));
    panel.setBackgroundColor(Color.rgb(23, 23, 20));
    panel.addView(
        Ui.eyebrow(this, "Step 1 of 1"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 20)));
    panel.addView(
        Ui.heading(this, "Connect a server", 30),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 38)));
    panel.addView(
        Ui.text(this, "You can add and switch between more servers later.", 13, Ui.MUTED),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 25)));
    String storageError = store.consumeError();
    if (storageError != null) panel.addView(Ui.text(this, storageError, 12, Ui.DANGER));
    buildServerForm(panel, null, true, null);
    TextView security =
        Ui.text(
            this,
            "Credentials are encrypted with Android Keystore and remain on this device. HTTP"
                + " connections are unencrypted; use HTTP only on a trusted LAN.",
            11,
            Ui.MUTED);
    security.setMaxLines(2);
    panel.addView(security, spaced(34, 8));
    panelScroll.addView(panel);
    root.addView(panelScroll, new LinearLayout.LayoutParams(0, -1, 1.2f));
    closeVisualization();
    setContentView(root);
  }

  private void serverDialog(Models.Server existing, boolean setup) {
    Dialog dialog = new Dialog(this);
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    LinearLayout shell = column();
    shell.setPadding(Ui.dp(this, 35), Ui.dp(this, 25), Ui.dp(this, 35), Ui.dp(this, 30));
    shell.setBackground(Ui.background(Color.rgb(28, 28, 24), 10, Color.rgb(63, 61, 54), 1, this));
    LinearLayout heading = new LinearLayout(this);
    heading.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout title = column();
    title.addView(
        Ui.eyebrow(this, "Server profile"), new LinearLayout.LayoutParams(-1, Ui.dp(this, 20)));
    title.addView(
        Ui.heading(this, existing == null ? "Add another library" : "Edit " + existing.name, 30),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
    heading.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
    ImageButton close = Ui.icon(this, R.drawable.ic_x, "Close");
    close.setOnClickListener(v -> dialog.dismiss());
    heading.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
    shell.addView(heading, new LinearLayout.LayoutParams(-1, Ui.dp(this, 62)));
    buildServerForm(shell, existing, setup, dialog);
    ScrollView scroll = scroll();
    scroll.addView(shell);
    dialog.setContentView(scroll);
    dialog.setOnShowListener(
        x -> {
          Window win = dialog.getWindow();
          if (win != null) {
            win.setBackgroundDrawableResource(android.R.color.transparent);
            win.setDimAmount(.72f);
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            win.setLayout(Ui.dp(this, 650), Ui.dp(this, 450));
            win.getDecorView()
                .setSystemUiVisibility(getWindow().getDecorView().getSystemUiVisibility());
          }
        });
    dialog.show();
  }

  private void buildServerForm(
      LinearLayout host, Models.Server existing, boolean setup, Dialog dialog) {
    EditText name = input("Living room"),
        url = input("http://192.168.1.10:4533"),
        user = input("Username"),
        pass = input("Password");
    url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
    pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    pass.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 44), 0);
    FrameLayout passwordControl = new FrameLayout(this);
    passwordControl.addView(pass, new FrameLayout.LayoutParams(-1, -1));
    ImageButton passwordVisibility = Ui.icon(this, R.drawable.ic_eye, "Show password");
    passwordVisibility.setPadding(
        Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
    FrameLayout.LayoutParams visibilityParams =
        new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.END);
    passwordControl.addView(passwordVisibility, visibilityParams);
    boolean[] passwordVisible = {false};
    passwordVisibility.setOnClickListener(
        v -> {
          passwordVisible[0] = !passwordVisible[0];
          pass.setTransformationMethod(
              passwordVisible[0] ? null : PasswordTransformationMethod.getInstance());
          passwordVisibility.setImageResource(
              passwordVisible[0] ? R.drawable.ic_eye_off : R.drawable.ic_eye);
          passwordVisibility.setContentDescription(
              passwordVisible[0] ? "Hide password" : "Show password");
          pass.setSelection(pass.length());
        });
    Spinner bitrate = new Spinner(this);
    bitrate.setBackground(Ui.background(Color.rgb(16, 16, 14), 6, Color.rgb(59, 58, 52), 1, this));
    bitrate.setAdapter(
        new ArrayAdapter<>(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            List.of("Original quality", "320 kbps", "192 kbps", "128 kbps")));
    if (existing != null) {
      name.setText(existing.name);
      url.setText(existing.url);
      user.setText(existing.username);
      pass.setText(existing.password);
      if (existing.maxBitRate != null)
        bitrate.setSelection(existing.maxBitRate == 320 ? 1 : existing.maxBitRate == 192 ? 2 : 3);
    } else url.setText("http://");
    LinearLayout first = formRow();
    first.addView(field("Server name", name), new LinearLayout.LayoutParams(0, -1, 1));
    host.addView(first, new LinearLayout.LayoutParams(-1, Ui.dp(this, 57)));
    host.addView(field("Server address", url), new LinearLayout.LayoutParams(-1, Ui.dp(this, 57)));
    TextView hint = Ui.text(this, "Use the base Navidrome address, without /rest.", 10, Ui.QUIET);
    host.addView(hint, new LinearLayout.LayoutParams(-1, Ui.dp(this, 16)));
    TextView cleartext =
        Ui.text(
            this,
            "HTTP sends music and authentication tokens without transport encryption. Use it only"
                + " on a trusted LAN.",
            10,
            Ui.DANGER);
    cleartext.setMaxLines(2);
    host.addView(cleartext, new LinearLayout.LayoutParams(-1, Ui.dp(this, 26)));
    LinearLayout credentials = formRow();
    credentials.addView(field("Username", user), new LinearLayout.LayoutParams(0, -1, 1));
    LinearLayout.LayoutParams passp = new LinearLayout.LayoutParams(0, -1, 1);
    passp.leftMargin = Ui.dp(this, 14);
    credentials.addView(field("Password", passwordControl), passp);
    host.addView(credentials, new LinearLayout.LayoutParams(-1, Ui.dp(this, 57)));
    LinearLayout bitrateField = column();
    bitrateField.addView(
        Ui.weighted(this, "Maximum bitrate", 11, Ui.MUTED, 600),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 17)));
    bitrateField.addView(bitrate, new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
    host.addView(bitrateField, new LinearLayout.LayoutParams(Ui.dp(this, 230), Ui.dp(this, 57)));
    TextView status = Ui.text(this, "", 12, Ui.DANGER);
    host.addView(status, new LinearLayout.LayoutParams(-1, Ui.dp(this, 21)));
    LinearLayout actions = new LinearLayout(this);
    Button test = Ui.button(this, "Test connection", false),
        save = Ui.button(this, setup ? "Enter your library" : "Save server", true);
    actions.addView(test, new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1));
    LinearLayout.LayoutParams savep = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1);
    savep.leftMargin = Ui.dp(this, 15);
    actions.addView(save, savep);
    host.addView(actions, new LinearLayout.LayoutParams(-1, Ui.dp(this, 42)));
    cleartext.setVisibility(
        url.getText().toString().trim().toLowerCase(Locale.ROOT).startsWith("http://")
            ? View.VISIBLE
            : View.GONE);
    url.addTextChangedListener(
        watcher(
            () ->
                cleartext.setVisibility(
                    url.getText().toString().trim().toLowerCase(Locale.ROOT).startsWith("http://")
                        ? View.VISIBLE
                        : View.GONE)));
    java.util.function.Supplier<Models.Server> value =
        () -> {
          Integer rate =
              bitrate.getSelectedItemPosition() == 0
                  ? null
                  : new Integer[] {0, 320, 192, 128}[bitrate.getSelectedItemPosition()];
          return new Models.Server(
              existing == null ? UUID.randomUUID().toString() : existing.id,
              name.getText().toString().trim(),
              Format.normalizeUrl(url.getText().toString()),
              user.getText().toString().trim(),
              pass.getText().toString(),
              rate);
        };
    Subsonic.Call[] ping = {null};
    test.setOnClickListener(
        v -> {
          Models.Server s = value.get();
          String urlError = Format.serverUrlError(s.url);
          if (urlError != null) {
            status.setText(urlError);
            return;
          }
          if (ping[0] != null) ping[0].cancel();
          status.setText("Connecting...");
          test.setEnabled(false);
          ping[0] =
              api.ping(
                  s,
                  x ->
                      runOnUiThread(
                          () -> {
                            if (dialog != null && !dialog.isShowing()) return;
                            status.setTextColor(Ui.GOLD);
                            status.setText("Connected");
                            test.setText("Connected");
                            test.setEnabled(true);
                          }),
                  x ->
                      runOnUiThread(
                          () -> {
                            if (dialog != null && !dialog.isShowing()) return;
                            status.setTextColor(Ui.DANGER);
                            status.setText(x);
                            test.setEnabled(true);
                          }));
          track(ping[0]);
        });
    save.setOnClickListener(
        v -> {
          Models.Server s = value.get();
          String urlError = Format.serverUrlError(s.url);
          if (s.name.isEmpty() || s.username.isEmpty() || s.password.isEmpty()) {
            status.setText("Complete every required field.");
            return;
          }
          if (urlError != null) {
            status.setText(urlError);
            return;
          }
          store.save(s);
          String storageError = store.consumeError();
          if (storageError != null) {
            status.setText(storageError);
            return;
          }
          if (existing != null && server().id.equals(existing.id)) player.setServer(server());
          if (dialog != null) dialog.dismiss();
          if (setup) {
            player.setServer(store.active());
            buildShell("home");
          } else show("settings");
        });
  }

  private LinearLayout page(boolean scrollable) {
    LinearLayout p = column();
    p.setPadding(Ui.dp(this, 24), Ui.dp(this, 22), Ui.dp(this, 24), Ui.dp(this, 96));
    return p;
  }

  private LinearLayout column() {
    LinearLayout p = new LinearLayout(this);
    p.setOrientation(LinearLayout.VERTICAL);
    return p;
  }

  private ScrollView scroll() {
    ScrollView s = new ScrollView(this);
    s.setFillViewport(true);
    s.setBackgroundColor(Color.TRANSPARENT);
    s.setClipToPadding(false);
    return s;
  }

  private RecyclerView grid() {
    RecyclerView r = new RecyclerView(this);
    r.setLayoutManager(new GridLayoutManager(this, 7));
    r.setNestedScrollingEnabled(false);
    r.setPadding(0, Ui.dp(this, 18), 0, 0);
    r.setClipToPadding(false);
    r.setBackgroundColor(Color.TRANSPARENT);
    return r;
  }

  private void setGridHeight(RecyclerView grid, int count) {
    ViewGroup.LayoutParams params = grid.getLayoutParams();
    params.height = Ui.dp(this, Ui.gridHeight(count));
    grid.setLayoutParams(params);
  }

  private void setSongListHeight(RecyclerView list, int count) {
    ViewGroup.LayoutParams params = list.getLayoutParams();
    params.height = Ui.songListHeight(this, count);
    list.setLayoutParams(params);
  }

  private void setPaginationEnabled(Button button, boolean enabled) {
    button.setEnabled(enabled);
    button.setAlpha(enabled ? 1f : .28f);
  }

  private RecyclerView list() {
    RecyclerView r = new RecyclerView(this);
    r.setLayoutManager(new LinearLayoutManager(this));
    r.setBackgroundColor(Color.TRANSPARENT);
    return r;
  }

  private EditText input(String hint) {
    EditText e = plainInput(hint, 13);
    e.setBackground(Ui.background(Color.rgb(16, 16, 14), 6, Color.rgb(59, 58, 52), 1, this));
    e.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
    return e;
  }

  private EditText plainInput(String hint, int size) {
    EditText e = new EditText(this);
    e.setHint(hint);
    e.setHintTextColor(Ui.QUIET);
    e.setTextColor(Ui.INK);
    e.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(size));
    e.setTypeface(Ui.sans(this, 400));
    e.setSingleLine();
    e.setBackgroundColor(Color.TRANSPARENT);
    e.setPadding(Ui.dp(this, 15), 0, Ui.dp(this, 15), 0);
    return e;
  }

  private EditText filterInput(String hint) {
    EditText e = input(hint);
    e.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
    e.setCompoundDrawablePadding(Ui.dp(this, 8));
    e.setContentDescription(hint);
    return e;
  }

  private LinearLayout field(String label, View input) {
    LinearLayout field = column();
    field.addView(
        Ui.weighted(this, label, 11, Ui.MUTED, 600),
        new LinearLayout.LayoutParams(-1, Ui.dp(this, 17)));
    field.addView(input, new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
    return field;
  }

  private LinearLayout formRow() {
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.BOTTOM);
    return row;
  }

  private LinearLayout.LayoutParams sectionTitleParams() {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Ui.dp(this, 42));
    p.topMargin = Ui.dp(this, 18);
    return p;
  }

  private LinearLayout.LayoutParams spaced(int height, int top) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Ui.dp(this, height));
    p.topMargin = Ui.dp(this, top);
    return p;
  }

  private Button backButton() {
    Button back = Ui.button(this, "Back", false);
    back.setTextColor(Ui.MUTED);
    back.setBackground(Ui.ripple(this, Color.TRANSPARENT, 6, Color.TRANSPARENT));
    back.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_chevron_left, 0, 0, 0);
    back.setContentDescription("Back");
    back.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    back.setOnClickListener(
        v -> {
          Route destination =
              detailBackStack.isEmpty()
                  ? new Route("home", null, 0)
                  : detailBackStack.removeLast();
          navigate(destination);
        });
    return back;
  }

  private ProgressBar progress(ViewGroup host, String copy) {
    ProgressBar p = spinner(24);
    p.setContentDescription(copy);
    host.addView(p, new LinearLayout.LayoutParams(-1, Ui.dp(this, 70)));
    return p;
  }

  private ProgressBar spinner(int size) {
    ProgressBar p = new ProgressBar(this);
    p.setIndeterminateTintList(ColorStateList.valueOf(Ui.GOLD));
    p.setIndeterminate(true);
    return p;
  }

  private ImageButton playerButton(int icon, String description) {
    ImageButton b = Ui.icon(this, icon, description);
    b.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
    b.setBackground(Ui.background(Ui.GOLD, 40, this));
    return b;
  }

  private View errorPanel(String message, Runnable retry) {
    LinearLayout panel = new LinearLayout(this);
    panel.setGravity(Gravity.CENTER_VERTICAL);
    panel.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 8), 0);
    panel.setBackground(
        Ui.background(Color.argb(46, 117, 46, 33), 7, Color.argb(64, 232, 136, 115), 1, this));
    TextView copy =
        Ui.text(
            this,
            message == null
                ? "Could not reach this server. Check its address and network."
                : message,
            13,
            Color.rgb(241, 180, 165));
    panel.addView(copy, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1));
    if (retry != null) {
      Button button = Ui.button(this, "Retry", false);
      button.setTextColor(Color.rgb(241, 180, 165));
      button.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_refresh, 0, 0, 0);
      button.setOnClickListener(v -> retry.run());
      panel.addView(button, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 44)));
    }
    return panel;
  }

  private void error(ViewGroup host, String message, Runnable retry) {
    host.addView(
        errorPanel(message, retry),
        Math.min(1, host.getChildCount()),
        new ViewGroup.LayoutParams(-1, Ui.dp(this, 48)));
  }

  private void showStoreError() {
    String message = store.consumeError();
    if (message != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
  }

  private TextWatcher watcher(Runnable action) {
    return new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

      public void onTextChanged(CharSequence s, int start, int before, int count) {
        action.run();
      }

      public void afterTextChanged(Editable e) {}
    };
  }

  private void installNowPlayingSwipe(ImageView artwork) {
    float[] start = new float[2];
    artwork.setClickable(true);
    artwork.setOnTouchListener(
        (view, event) -> {
          switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
              start[0] = event.getRawX();
              start[1] = event.getRawY();
              view.animate().cancel();
              return true;
            }
            case MotionEvent.ACTION_MOVE -> {
              float dx = event.getRawX() - start[0], dy = event.getRawY() - start[1];
              view.setTranslationY(
                  dy > 0 && dy >= Math.abs(dx) ? Math.min(dy, Ui.dp(this, 120)) : 0);
              return true;
            }
            case MotionEvent.ACTION_UP -> {
              float dx = event.getRawX() - start[0], dy = event.getRawY() - start[1];
              if (GestureRules.isDeliberateDownwardSwipe(dx, dy, Ui.dp(this, 72)))
                view.animate()
                    .translationY(Ui.dp(this, 145))
                    .setDuration(100)
                    .withEndAction(this::dismissNowPlaying)
                    .start();
               else {
                 resetArtwork(view);
                 view.performClick();
               }
              return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
              resetArtwork(view);
              return true;
            }
            default -> {
              return true;
            }
          }
        });
  }

  private void resetArtwork(View artwork) {
    artwork.animate().translationY(0).setDuration(180).withEndAction(null).start();
  }

  private String visualizationMode() {
    return getPreferences(MODE_PRIVATE).getString("visualization_mode", "cover");
  }

  private boolean visualizationShowsTime() {
    return getPreferences(MODE_PRIVATE).getBoolean("visualization_show_time", true);
  }

  private boolean visualizationFitsCover() {
    return "fit".equals(getPreferences(MODE_PRIVATE).getString("visualization_cover_layout", "fill"));
  }

  private void openVisualization(Models.Song song) {
    if (drawer == null || !drawer.isAttachedToWindow()) return;
    if (visualizationOverlay != null) {
      if (visualizationOverlay.getParent() == drawer && visualizationOverlay.isShown()) return;
      closeVisualization();
    }
    visualizationSystemUiVisibility = getWindow().getDecorView().getSystemUiVisibility();
    visualizationOverlay = new FrameLayout(this);
    visualizationOverlay.setBackgroundColor(Color.BLACK);
    visualizationOverlay.setOnClickListener(v -> closeVisualization());
    drawer.addView(visualizationOverlay, new DrawerLayout.LayoutParams(-1, -1));
    updateKeepScreenOn();
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    renderVisualization(song);
  }

  private void renderVisualization(Models.Song song) {
    if (visualizationOverlay == null) return;
    releaseVisualizationVideo();
    visualizationOverlay.removeAllViews();
    visualizationClock = null;
    visualizationCover = null;
    if ("night-woods".equals(visualizationMode())) {
      TextureView video = new TextureView(this);
      video.setSurfaceTextureListener(
          new TextureView.SurfaceTextureListener() {
            public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
              if (visualizationOverlay != null && video.getParent() == visualizationOverlay)
                startVisualizationVideo(texture, song);
            }

            public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {}

            public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
              if (visualizationOverlay != null && video.getParent() == visualizationOverlay)
                releaseVisualizationVideo();
              return true;
            }

            public void onSurfaceTextureUpdated(SurfaceTexture texture) {}
          });
      video.setOnClickListener(v -> closeVisualization());
      visualizationOverlay.addView(video, new FrameLayout.LayoutParams(-1, -1));
    } else renderCoverVisualization(song);
    updateVisualizationClock();
    ImageButton settings = Ui.icon(this, R.drawable.ic_settings, "Visualization settings");
    settings.setAlpha(.5f);
    settings.setElevation(Ui.dp(this, 12));
    settings.setColorFilter(Color.WHITE);
    settings.setBackground(Ui.background(Color.argb(180, 0, 0, 0), 28, this));
    settings.setOnClickListener(v -> showVisualizationSettings(song));
    FrameLayout.LayoutParams settingsParams =
        new FrameLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60), Gravity.TOP | Gravity.END);
    settingsParams.setMargins(0, Ui.dp(this, 16), Ui.dp(this, 16), 0);
    visualizationOverlay.addView(settings, settingsParams);
    visualizationOverlay.post(() -> {
      settings.bringToFront();
      settings.setVisibility(View.VISIBLE);
    });
  }

  private void renderCoverVisualization(Models.Song song) {
    releaseVisualizationVideo();
    Ui.ArtworkView cover = new Ui.ArtworkView(this, false);
    cover.setContentDescription((song.album.isEmpty() ? song.title : song.album) + " visualization");
    cover.setScaleType(visualizationFitsCover() ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
    cover.setBackgroundColor(Color.BLACK);
    // ArtworkView normally has elevation, which would draw it above the clock.
    cover.setElevation(0);
    cover.setOnClickListener(v -> closeVisualization());
    images.load(
        cover,
        api.artwork(server(), song.coverArt, store.reducedArtwork() ? 700 : 1400),
        store.reducedArtwork() ? 700 : 1400);
    if (visualizationOverlay != null) {
      visualizationOverlay.addView(cover, 0, new FrameLayout.LayoutParams(-1, -1));
      visualizationCover = cover;
    }
  }

  private void startVisualizationVideo(SurfaceTexture texture, Models.Song song) {
    if (visualizationOverlay == null) return;
    try {
      visualizationSurface = new Surface(texture);
      MediaPlayer media = new MediaPlayer();
      visualizationPlayer = media;
      media.setSurface(visualizationSurface);
      media.setDataSource(
          this,
          Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.steven_and_alex_in_the_night_woods));
      media.setLooping(true);
      media.setVolume(0f, 0f);
      media.setOnPreparedListener(value -> {
        if (value == visualizationPlayer) value.start();
      });
      media.setOnErrorListener(
          (value, what, extra) -> {
            if (value == visualizationPlayer) renderCoverVisualization(song);
            return true;
          });
      media.prepareAsync();
    } catch (Exception ignored) {
      renderCoverVisualization(song);
    }
  }

  private void releaseVisualizationVideo() {
    if (visualizationPlayer != null) {
      MediaPlayer old = visualizationPlayer;
      visualizationPlayer = null;
      old.setOnPreparedListener(null);
      old.setOnErrorListener(null);
      old.release();
    }
    if (visualizationSurface != null) {
      visualizationSurface.release();
      visualizationSurface = null;
    }
  }

  private void updateVisualizationClock() {
    if (visualizationOverlay == null) return;
    if (visualizationClock != null) visualizationOverlay.removeView(visualizationClock);
    visualizationClock = null;
    if (!visualizationShowsTime()) return;
    TextClock clock = new TextClock(this);
    clock.setFormat12Hour("h:mm");
    clock.setFormat24Hour("HH:mm");
    clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(64));
    clock.setTextColor(Color.WHITE);
    clock.setTypeface(Ui.sans(this, 600));
    clock.setGravity(Gravity.CENTER);
    clock.setIncludeFontPadding(false);
    clock.setBackground(Ui.background(Color.argb(150, 0, 0, 0), 12, this));
    clock.setOnClickListener(v -> {});
    clock.setElevation(Ui.dp(this, 16));
    FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
        Ui.dp(this, 320), Ui.dp(this, 104), Gravity.TOP | Gravity.START);
    params.setMargins(Ui.dp(this, 16), Ui.dp(this, 16), 0, 0);
    visualizationOverlay.addView(clock, params);
    visualizationClock = clock;
  }

  private void showVisualizationSettings(Models.Song song) {
    String[] labels = {"Album cover", "Steven and Alex in the Night Woods"};
    int checked = "night-woods".equals(visualizationMode()) ? 1 : 0;
    LinearLayout options = new LinearLayout(this);
    options.setOrientation(LinearLayout.VERTICAL);
    options.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), 0);
    RadioGroup modes = new RadioGroup(this);
    for (int i = 0; i < labels.length; i++) {
      RadioButton mode = new RadioButton(this);
      mode.setId(View.generateViewId());
      mode.setText(labels[i]);
      mode.setTextColor(Ui.INK);
      mode.setButtonTintList(ColorStateList.valueOf(Ui.GOLD));
      mode.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(14));
      mode.setChecked(i == checked);
      modes.addView(mode, new RadioGroup.LayoutParams(-1, Ui.dp(this, 36)));
    }
    options.addView(modes);
    if (checked == 0) {
      TextView coverLabel = Ui.weighted(this, "Album artwork", 14, Ui.MUTED, 600);
      options.addView(coverLabel, new LinearLayout.LayoutParams(-1, Ui.dp(this, 32)));
      RadioGroup coverLayouts = new RadioGroup(this);
      String[] layouts = {"Fill screen", "Fit entire cover"};
      for (int i = 0; i < layouts.length; i++) {
        RadioButton layout = new RadioButton(this);
        layout.setId(View.generateViewId());
        layout.setText(layouts[i]);
        layout.setTextColor(Ui.INK);
        layout.setButtonTintList(ColorStateList.valueOf(Ui.GOLD));
        layout.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(14));
        layout.setChecked((i == 1) == visualizationFitsCover());
        coverLayouts.addView(layout, new RadioGroup.LayoutParams(-1, Ui.dp(this, 36)));
      }
      options.addView(coverLayouts);
      coverLayouts.setOnCheckedChangeListener((group, id) -> {
        boolean fit = group.indexOfChild(group.findViewById(id)) == 1;
        getPreferences(MODE_PRIVATE).edit()
            .putString("visualization_cover_layout", fit ? "fit" : "fill")
            .apply();
        if (visualizationCover != null)
          visualizationCover.setScaleType(fit ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
      });
    }
    CheckBox showTime = new CheckBox(this);
    showTime.setText("Show time");
    showTime.setTextColor(Ui.INK);
    showTime.setButtonTintList(ColorStateList.valueOf(Ui.GOLD));
    showTime.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(14));
    showTime.setChecked(visualizationShowsTime());
    options.addView(showTime, new LinearLayout.LayoutParams(-1, Ui.dp(this, 42)));
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle("Visualization")
            .setView(options)
            .setNegativeButton("Cancel", null)
            .create();
    modes.setOnCheckedChangeListener((group, id) -> {
      int which = group.indexOfChild(group.findViewById(id));
      getPreferences(MODE_PRIVATE).edit()
          .putString("visualization_mode", which == 1 ? "night-woods" : "cover")
          .apply();
      dialog.dismiss();
      renderVisualization(song);
    });
    showTime.setOnCheckedChangeListener((button, enabled) -> {
      getPreferences(MODE_PRIVATE).edit().putBoolean("visualization_show_time", enabled).apply();
      updateVisualizationClock();
    });
    dialog.setOnShowListener(
        ignored -> {
          if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Ui.SURFACE));
          int titleId = getResources().getIdentifier("alertTitle", "id", "android");
          TextView title = titleId == 0 ? null : dialog.findViewById(titleId);
          if (title != null) title.setTextColor(Ui.INK);
          dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Ui.MUTED);
        });
    dialog.show();
  }

  private void closeVisualization() {
    if (visualizationOverlay == null) return;
    FrameLayout overlay = visualizationOverlay;
    visualizationOverlay = null;
    visualizationClock = null;
    visualizationCover = null;
    releaseVisualizationVideo();
    if (overlay.getParent() instanceof ViewGroup parent) parent.removeView(overlay);
    updateKeepScreenOn();
    getWindow().getDecorView().setSystemUiVisibility(visualizationSystemUiVisibility);
  }

  private void dismissNowPlaying() {
    Route destination = nowReturnRoute == null ? new Route("home", null, 0) : nowReturnRoute;
    nowReturnRoute = null;
    navigate(destination);
  }

  private void navigate(Route route) {
    switch (route.screen()) {
      case "search" -> show("search");
      case "artists" -> showArtists(route.page());
      case "albums" -> showAlbums(route.page());
      case "genres" -> showGenres(route.page());
      case "genre" -> showGenre(route.id(), route.page());
      case "artist" -> showArtist(route.id());
      case "album" -> showAlbum(route.id());
      case "playlists" -> showPlaylists();
      case "playlist" -> showPlaylist(route.id());
      case "playlistEdit" -> showPlaylistEditor(route.id());
      case "playlistNew" -> showPlaylistEditor(null);
      case "bookAlbums" -> showAudiobooks(route.page(), null);
      case "bookAuthors" -> showAudiobookAuthors(route.page());
      case "bookAuthor" -> showAudiobookAuthor(route.id(), route.page());
      case "bookGenres" -> showAudiobookGenres(route.page());
      case "bookGenre" -> showAudiobookGenre(route.id(), audiobookGenreLabel(route.id()), route.page());
      case "audiobook" -> showAudiobook(route.id());
      case "settings" -> show("settings");
      case "now" -> show("now");
      default -> show("home");
    }
  }

  public void play(List<Models.Song> songs, int index) {
    audiobookPlayer.stop();
    player.playList(songs, index);
  }

  @Override
  public boolean playlistAvailable() { return !offlineMode && musicMode(); }

  @Override
  public void addToPlaylist(Models.Song song) { showPlaylistPicker(song); }

  @Override
  public String offlineState(Models.Song song) {
    return offline.state(server(), song.id);
  }

  @Override
  public void saveOffline(Models.Song song) {
    if (offlineMode) {
      Toast.makeText(this, "Reconnect to download this song.", Toast.LENGTH_SHORT).show();
      return;
    }
    Models.Album album = new Models.Album(songAlbumJson(song));
    offline.request(server(), song, album, true, false);
    DownloadWorker.enqueue(this, server(), song);
    refreshSongLists(content);
    Toast.makeText(this, "Downloading " + song.title, Toast.LENGTH_SHORT).show();
  }

  @Override
  public void removeOffline(Models.Song song) {
    DownloadWorker.cancelSong(this, server(), song.id);
    offline.removeSong(server(), song.id);
    refreshSongLists(content);
    Toast.makeText(this, "Download removed", Toast.LENGTH_SHORT).show();
  }

  private void saveAlbum(Models.Album album) {
    if (offlineMode) {
      Toast.makeText(this, "Reconnect to download this album.", Toast.LENGTH_SHORT).show();
      return;
    }
    for (Models.Song song : album.songs) {
      offline.request(server(), song, album, false, true);
      DownloadWorker.enqueue(this, server(), song);
    }
    Toast.makeText(this, "Downloading " + album.name, Toast.LENGTH_SHORT).show();
    showAlbum(album.id);
  }

  private void confirmClearDownloads() {
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle("Clear " + server().name + " downloads?")
            .setMessage(
                "This removes all downloaded songs and artwork for this server from this device."
                    + " You will need a network connection to listen to them again.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear downloads", (value, which) -> clearDownloads())
            .create();
    dialog.setOnShowListener(
        ignored -> {
          if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Ui.SURFACE));
          int titleId = getResources().getIdentifier("alertTitle", "id", "android");
          TextView title = titleId == 0 ? null : dialog.findViewById(titleId);
          TextView message = dialog.findViewById(android.R.id.message);
          if (title != null) title.setTextColor(Ui.INK);
          if (message != null) message.setTextColor(Ui.MUTED);
          dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Ui.MUTED);
          dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Ui.DANGER);
        });
    dialog.show();
  }

  private void clearDownloads() {
    if (player != null) player.stop();
    DownloadWorker.cancelServer(this, server());
    offline.clear(server());
    images.clear();
    Toast.makeText(this, "Downloads cleared", Toast.LENGTH_SHORT).show();
    show("settings");
  }

  private String formatBytes(long bytes) {
    if (bytes < 1024) return bytes + " B";
    if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024d);
    if (bytes < 1024L * 1024 * 1024)
      return String.format(Locale.US, "%.1f MB", bytes / (1024d * 1024));
    return String.format(Locale.US, "%.1f GB", bytes / (1024d * 1024 * 1024));
  }

  public void add(Models.Song song) {
    if (full()) Toast.makeText(this, "Queue full (200)", Toast.LENGTH_SHORT).show();
    else player.append(song);
  }

  public boolean full() {
    return queue.upcoming() >= QueueManager.MAX_UPCOMING;
  }

  public String currentId() {
    return queue.current() == null ? null : queue.current().id;
  }

  public boolean playing() {
    return player.playing();
  }

  @Override
  public void changed() {
    runOnUiThread(
        () -> {
          if (!bound) return;
          updateKeepScreenOn();
          boolean currentChanged =
              screen.equals("now") && queue.currentOccurrence() != nowOccurrence;
          boolean queueOpen = drawer != null && drawer.isDrawerOpen(Gravity.RIGHT);
          if (currentChanged) showNowPlaying();
          if (musicMode() && mini != null && (miniTitle == null || mini.getChildCount() == 0))
            buildMini();
          refreshPlayerViews();
          refreshSongLists(content);
          long revision = queue.revision();
          if (queueOpen && currentChanged) openQueue();
          else if (queueAdapter != null && revision != boundQueueRevision) {
            boundQueueRevision = revision;
            queueAdapter.notifyDataSetChanged();
          }
        });
  }

  @Override
  public void progress() {
    runOnUiThread(
        () -> {
          if (bound) refreshPlayerProgress();
        });
  }

  private void refreshSongLists(View view) {
    if (view instanceof RecyclerView recycler && recycler.getAdapter() instanceof Ui.SongAdapter)
      recycler.getAdapter().notifyDataSetChanged();
    if (view instanceof ViewGroup group)
      for (int i = 0; i < group.getChildCount(); i++) refreshSongLists(group.getChildAt(i));
  }

  private void refreshPlayerViews() {
    Models.Song s = queue.current();
    refreshMiniVisibility();
    if (s == null) {
      return;
    }
    refreshRepeatButton(nowRepeat);
    refreshRepeatButton(queueRepeat);
    refreshShuffleButton(nowShuffle);
    refreshShuffleButton(queueShuffle);
    int position = player.position();
    if (mini != null && miniTitle != null) {
      miniTitle.setText(s.title);
      miniArtist.setText(s.artist == null || s.artist.isEmpty() ? "Unknown artist" : s.artist);
      boolean loading = player.loading();
      miniLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
      miniPlay.setVisibility(loading ? View.INVISIBLE : View.VISIBLE);
      miniPlay.setImageResource(player.playing() ? R.drawable.ic_pause : R.drawable.ic_play);
      miniPlay.setContentDescription(player.playing() ? "Pause" : "Play");
      miniPrevious.setEnabled(queue.index() > 0 || position >= 5000);
      miniPrevious.setAlpha(miniPrevious.isEnabled() ? 1f : .25f);
      miniNext.setEnabled(queue.index() < queue.songs().size() - 1);
      miniNext.setAlpha(miniNext.isEnabled() ? 1f : .25f);
      String identity = server().id + "\u0000" + s.id + "\u0000100";
      if (!identity.equals(miniArtworkIdentity)) {
        miniArtworkIdentity = identity;
        images.load(miniArt, api.artwork(server(), s.coverArt, 100), 100);
      }
    }
    if (nowSeek != null && screen.equals("now")) {
      boolean loading = player.loading();
      nowLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
      nowPlay.setVisibility(loading ? View.INVISIBLE : View.VISIBLE);
      nowPlay.setImageResource(player.playing() ? R.drawable.ic_pause : R.drawable.ic_play);
      nowPlay.setContentDescription(player.playing() ? "Pause" : "Play");
    }
    refreshPlayerProgress();
  }

  private ImageButton repeatButton() {
    ImageButton button = Ui.icon(this, R.drawable.ic_repeat, "Enable repeat");
    button.setOnClickListener(v -> player.toggleRepeat());
    refreshRepeatButton(button);
    return button;
  }

  private void refreshRepeatButton(ImageButton button) {
    if (button == null || player == null) return;
    boolean enabled = player.repeatEnabled();
    button.setColorFilter(enabled ? Ui.GOLD : Ui.INK);
    button.setBackground(
        Ui.ripple(
            this,
            Color.TRANSPARENT,
            24,
            enabled ? Ui.GOLD : Color.TRANSPARENT));
    button.setContentDescription(enabled ? "Disable repeat" : "Enable repeat");
    button.setActivated(enabled);
  }

  private ImageButton shuffleButton() {
    ImageButton button = Ui.icon(this, R.drawable.ic_shuffle, "Enable shuffle");
    button.setOnClickListener(v -> player.toggleShuffle());
    refreshShuffleButton(button);
    return button;
  }

  private void refreshShuffleButton(ImageButton button) {
    if (button == null || player == null) return;
    boolean enabled = player.shuffleEnabled();
    button.setColorFilter(enabled ? Ui.GOLD : Ui.INK);
    button.setBackground(
        Ui.ripple(
            this,
            Color.TRANSPARENT,
            24,
            enabled ? Ui.GOLD : Color.TRANSPARENT));
    button.setContentDescription(enabled ? "Disable shuffle" : "Enable shuffle");
    button.setActivated(enabled);
  }

  private void requestToggle(View ignored) {
    if (player == null || player.loading()) return;
    pendingPlaying = pendingPlaying == null ? !player.playing() : !pendingPlaying;
    setPlaybackButtons(pendingPlaying);
    main.removeCallbacks(pendingToggle);
    main.postDelayed(pendingToggle, 32);
  }

  private void runPendingToggle() {
    if (player == null || pendingPlaying == null) return;
    boolean target = pendingPlaying;
    pendingPlaying = null;
    if (target != player.playing()) player.toggle();
  }

  private void setPlaybackButtons(boolean playing) {
    int icon = playing ? R.drawable.ic_pause : R.drawable.ic_play;
    String label = playing ? "Pause" : "Play";
    if (miniPlay != null) {
      miniPlay.setImageResource(icon);
      miniPlay.setContentDescription(label);
    }
    if (nowPlay != null) {
      nowPlay.setImageResource(icon);
      nowPlay.setContentDescription(label);
    }
  }

  private void refreshPlayerProgress() {
    int duration = player.duration(), position = player.position();
    if (mini != null && miniProgress != null) {
      ViewGroup.LayoutParams pp = miniProgress.getLayoutParams();
      pp.width =
          duration <= 0
              ? 0
              : Math.round(
                  (mini.getWidth() > 0 ? mini.getWidth() : Ui.dp(this, 936))
                      * Math.min(1f, position / (float) duration));
      miniProgress.setLayoutParams(pp);
      if (miniPrevious != null) {
        miniPrevious.setEnabled(queue.index() > 0 || position >= 5000);
        miniPrevious.setAlpha(miniPrevious.isEnabled() ? 1f : .25f);
      }
    }
    if (nowSeek != null && screen.equals("now")) {
      if (!Boolean.TRUE.equals(nowSeek.getTag())) {
        nowSeek.setMax(Math.max(1, duration));
        nowSeek.setProgress(Math.min(position, Math.max(1, duration)));
      }
      nowTime.setText(Format.time(position / 1000d));
      nowRemaining.setText("-" + Format.time(Math.max(0, duration - position) / 1000d));
    }
  }

  @Override
  public void error(String message) {
    runOnUiThread(
        () -> {
          if (!bound) return;
          if (nowError != null) nowError.setText(message);
          else if (message != null && !message.isEmpty())
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });
  }

  @Override
  protected void onStop() {
    closeVisualization();
    audiobookPlayer.activityStopping();
    if (bound) player.removeClient(this);
    if (bindingRequested) {
      unbindService(playbackConnection);
      bindingRequested = false;
    }
    bound = false;
    player = null;
    queue = null;
    super.onStop();
  }

  @Override
  public void onBackPressed() {
    if (visualizationOverlay != null) {
      closeVisualization();
      return;
    }
    if (drawer != null && drawer.isDrawerOpen(Gravity.RIGHT)) {
      drawer.closeDrawer(Gravity.RIGHT);
      return;
    }
    if (screen.equals("now")) {
      dismissNowPlaying();
      return;
    }
    if (screen.equals("artist")
        || screen.equals("album")
        || screen.equals("genre")
        || screen.equals("playlist")
        || screen.equals("bookAuthor")
        || screen.equals("bookGenre")
        || screen.equals("audiobook")) {
      Route destination =
          detailBackStack.isEmpty() ? new Route("home", null, 0) : detailBackStack.removeLast();
      navigate(destination);
      return;
    }
    if (screen.equals("playlistEdit") || screen.equals("playlistNew")) {
      finishPlaylistEdit();
      return;
    }
    if (!screen.equals("home")) {
      show("home");
      return;
    }
    super.onBackPressed();
  }

  @Override
  protected void onDestroy() {
    destroyed = true;
    if (playlistEdit != null) {
      if (playlistEdit.nameTimer != null) main.removeCallbacks(playlistEdit.nameTimer);
      if (playlistEdit.searchTimer != null) main.removeCallbacks(playlistEdit.searchTimer);
      if (playlistEdit.searchCall != null) playlistEdit.searchCall.cancel();
      playlistEdit = null;
    }
    cancelCalls();
    audiobookPlayer.release();
    if (bound) player.removeClient(this);
    if (bindingRequested) {
      unbindService(playbackConnection);
      bindingRequested = false;
    }
    bound = false;
    api.shutdown();
    images.shutdown();
    if (networkMonitor != null) networkMonitor.close();
    try {
      unregisterReceiver(offlineChanges);
    } catch (Exception ignored) {
    }
    offline.close();
    super.onDestroy();
  }

  private final class SwitchView extends View {
    boolean checked;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    SwitchView(boolean checked) {
      super(MainActivity.this);
      this.checked = checked;
      setClickable(true);
    }

    @Override
    protected void onDraw(Canvas c) {
      paint.setColor(checked ? Color.argb(71, 230, 184, 92) : Ui.RAISED);
      c.drawRoundRect(0, 0, getWidth(), getHeight(), getHeight() / 2f, getHeight() / 2f, paint);
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeWidth(Ui.dp(MainActivity.this, 1));
      paint.setColor(checked ? Color.argb(140, 230, 184, 92) : Ui.LINE);
      c.drawRoundRect(
          .5f, .5f, getWidth() - .5f, getHeight() - .5f, getHeight() / 2f, getHeight() / 2f, paint);
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(checked ? Ui.GOLD : Ui.MUTED);
      float r = Ui.px(9.5f), x = checked ? getWidth() - Ui.px(13) : Ui.px(13);
      c.drawCircle(x, getHeight() / 2f, r, paint);
    }
  }

  private final class StoryLayout extends LinearLayout {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    StoryLayout() {
      super(MainActivity.this);
      setOrientation(VERTICAL);
      setWillNotDraw(false);
      setBackground(
          new GradientDrawable(
              GradientDrawable.Orientation.TL_BR, new int[] {Color.rgb(29, 27, 22), Ui.BG}));
    }

    @Override
    protected void onDraw(Canvas c) {
      paint.setShader(
          new android.graphics.RadialGradient(
              getWidth() * .1f,
              getHeight() * .9f,
              Ui.px(210),
              Color.rgb(101, 72, 42),
              Color.TRANSPARENT,
              android.graphics.Shader.TileMode.CLAMP));
      c.drawRect(0, 0, getWidth(), getHeight(), paint);
      paint.setShader(null);
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeWidth(Ui.dp(MainActivity.this, 1));
      float cx = getWidth() + Ui.px(155), cy = getHeight() + Ui.px(180), radius = Ui.px(340);
      for (float inset : new float[] {0, .09f, .2f, .32f, .45f}) {
        paint.setColor(Color.argb(inset == 0 ? 46 : 28, 230, 184, 92));
        c.drawCircle(cx, cy, radius * (1 - inset), paint);
      }
      paint.setStyle(Paint.Style.FILL);
      super.onDraw(c);
    }
  }

  private final class GlowFrame extends FrameLayout {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    GlowFrame() {
      super(MainActivity.this);
      setWillNotDraw(false);
    }

    @Override
    protected void onDraw(Canvas c) {
      paint.setShader(
          new android.graphics.RadialGradient(
              getWidth() * .72f,
              getHeight() / 2f,
              Ui.px(170),
              Color.argb(64, 182, 124, 54),
              Color.TRANSPARENT,
              android.graphics.Shader.TileMode.CLAMP));
      c.drawCircle(getWidth() * .72f, getHeight() / 2f, Ui.px(170), paint);
      paint.setShader(null);
      super.onDraw(c);
    }
  }
}

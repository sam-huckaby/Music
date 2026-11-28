package com.samhuckaby.music;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import java.util.List;
import java.util.Locale;

final class Ui {
  static final int BG = 0xFF11110F,
      SURFACE = 0xFF191916,
      RAISED = 0xFF22221E,
      INK = 0xFFF3EEE4,
      MUTED = 0xFFAAA79F,
      QUIET = 0xFF77756F,
      GOLD = 0xFFE6B85C,
      GOLD_DARK = 0xFFBD8537,
      DANGER = 0xFFE88873,
      LINE = 0x17FFFFFF;
  private static float scale = 1f;

  private Ui() {}

  /** Maps the canonical 960x480 CSS composition directly to physical window pixels. */
  static void calibrate(android.app.Activity activity) {
    int width, height;
    if (android.os.Build.VERSION.SDK_INT >= 30) {
      android.graphics.Rect b = activity.getWindowManager().getCurrentWindowMetrics().getBounds();
      width = b.width();
      height = b.height();
    } else {
      DisplayMetrics metrics = new DisplayMetrics();
      activity.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
      width = metrics.widthPixels;
      height = metrics.heightPixels;
    }
    scale = Math.min(width / 960f, height / 480f);
  }

  static int dp(Context ignored, int designPx) {
    return Math.round(designPx * scale);
  }

  static float px(float designPx) {
    return designPx * scale;
  }

  static boolean miniPlayerVisible(String screen, boolean hasCurrentSong) {
    return hasCurrentSong && !"now".equals(screen);
  }

  static Typeface sans(Context c, int weight) {
    return Typeface.create(c.getResources().getFont(R.font.dm_sans), weight, false);
  }

  static Typeface serif(Context c, int weight) {
    return Typeface.create(c.getResources().getFont(R.font.newsreader), weight, false);
  }

  static TextView text(Context c, String value, int size, int color) {
    TextView t = new TextView(c);
    t.setText(value);
    t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
    t.setTextColor(color);
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setFontFeatureSettings("kern");
    t.setTypeface(sans(c, 400));
    t.setIncludeFontPadding(false);
    return t;
  }

  static TextView weighted(Context c, String value, int size, int color, int weight) {
    TextView t = text(c, value, size, color);
    t.setTypeface(sans(c, weight));
    return t;
  }

  static TextView heading(Context c, String value, int size) {
    TextView t = text(c, value, size, INK);
    t.setTypeface(serif(c, 600));
    return t;
  }

  static TextView eyebrow(Context c, String value) {
    TextView t = weighted(c, value.toUpperCase(Locale.ROOT), 11, GOLD, 700);
    t.setLetterSpacing(.18f);
    return t;
  }

  static Button button(Context c, String value, boolean primary) {
    Button b = new Button(c);
    b.setText(value);
    b.setTextColor(primary ? Color.rgb(23, 20, 14) : INK);
    b.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(13));
    b.setTypeface(sans(c, 700));
    b.setAllCaps(false);
    b.setGravity(Gravity.CENTER);
    b.setMinHeight(0);
    b.setMinWidth(0);
    b.setPadding(dp(c, 14), 0, dp(c, 14), 0);
    b.setStateListAnimator(null);
    b.setBackground(
        ripple(c, primary ? GOLD : Color.TRANSPARENT, 6, primary ? GOLD : Color.rgb(75, 73, 66)));
    return b;
  }

  static ImageButton icon(Context c, int drawable, String description) {
    ImageButton b = new ImageButton(c);
    b.setImageResource(drawable);
    b.setImageTintList(null);
    b.setContentDescription(description);
    b.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
    b.setScaleType(ImageView.ScaleType.FIT_CENTER);
    b.setBackground(ripple(c, Color.TRANSPARENT, 24, Color.TRANSPARENT));
    b.setColorFilter(null);
    b.setStateListAnimator(null);
    return b;
  }

  static void padding(View v, int all) {
    int p = dp(v.getContext(), all);
    v.setPadding(p, p, p, p);
  }

  static GradientDrawable background(int color, float radius, Context c) {
    return background(color, radius, Color.TRANSPARENT, 0, c);
  }

  static GradientDrawable background(
      int color, float radius, int strokeColor, int stroke, Context c) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(px(radius));
    if (stroke > 0) g.setStroke(dp(c, stroke), strokeColor);
    return g;
  }

  static GradientDrawable verticalGradient(Context c, int top, int bottom, float radius) {
    GradientDrawable g =
        new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {top, bottom});
    g.setCornerRadius(px(radius));
    return g;
  }

  static android.graphics.drawable.Drawable ripple(Context c, int color, float radius, int stroke) {
    GradientDrawable base =
        background(color, radius, stroke, stroke == Color.TRANSPARENT ? 0 : 1, c);
    return new RippleDrawable(ColorStateList.valueOf(Color.argb(30, 255, 255, 255)), base, null);
  }

  static View divider(Context c) {
    View line = new View(c);
    line.setBackgroundColor(LINE);
    return line;
  }

  static Drawable bottomBorder(Context c) {
    return new Drawable() {
      private final Paint paint = new Paint();

      public void draw(Canvas canvas) {
        paint.setColor(LINE);
        canvas.drawRect(
            getBounds().left,
            getBounds().bottom - dp(c, 1),
            getBounds().right,
            getBounds().bottom,
            paint);
      }

      public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
      }

      public void setColorFilter(android.graphics.ColorFilter filter) {
        paint.setColorFilter(filter);
      }

      public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
      }
    };
  }

  static int gridHeight(int itemCount) {
    if (itemCount <= 0) return 18;
    int rows = (itemCount + 6) / 7;
    return 18 + rows * 160 + (rows - 1) * 20;
  }

  static int songListHeight(int itemCount) {
    return songListHeight(1f, itemCount);
  }

  static int songListHeight(float scale, int itemCount) {
    int rowHeight = Math.round(53 * scale);
    int dividerHeight = Math.round(scale);
    return Math.max(0, itemCount) * (rowHeight + dividerHeight);
  }

  static int songListHeight(Context c, int itemCount) {
    return songListHeight(scale, itemCount);
  }

  static final class ArtworkView extends ImageView {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean round;

    ArtworkView(Context c, boolean round) {
      super(c);
      this.round = round;
      setScaleType(ScaleType.CENTER_CROP);
      setBackgroundColor(RAISED);
      setClipToOutline(true);
      setOutlineProvider(round ? new OvalOutline() : new RoundedOutline(5));
      setElevation(dp(c, 8));
      setContentDescription(round ? "Artist artwork" : "Album artwork");
    }

    @Override
    protected void onDraw(Canvas canvas) {
      if (getDrawable() == null) {
        paint.setShader(
            new RadialGradient(
                getWidth() * .35f,
                getHeight() * .3f,
                Math.max(getWidth(), getHeight()) * .72f,
                new int[] {Color.rgb(57, 54, 47), Color.rgb(30, 30, 27)},
                null,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, px(2)));
        paint.setColor(Color.rgb(105, 100, 89));
        float r = Math.min(getWidth(), getHeight()) * .17f;
        canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r, paint);
        canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r * .32f, paint);
        paint.setStyle(Paint.Style.FILL);
      }
      super.onDraw(canvas);
    }
  }

  static final class RoundedOutline extends ViewOutlineProvider {
    private final float radius;

    RoundedOutline(float radius) {
      this.radius = radius;
    }

    public void getOutline(View v, android.graphics.Outline o) {
      o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(radius));
    }
  }

  static final class OvalOutline extends ViewOutlineProvider {
    public void getOutline(View v, android.graphics.Outline o) {
      o.setOval(0, 0, v.getWidth(), v.getHeight());
    }
  }

  interface CardClick<T> {
    void click(T item);
  }

  static final class CardAdapter<T> extends RecyclerView.Adapter<CardHolder> {
    private List<T> items;
    private final ImageLoader images;
    private final Subsonic api;
    private final Models.Server server;
    private final boolean artist, reduced;
    private final CardClick<T> click;

    CardAdapter(
        List<T> items,
        ImageLoader images,
        Subsonic api,
        Models.Server server,
        boolean artist,
        boolean reduced,
        CardClick<T> click) {
      this.items = items;
      this.images = images;
      this.api = api;
      this.server = server;
      this.artist = artist;
      this.reduced = reduced;
      this.click = click;
    }

    void setItems(List<T> value) {
      items = value;
      notifyDataSetChanged();
    }

    public CardHolder onCreateViewHolder(ViewGroup p, int type) {
      Context c = p.getContext();
      boolean grid =
          ((RecyclerView) p).getLayoutManager()
              instanceof androidx.recyclerview.widget.GridLayoutManager;
      LinearLayout box = new LinearLayout(c);
      box.setOrientation(LinearLayout.VERTICAL);
      box.setPadding(0, 0, dp(c, 13), 0);
      box.setLayoutParams(new RecyclerView.LayoutParams(dp(c, 129), dp(c, 160)));
      ArtworkView art = new ArtworkView(c, artist);
      box.addView(art, new LinearLayout.LayoutParams(dp(c, 116), dp(c, 116)));
      TextView title = weighted(c, "", 14, INK, 600);
      title.setSingleLine();
      title.setEllipsize(android.text.TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(dp(c, 116), dp(c, 17));
      tp.topMargin = dp(c, 11);
      box.addView(title, tp);
      TextView sub = text(c, "", 12, MUTED);
      sub.setSingleLine();
      sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(c, 116), dp(c, 14));
      sp.topMargin = dp(c, 2);
      box.addView(sub, sp);
      return new CardHolder(box, art, title, sub, grid);
    }

    public void onBindViewHolder(CardHolder h, int position) {
      T item = items.get(position);
      String id, cover, title, sub;
      if (artist) {
        Models.Artist a = (Models.Artist) item;
        id = a.id;
        cover = a.coverArt;
        title = a.name;
        sub = a.albumCount > 0 ? a.albumCount + " albums" : "Artist";
      } else {
        Models.Album a = (Models.Album) item;
        id = a.id;
        cover = a.coverArt;
        title = a.name;
        sub = a.artist == null || a.artist.isEmpty() ? "Unknown artist" : a.artist;
      }
      h.title.setText(title);
      h.sub.setText(sub);
      if (h.grid) {
        int rows = (items.size() + 6) / 7, row = position / 7;
        h.itemView.getLayoutParams().height =
            dp(h.itemView.getContext(), row < rows - 1 ? 180 : 160);
        h.itemView.requestLayout();
      }
      h.art.setContentDescription((artist ? title : title + " cover"));
      h.itemView.setContentDescription(title + ", " + sub);
      h.itemView.setOnClickListener(v -> click.click(item));
      images.load(
          h.art,
          api.artwork(server, cover == null || cover.isEmpty() ? id : cover, reduced ? 160 : 320),
          reduced ? 160 : 320);
    }

    public void onViewRecycled(CardHolder h) {
      images.cancel(h.art);
    }

    public int getItemCount() {
      return items.size();
    }
  }

  static final class CardHolder extends RecyclerView.ViewHolder {
    final ImageView art;
    final TextView title, sub;
    final boolean grid;

    CardHolder(View v, ImageView a, TextView t, TextView s, boolean grid) {
      super(v);
      art = a;
      title = t;
      sub = s;
      this.grid = grid;
    }
  }

  static final class GenreAdapter extends RecyclerView.Adapter<GenreHolder> {
    private final List<Models.Genre> genres;
    private final CardClick<Models.Genre> click;

    GenreAdapter(List<Models.Genre> genres, CardClick<Models.Genre> click) {
      this.genres = genres;
      this.click = click;
    }

    public GenreHolder onCreateViewHolder(ViewGroup parent, int type) {
      Context c = parent.getContext();
      boolean grid =
          ((RecyclerView) parent).getLayoutManager()
              instanceof androidx.recyclerview.widget.GridLayoutManager;
      LinearLayout box = new LinearLayout(c);
      box.setOrientation(LinearLayout.VERTICAL);
      box.setPadding(0, 0, dp(c, 13), 0);
      box.setLayoutParams(new RecyclerView.LayoutParams(dp(c, 129), dp(c, 160)));
      TextView circle = weighted(c, "", 30, INK, 700);
      circle.setGravity(Gravity.CENTER);
      box.addView(circle, new LinearLayout.LayoutParams(dp(c, 116), dp(c, 116)));
      TextView title = weighted(c, "", 14, INK, 600);
      title.setSingleLine();
      title.setEllipsize(android.text.TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams titleParams =
          new LinearLayout.LayoutParams(dp(c, 116), dp(c, 17));
      titleParams.topMargin = dp(c, 11);
      box.addView(title, titleParams);
      TextView sub = text(c, "", 12, MUTED);
      sub.setSingleLine();
      box.addView(sub, new LinearLayout.LayoutParams(dp(c, 116), dp(c, 16)));
      return new GenreHolder(box, circle, title, sub, grid);
    }

    public void onBindViewHolder(GenreHolder holder, int position) {
      Models.Genre genre = genres.get(position);
      holder.circle.setText(GenreRules.initials(genre.name));
      holder.circle.setTextSize(
          TypedValue.COMPLEX_UNIT_PX,
          px(GenreRules.initials(genre.name).length() > 4 ? 20 : 30));
      GradientDrawable background = background(GenreRules.color(genre.name), 58, holder.itemView.getContext());
      holder.circle.setBackground(background);
      holder.circle.setElevation(dp(holder.itemView.getContext(), 8));
      holder.title.setText(genre.name);
      holder.sub.setText(genre.albumCount + (genre.albumCount == 1 ? " album" : " albums"));
      holder.itemView.setContentDescription(genre.name + ", " + holder.sub.getText());
      holder.itemView.setOnClickListener(v -> click.click(genre));
      if (holder.grid) {
        int rows = (genres.size() + 6) / 7, row = position / 7;
        holder.itemView.getLayoutParams().height =
            dp(holder.itemView.getContext(), row < rows - 1 ? 180 : 160);
        holder.itemView.requestLayout();
      }
    }

    public int getItemCount() {
      return genres.size();
    }
  }

  static final class GenreHolder extends RecyclerView.ViewHolder {
    final TextView circle, title, sub;
    final boolean grid;

    GenreHolder(View item, TextView circle, TextView title, TextView sub, boolean grid) {
      super(item);
      this.circle = circle;
      this.title = title;
      this.sub = sub;
      this.grid = grid;
    }
  }

  static final class PlaylistAdapter extends RecyclerView.Adapter<GenreHolder> {
    private final List<Models.Playlist> playlists;
    private final Runnable create;
    private final CardClick<Models.Playlist> open;

    PlaylistAdapter(List<Models.Playlist> playlists, Runnable create, CardClick<Models.Playlist> open) {
      this.playlists = playlists;
      this.create = create;
      this.open = open;
    }

    public GenreHolder onCreateViewHolder(ViewGroup parent, int type) {
      Context c = parent.getContext();
      boolean grid = ((RecyclerView) parent).getLayoutManager() instanceof androidx.recyclerview.widget.GridLayoutManager;
      LinearLayout box = new LinearLayout(c);
      box.setOrientation(LinearLayout.VERTICAL);
      box.setPadding(0, 0, dp(c, 13), 0);
      box.setLayoutParams(new RecyclerView.LayoutParams(dp(c, 129), dp(c, 160)));
      TextView circle = weighted(c, "", 30, INK, 700);
      circle.setGravity(Gravity.CENTER);
      box.addView(circle, new LinearLayout.LayoutParams(dp(c, 116), dp(c, 116)));
      TextView title = weighted(c, "", 14, INK, 600);
      title.setSingleLine();
      title.setEllipsize(android.text.TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(dp(c, 116), dp(c, 17));
      tp.topMargin = dp(c, 11);
      box.addView(title, tp);
      TextView sub = text(c, "", 12, MUTED);
      box.addView(sub, new LinearLayout.LayoutParams(dp(c, 116), dp(c, 16)));
      return new GenreHolder(box, circle, title, sub, grid);
    }

    public void onBindViewHolder(GenreHolder holder, int position) {
      Context c = holder.itemView.getContext();
      if (position == 0) {
        holder.circle.setText("+");
        holder.circle.setTextColor(GOLD);
        holder.circle.setBackground(background(Color.rgb(35, 31, 23), 58, GOLD_DARK, 1, c));
        holder.title.setText("New playlist");
        holder.sub.setText("Create your own");
        holder.itemView.setContentDescription("Create playlist");
        holder.itemView.setOnClickListener(v -> create.run());
      } else {
        Models.Playlist playlist = playlists.get(position - 1);
        holder.circle.setText(PlaylistRules.initials(playlist.name));
        holder.circle.setTextColor(INK);
        holder.circle.setBackground(background(GenreRules.color(playlist.name), 58, c));
        holder.title.setText(PlaylistRules.preview(playlist.name));
        holder.sub.setText(playlist.songCount + (playlist.songCount == 1 ? " song" : " songs"));
        holder.itemView.setContentDescription(playlist.name + ", " + holder.sub.getText());
        holder.itemView.setOnClickListener(v -> open.click(playlist));
      }
      holder.circle.setElevation(dp(c, 8));
      if (holder.grid) {
        int rows = (getItemCount() + 6) / 7, row = position / 7;
        holder.itemView.getLayoutParams().height = dp(c, row < rows - 1 ? 180 : 160);
        holder.itemView.requestLayout();
      }
    }

    public int getItemCount() { return playlists.size() + 1; }
  }

  interface SongActions {
    void play(List<Models.Song> list, int index);

    void add(Models.Song song);

    default void addToPlaylist(Models.Song song) {}

    default boolean playlistAvailable() { return false; }

    boolean full();

    default String offlineState(Models.Song song) {
      return "";
    }

    default void saveOffline(Models.Song song) {}

    default void removeOffline(Models.Song song) {}

    default String currentId() {
      return null;
    }

    default boolean playing() {
      return false;
    }
  }

  static final class SongAdapter extends RecyclerView.Adapter<SongHolder> {
    private final List<Models.Song> songs;
    private final SongActions actions;
    private final Subtitle subtitle;

    interface Subtitle {
      String value(Models.Song song);
    }

    SongAdapter(List<Models.Song> songs, SongActions actions, Subtitle subtitle) {
      this.songs = songs;
      this.actions = actions;
      this.subtitle = subtitle;
    }

    public SongHolder onCreateViewHolder(ViewGroup p, int type) {
      Context c = p.getContext();
      LinearLayout shell = new LinearLayout(c);
      shell.setOrientation(LinearLayout.VERTICAL);
      LinearLayout row = new LinearLayout(c);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(dp(c, 8), 0, 0, 0);
      TextView number = text(c, "", 12, QUIET);
      number.setGravity(Gravity.CENTER);
      row.addView(number, new LinearLayout.LayoutParams(dp(c, 42), dp(c, 53)));
      LinearLayout copy = new LinearLayout(c);
      copy.setOrientation(LinearLayout.VERTICAL);
      copy.setGravity(Gravity.CENTER_VERTICAL);
      TextView title = weighted(c, "", 14, INK, 600);
      title.setSingleLine();
      title.setEllipsize(android.text.TextUtils.TruncateAt.END);
      TextView sub = text(c, "", 12, MUTED);
      sub.setSingleLine();
      sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
      copy.addView(title, new LinearLayout.LayoutParams(-1, dp(c, 19)));
      copy.addView(sub, new LinearLayout.LayoutParams(-1, dp(c, 17)));
      row.addView(copy, new LinearLayout.LayoutParams(0, dp(c, 53), 1));
      ImageView offline = new ImageView(c);
      offline.setImageResource(R.drawable.ic_check);
      offline.setScaleType(ImageView.ScaleType.CENTER);
      row.addView(offline, new LinearLayout.LayoutParams(dp(c, 32), dp(c, 53)));
      TextView duration = text(c, "", 12, QUIET);
      duration.setGravity(Gravity.CENTER);
      row.addView(duration, new LinearLayout.LayoutParams(dp(c, 55), dp(c, 53)));
      ImageButton more = icon(c, R.drawable.ic_more, "Track options");
      row.addView(more, new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
      shell.addView(row, new LinearLayout.LayoutParams(-1, dp(c, 53)));
      shell.addView(divider(c), new LinearLayout.LayoutParams(-1, dp(c, 1)));
      return new SongHolder(shell, row, number, title, sub, offline, duration, more);
    }

    public void onBindViewHolder(SongHolder h, int pos) {
      Models.Song s = songs.get(pos);
      boolean active = s.id.equals(actions.currentId());
      h.number.setText(
          active && actions.playing() ? "|||" : String.valueOf(s.track > 0 ? s.track : pos + 1));
      h.number.setTextColor(active ? GOLD : QUIET);
      h.title.setText(s.title);
      String offline = actions.offlineState(s);
      boolean savedOffline = OfflineStore.SAVED.equals(offline);
      h.offline.setVisibility(savedOffline ? View.VISIBLE : View.GONE);
      h.offline.setContentDescription(savedOffline ? "Saved offline" : null);
      h.sub.setText(subtitle == null ? s.artist : subtitle.value(s));
      h.duration.setText(Format.time(s.duration));
      h.row.setBackgroundColor(active ? Color.argb(7, 255, 255, 255) : BG);
      h.itemView.setOnClickListener(
          v -> {
            int at = h.getBindingAdapterPosition();
            if (at != RecyclerView.NO_POSITION && at < songs.size()) actions.play(songs, at);
          });
      h.more.setContentDescription("More options for " + s.title);
      h.more.setOnClickListener(
          v -> {
            int at = h.getBindingAdapterPosition();
            if (at != RecyclerView.NO_POSITION) showSongMenu(v, songs, at, actions);
          });
    }

    public int getItemCount() {
      return songs.size();
    }
  }

  static final class SongHolder extends RecyclerView.ViewHolder {
    final LinearLayout row;
    final TextView number, title, sub, duration;
    final ImageView offline;
    final ImageButton more;

    SongHolder(
        View v,
        LinearLayout r,
        TextView n,
        TextView t,
        TextView s,
        ImageView o,
        TextView d,
        ImageButton m) {
      super(v);
      row = r;
      number = n;
      title = t;
      sub = s;
      offline = o;
      duration = d;
      more = m;
    }
  }

  private static void showSongMenu(
      View anchor, List<Models.Song> songs, int index, SongActions actions) {
    Context c = anchor.getContext();
    LinearLayout menu = popupBody(c);
    TextView add =
        popupItem(
            c,
            actions.full() ? "Queue full (200)" : "Add to queue",
            false,
            !actions.full(),
            R.drawable.ic_list_plus);
    TextView playlist = popupItem(c, "Add to playlist", false, actions.playlistAvailable(), R.drawable.ic_list_plus);
    Models.Song song = songs.get(index);
    String state = actions.offlineState(song);
    String offlineLabel =
        OfflineStore.SAVED.equals(state)
            ? "Remove download"
            : OfflineStore.FAILED.equals(state) ? "Retry download" : "Save for offline";
    boolean pending = OfflineStore.QUEUED.equals(state) || OfflineStore.DOWNLOADING.equals(state);
    if (pending) offlineLabel = "Downloading...";
    TextView offline =
        popupItem(
            c,
            offlineLabel,
            OfflineStore.SAVED.equals(state),
            !pending,
            OfflineStore.SAVED.equals(state) ? R.drawable.ic_trash : R.drawable.ic_download);
    menu.addView(add);
    menu.addView(playlist);
    menu.addView(offline);
    PopupWindow pop = popup(c, menu);
    add.setOnClickListener(
        v -> {
          actions.add(songs.get(index));
          pop.dismiss();
        });
    playlist.setOnClickListener(v -> {
      actions.addToPlaylist(song);
      pop.dismiss();
    });
    offline.setOnClickListener(
        v -> {
          if (OfflineStore.SAVED.equals(state)) actions.removeOffline(song);
          else actions.saveOffline(song);
          pop.dismiss();
        });
    pop.showAsDropDown(anchor, -dp(c, 146), -dp(c, 8));
  }

  private static LinearLayout popupBody(Context c) {
    LinearLayout menu = new LinearLayout(c);
    menu.setOrientation(LinearLayout.VERTICAL);
    menu.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
    menu.setBackground(background(Color.rgb(39, 39, 32), 10, Color.argb(33, 255, 255, 255), 1, c));
    return menu;
  }

  private static TextView popupItem(
      Context c, String label, boolean danger, boolean enabled, int icon) {
    int color = danger ? DANGER : (enabled ? INK : QUIET);
    TextView item = weighted(c, label, 13, color, 500);
    item.setEnabled(enabled);
    item.setPadding(dp(c, 11), 0, dp(c, 11), 0);
    item.setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0);
    item.setCompoundDrawableTintList(ColorStateList.valueOf(color));
    item.setCompoundDrawablePadding(dp(c, 11));
    item.setBackground(ripple(c, Color.TRANSPARENT, 7, Color.TRANSPARENT));
    item.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 178), dp(c, 44)));
    return item;
  }

  private static PopupWindow popup(Context c, View content) {
    PopupWindow pop =
        new PopupWindow(content, dp(c, 190), ViewGroup.LayoutParams.WRAP_CONTENT, true);
    pop.setBackgroundDrawable(background(Color.TRANSPARENT, 10, c));
    pop.setElevation(dp(c, 18));
    pop.setOutsideTouchable(true);
    return pop;
  }

  interface QueueActions {
    void select(int absolute);

    void remove(int absolute);

    void move(int absolute, int direction);

    default void addToPlaylist(int absolute) {}

    default boolean playlistAvailable() { return false; }
  }

  static final class QueueAdapter extends RecyclerView.Adapter<QueueHolder> {
    private final QueueManager queue;
    private final ImageLoader images;
    private final Subsonic api;
    private final Models.Server server;
    private final QueueActions actions;

    QueueAdapter(QueueManager q, ImageLoader i, Subsonic a, Models.Server s, QueueActions actions) {
      queue = q;
      images = i;
      api = a;
      server = s;
      this.actions = actions;
    }

    int absolute(int adapterPosition) {
      return queue.index() + adapterPosition + 1;
    }

    public QueueHolder onCreateViewHolder(ViewGroup p, int type) {
      Context c = p.getContext();
      LinearLayout shell = new LinearLayout(c);
      shell.setOrientation(LinearLayout.VERTICAL);
      LinearLayout row = new LinearLayout(c);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(dp(c, 8), dp(c, 4), 0, dp(c, 4));
      TextView pos = text(c, "", 10, QUIET);
      pos.setGravity(Gravity.CENTER);
      row.addView(pos, new LinearLayout.LayoutParams(dp(c, 30), dp(c, 49)));
      ArtworkView art = new ArtworkView(c, false);
      LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40));
      ap.setMargins(dp(c, 10), 0, 0, 0);
      row.addView(art, ap);
      LinearLayout copy = new LinearLayout(c);
      copy.setPadding(dp(c, 10), 0, 0, 0);
      copy.setOrientation(LinearLayout.VERTICAL);
      copy.setGravity(Gravity.CENTER_VERTICAL);
      TextView title = weighted(c, "", 12, INK, 600);
      title.setSingleLine();
      title.setEllipsize(android.text.TextUtils.TruncateAt.END);
      TextView artist = text(c, "", 10, QUIET);
      artist.setSingleLine();
      copy.addView(title);
      copy.addView(artist);
      row.addView(copy, new LinearLayout.LayoutParams(0, dp(c, 49), 1));
      ImageButton more = icon(c, R.drawable.ic_more, "Queue options");
      row.addView(more, new LinearLayout.LayoutParams(dp(c, 44), dp(c, 44)));
      shell.addView(row, new LinearLayout.LayoutParams(-1, dp(c, 57)));
      shell.addView(divider(c), new LinearLayout.LayoutParams(-1, dp(c, 1)));
      return new QueueHolder(shell, row, pos, art, title, artist, more);
    }

    public void onBindViewHolder(QueueHolder h, int adapterPos) {
      int absolute = absolute(adapterPos);
      List<Models.Song> snapshot = queue.songs();
      if (absolute < 0 || absolute >= snapshot.size()) return;
      Models.Song s = snapshot.get(absolute);
      h.pos.setText(String.valueOf(absolute + 1));
      h.title.setText(s.title);
      h.title.setTextColor(MUTED);
      h.artist.setText(s.artist);
      h.row.setBackgroundColor(Color.rgb(23, 23, 20));
      h.row.setOnClickListener(
          v -> {
            int at = h.getBindingAdapterPosition();
            if (at != RecyclerView.NO_POSITION) actions.select(absolute(at));
          });
      images.load(h.art, api.artwork(server, s.coverArt, 80), 80);
      h.more.setVisibility(View.VISIBLE);
      h.more.setContentDescription("Queue options for " + s.title);
      h.more.setOnClickListener(
          v -> {
            int at = h.getBindingAdapterPosition();
            if (at == RecyclerView.NO_POSITION) return;
            showQueueMenu(v, absolute(at), at == 0, at == getItemCount() - 1, actions);
          });
    }

    public void onViewRecycled(QueueHolder h) {
      images.cancel(h.art);
    }

    public int getItemCount() {
      return queue.current() == null ? 0 : Math.min(queue.upcoming(), QueueManager.MAX_UPCOMING);
    }
  }

  static final class QueueHolder extends RecyclerView.ViewHolder {
    final LinearLayout row;
    final TextView pos, title, artist;
    final ImageView art;
    final ImageButton more;

    QueueHolder(
        View v, LinearLayout r, TextView p, ImageView a, TextView t, TextView ar, ImageButton m) {
      super(v);
      row = r;
      pos = p;
      art = a;
      title = t;
      artist = ar;
      more = m;
    }
  }

  private static void showQueueMenu(
      View anchor, int absolute, boolean first, boolean last, QueueActions actions) {
    Context c = anchor.getContext();
    LinearLayout menu = popupBody(c);
    TextView playlist = popupItem(c, "Add to playlist", false, actions.playlistAvailable(), R.drawable.ic_list_plus),
        remove = popupItem(c, "Remove", true, true, R.drawable.ic_trash),
        up = popupItem(c, "Move up", false, !first, R.drawable.ic_arrow_up),
        down = popupItem(c, "Move down", false, !last, R.drawable.ic_arrow_down);
    menu.addView(playlist);
    menu.addView(remove);
    menu.addView(up);
    menu.addView(down);
    PopupWindow pop = popup(c, menu);
    playlist.setOnClickListener(v -> { actions.addToPlaylist(absolute); pop.dismiss(); });
    remove.setOnClickListener(
        v -> {
          actions.remove(absolute);
          pop.dismiss();
        });
    up.setOnClickListener(
        v -> {
          actions.move(absolute, -1);
          pop.dismiss();
        });
    down.setOnClickListener(
        v -> {
          actions.move(absolute, 1);
          pop.dismiss();
        });
    pop.showAsDropDown(anchor, -dp(c, 146), -dp(c, 8));
  }
}

import SwiftUI
#if os(iOS)
import UIKit
#else
import AppKit
#endif

@main struct MusicApp: App {
    #if os(iOS)
    @UIApplicationDelegateAdaptor(MusicDelegate.self) private var applicationDelegate
    #endif
    @State private var accounts = Accounts()
    @State private var player = Playback()
    @State private var downloads = Downloads()

    var body: some Scene {
        WindowGroup {
            AppShell()
                .environment(accounts)
                .environment(player)
                .environment(downloads)
                .preferredColorScheme(.dark)
                .tint(Theme.gold)
        }
    }
}

#if os(iOS)
final class MusicDelegate: NSObject, UIApplicationDelegate {
    @MainActor static var backgroundCompletion: (() -> Void)?

    func application(_ application: UIApplication,
                     handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        Task { @MainActor in Self.backgroundCompletion = completionHandler }
    }

    @MainActor static func finishBackgroundEvents() {
        let completion = backgroundCompletion
        backgroundCompletion = nil
        completion?()
    }
}
#endif

enum Theme {
    static let background = Color(red: 17/255, green: 17/255, blue: 15/255)
    static let surface = Color(red: 34/255, green: 34/255, blue: 30/255)
    static let gold = Color(red: 230/255, green: 184/255, blue: 92/255)
    static let muted = Color(red: 170/255, green: 167/255, blue: 159/255)
}

extension View {
    @ViewBuilder func phoneInlineTitle() -> some View {
        #if os(iOS)
        navigationBarTitleDisplayMode(.inline)
        #else
        self
        #endif
    }

    @ViewBuilder func phoneFullScreen<Content: View>(isPresented: Binding<Bool>, @ViewBuilder content: @escaping () -> Content) -> some View {
        #if os(iOS)
        fullScreenCover(isPresented: isPresented, content: content)
        #else
        sheet(isPresented: isPresented, content: content)
        #endif
    }
}

struct AppShell: View {
    @Environment(Accounts.self) private var accounts
    @Environment(Playback.self) private var player
    @Environment(Downloads.self) private var downloads
    @State private var mode: LibraryMode = .music
    @State private var tab = 0
    @State private var path: [Destination] = []
    @State private var showingPlayer = false
    @State private var offline = false

    var body: some View {
        Group {
            if let profile = accounts.active {
                connected(profile)
            } else {
                SetupScreen()
            }
        }
        .background(Theme.background)
    }

    private func connected(_ profile: Profile) -> some View {
        NavigationStack(path: $path) {
            tabs(profile)
                .toolbar {
                    ToolbarItem(placement: .principal) {
                        Picker("Collection", selection: $mode) {
                            ForEach(LibraryMode.allCases, id: \.self) { Text($0.rawValue).tag($0) }
                        }.pickerStyle(.menu)
                    }
                }
                .navigationDestination(for: Destination.self) { destination in
                    DestinationScreen(destination: destination, mode: mode, offline: offline, profile: profile,
                                      path: $path, showingPlayer: $showingPlayer)
                }
        }
        .sheet(isPresented: $showingPlayer) { NowPlayingScreen { showingPlayer = false } }
        .onChange(of: accounts.activeID) { _, _ in player.stop(); path = []; tab = 0; offline = false }
        .onChange(of: profile) { _, _ in player.stop(); path = [] }
        .onChange(of: accounts.profiles) { _, updated in downloads.profiles = updated }
        .onChange(of: mode) { _, _ in path = []; tab = 0 }
    }

    private func tabs(_ profile: Profile) -> some View {
        TabView(selection: $tab) {
            withMiniPlayer(HomeScreen(mode: mode, profile: profile, offline: offline, path: $path))
                .tabItem { Label("Home", systemImage: "house") }.tag(0)
            withMiniPlayer(LibraryScreen(mode: mode, profile: profile, offline: $offline, path: $path))
                .tabItem { Label("Library", systemImage: "square.stack") }.tag(1)
            withMiniPlayer(SearchScreen(mode: mode, profile: profile, offline: offline, path: $path))
                .tabItem { Label("Search", systemImage: "magnifyingglass") }.tag(2)
            withMiniPlayer(SettingsScreen()).tabItem { Label("Settings", systemImage: "gearshape") }.tag(3)
        }.id(profile)
    }

    private func withMiniPlayer<Content: View>(_ content: Content) -> some View {
        content.safeAreaInset(edge: .bottom, spacing: 0) {
            if player.current != nil { MiniPlayer { showingPlayer = true } }
        }
    }
}

struct DestinationScreen: View {
    let destination: Destination
    let mode: LibraryMode
    let offline: Bool
    let profile: Profile
    @Binding var path: [Destination]
    @Binding var showingPlayer: Bool
    @Environment(Playback.self) private var player

    var body: some View {
        Group {
            switch destination {
            case .section(let section): CollectionScreen(section: section, mode: mode, offline: offline, profile: profile, path: $path)
            case .artist(let id): ArtistScreen(id: id, offline: offline, profile: profile, path: $path)
            case .album(let id): AlbumScreen(id: id, offline: offline, profile: profile, path: $path)
            case .genre(let id): GenreScreen(id: id, profile: profile, path: $path)
            case .author(let id): AuthorScreen(id: id, profile: profile, path: $path)
            case .book(let id): BookScreen(id: id, profile: profile, path: $path)
            case .bookGenre(let id): BookGenreScreen(id: id, profile: profile, path: $path)
            case .nowPlaying: NowPlayingScreen()
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if player.current != nil && destination != .nowPlaying {
                MiniPlayer { showingPlayer = true }
            }
        }
    }
}

struct Loading<T, Content: View>: View {
    let key: String
    let load: () async throws -> T
    @ViewBuilder let content: (T) -> Content
    @State private var value: T?
    @State private var error: String?
    @State private var attempt = 0

    var body: some View {
        Group {
            if let value { content(value) }
            else if let error {
                ContentUnavailableView {
                    Label("Could not load", systemImage: "wifi.exclamationmark")
                } description: { Text(error) } actions: {
                    Button("Retry") { attempt += 1 }
                }
            } else { ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity) }
        }
        .task(id: "\(key)-\(attempt)") {
            value = nil; error = nil
            do { value = try await load() }
            catch { if !Task.isCancelled { self.error = error.localizedDescription } }
        }
    }
}

struct Cover: View {
    let id: String?
    let profile: Profile
    var size = 320
    @Environment(Accounts.self) private var accounts
    @Environment(Downloads.self) private var downloads
    @State private var remoteURL: URL?

    var body: some View {
        Group {
            if let localImage {
                localImage.resizable().scaledToFill()
            } else if let url = remoteURL {
                AsyncImage(url: url) { image in image.resizable().scaledToFill() }
                    placeholder: { placeholder }
            } else { placeholder }
        }
        .aspectRatio(1, contentMode: .fit)
        .clipped()
        .background(Theme.surface)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .accessibilityHidden(true)
        .task(id: "\(profile.id)-\(profile.baseURL)-\(id ?? "")-\(size)-\(accounts.reducedArtwork)") {
            remoteURL = Subsonic(profile: profile).artwork(id, size: accounts.reducedArtwork ? min(size, 320) : size)
        }
    }

    private var placeholder: some View {
        Rectangle().fill(Theme.surface).overlay { Image(systemName: "music.note").foregroundStyle(Theme.muted) }
    }

    private var localImage: Image? {
        guard let local = downloads.localArtwork(id, profile: profile) else { return nil }
        #if os(iOS)
        guard let image = UIImage(contentsOfFile: local.path) else { return nil }
        return Image(uiImage: image)
        #else
        guard let image = NSImage(contentsOfFile: local.path) else { return nil }
        return Image(nsImage: image)
        #endif
    }
}

struct AlbumTile: View {
    let album: Album
    let profile: Profile
    var book = false
    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            Cover(id: album.coverArt ?? album.id, profile: profile)
            Text(album.name).font(.subheadline.weight(.semibold)).lineLimit(1)
            Text(album.artist ?? "Unknown artist").font(.caption).foregroundStyle(Theme.muted).lineLimit(1)
        }
        .accessibilityElement(children: .combine)
    }
}

struct ArtistTile: View {
    let artist: Artist
    let profile: Profile
    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            Cover(id: artist.coverArt ?? artist.id, profile: profile)
            Text(artist.name).font(.subheadline.weight(.semibold)).lineLimit(1)
        }
        .accessibilityElement(children: .combine)
    }
}

struct GenreTile: View {
    let genre: Genre
    var body: some View {
        VStack(spacing: 6) {
            Circle().fill(Theme.surface).overlay {
                Text(String(genre.label.prefix(2)).uppercased())
                    .font(.system(.title, design: .serif)).foregroundStyle(Theme.gold)
            }.aspectRatio(1, contentMode: .fit)
            Text(genre.label).lineLimit(1).font(.subheadline)
        }
    }
}

struct SongRow: View {
    let song: Song
    let profile: Profile
    var songs: [Song] = []
    var index = 0
    @Environment(Playback.self) private var player
    @Environment(Downloads.self) private var downloads

    var body: some View {
        HStack(spacing: 8) {
            Button {
                player.play(songs.isEmpty ? [song] : songs, at: index, profile: profile, downloads: downloads)
            } label: {
                HStack(spacing: 12) {
                    Text(String(song.track ?? index + 1)).font(.caption).foregroundStyle(Theme.muted).frame(width: 24)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(song.title).font(.subheadline.weight(.medium)).lineLimit(1)
                        Text(song.artist ?? song.album ?? "Unknown artist").font(.caption).foregroundStyle(Theme.muted).lineLimit(1)
                    }
                    Spacer(minLength: 4)
                    Text(durationText(Double(song.duration ?? 0))).font(.caption).foregroundStyle(Theme.muted)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Menu {
                Button("Add to queue", systemImage: "text.badge.plus") { player.append(song) }
                if downloads.isSaved(song, profile: profile) {
                    Button("Remove download", systemImage: "trash", role: .destructive) { downloads.remove(song, profile: profile) }
                } else {
                    Button("Download", systemImage: "arrow.down.circle") { downloads.save(song, profile: profile) }
                }
            } label: { Image(systemName: "ellipsis").frame(width: 36, height: 44).contentShape(Rectangle()) }
            .accessibilityLabel("Actions for \(song.title)")
        }
        .frame(minHeight: 56)
    }
}

struct MiniPlayer: View {
    let open: () -> Void
    @Environment(Playback.self) private var player
    @Environment(Accounts.self) private var accounts

    var body: some View {
        if let song = player.current, let profile = accounts.active {
            HStack(spacing: 10) {
                Button(action: open) {
                    HStack(spacing: 10) {
                        Cover(id: song.coverArt ?? song.albumId, profile: profile, size: 128).frame(width: 44, height: 44)
                        VStack(alignment: .leading) {
                            Text(song.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                            Text(song.artist ?? "Unknown artist").font(.caption).foregroundStyle(Theme.muted).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                }.buttonStyle(.plain).accessibilityLabel("Open now playing")
                Button { player.toggle() } label: { Image(systemName: player.playing ? "pause.fill" : "play.fill").frame(width: 44, height: 44) }
                Button { player.next() } label: { Image(systemName: "forward.end.fill").frame(width: 36, height: 44) }
            }
            .padding(.horizontal, 10).padding(.vertical, 5)
            .background(Theme.surface)
            .overlay(alignment: .bottomLeading) {
                GeometryReader { geometry in
                    Theme.gold.frame(width: max(0, geometry.size.width * max(0, min(1, player.position / max(player.duration, 1)))), height: 2)
                        .frame(maxHeight: .infinity, alignment: .bottom)
                }.allowsHitTesting(false)
            }
        }
    }
}

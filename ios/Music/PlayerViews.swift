import AVKit
import SwiftUI
#if os(iOS)
import UIKit
#else
import AppKit
#endif

struct PlaybackClock: View {
    var body: some View {
        TimelineView(.periodic(from: Calendar.current.dateInterval(of: .minute, for: .now)!.start, by: 60)) { timeline in
            Text(timeline.date, format: .dateTime.hour().minute())
                .font(.system(.title, design: .serif)).monospacedDigit()
                .frame(maxWidth: .infinity, alignment: .center)
                .accessibilityIdentifier("audiobook-clock")
        }
    }
}

private struct PlaybackTitleWidth: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = nextValue() }
}

struct PlaybackMarquee: View {
    let title: String
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var textWidth: CGFloat = 0
    @State private var started = Date.now

    var body: some View {
        // The invisible single line reserves the font's height; the overlay cannot grow its width.
        Text(" ").lineLimit(1).hidden()
            .frame(maxWidth: .infinity, alignment: .leading)
            .overlay {
                GeometryReader { geometry in
                    let overflowing = textWidth > geometry.size.width
                    TimelineView(.animation(minimumInterval: 1.0 / 30, paused: !overflowing || reduceMotion)) { timeline in
                        let duration = max(12, Double(textWidth) / 35)
                        let elapsed = max(0, timeline.date.timeIntervalSince(started))
                        let offset = overflowing && !reduceMotion
                            ? CGFloat(elapsed.truncatingRemainder(dividingBy: duration) / duration) * (textWidth + 24) : 0
                        HStack(spacing: 24) {
                            Text(title).fixedSize()
                                .background {
                                    GeometryReader { text in
                                        Color.clear.preference(key: PlaybackTitleWidth.self, value: text.size.width)
                                    }
                                }
                            if overflowing && !reduceMotion { Text(title).fixedSize() }
                        }
                        .offset(x: -offset)
                    }
                }
                .clipped()
            }
            .onPreferenceChange(PlaybackTitleWidth.self) { textWidth = $0 }
            .onChange(of: title) { _, _ in started = .now }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(title)
            .accessibilityIdentifier("audiobook-title")
    }
}

struct NowPlayingScreen: View {
    var onClose: (() -> Void)? = nil
    @Environment(Playback.self) private var player
    @Environment(Accounts.self) private var accounts
    @Environment(Downloads.self) private var downloads
    @Environment(\.dismiss) private var dismiss
    @State private var queueOpen = false
    @State private var visualOpen = false

    var body: some View {
        GeometryReader { geometry in
            ScrollView {
                VStack(spacing: 16) {
                HStack {
                    Button { if let onClose { onClose() } else { dismiss() } } label: { Image(systemName: "chevron.down").frame(width: 44, height: 44) }
                        .accessibilityLabel("Close now playing")
                    Spacer()
                    Text("NOW PLAYING").font(.caption.weight(.bold)).tracking(2).foregroundStyle(Theme.gold)
                    Spacer()
                    if player.book == nil {
                        Button { queueOpen = true } label: { Image(systemName: "list.bullet").frame(width: 44, height: 44) }
                            .accessibilityLabel("Open queue")
                    } else { Color.clear.frame(width: 44, height: 44) }
                }
                if player.book != nil { PlaybackClock() }
                Spacer(minLength: 0)
                if let song = player.current, let profile = accounts.active {
                    Button { visualOpen = true } label: {
                        Cover(id: song.coverArt ?? song.albumId, profile: profile, size: 700)
                            .frame(maxWidth: max(1, min(geometry.size.width - 48, geometry.size.height * 0.45)))
                            .shadow(color: .black.opacity(0.45), radius: 30)
                    }.buttonStyle(.plain).accessibilityLabel("Open visualization")
                    Spacer(minLength: 0)
                    VStack(spacing: 8) {
                        if let book = player.book {
                            PlaybackMarquee(title: book.name).font(.system(.title, design: .serif).weight(.semibold))
                        } else {
                            Text(song.title).font(.system(.title, design: .serif).weight(.semibold)).lineLimit(2)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        Text("\(song.artist ?? "Unknown artist") · \(song.album ?? "")")
                            .font(.subheadline).foregroundStyle(Theme.muted).lineLimit(2)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    if player.book != nil { BookControls() }
                    else { musicControls }
                    if let error = player.error { Text(error).foregroundStyle(.red).font(.caption) }
                } else {
                    ContentUnavailableView("Nothing playing yet", systemImage: "music.note")
                }
                Spacer(minLength: 0)
                }
                .padding(.horizontal, 24).padding(.vertical, 12)
                .frame(maxWidth: .infinity, minHeight: geometry.size.height)
            }
        }
        .background(Theme.background)
        .sheet(isPresented: $queueOpen) { QueueScreen().presentationDetents([.medium, .large]) }
        .phoneFullScreen(isPresented: $visualOpen) { VisualizationScreen() }
    }

    private var musicControls: some View {
        VStack(spacing: 10) {
            Slider(value: Binding(get: { player.position }, set: { player.seek($0) }), in: 0...max(1, player.duration))
                .accessibilityLabel("Track position")
            HStack {
                Text(durationText(player.position))
                Spacer()
                Text("-\(durationText(max(0, player.duration - player.position)))")
            }.font(.caption).foregroundStyle(Theme.muted)
            HStack(spacing: 20) {
                Button { player.toggleRepeat() } label: { Image(systemName: "repeat").foregroundStyle(player.repeatEnabled ? Theme.gold : .white) }
                    .accessibilityLabel("Repeat")
                Button { player.previous() } label: { Image(systemName: "backward.end.fill") }
                    .accessibilityLabel("Previous")
                Button { player.toggle() } label: {
                    Image(systemName: player.playing ? "pause.circle.fill" : "play.circle.fill")
                        .font(.system(size: 64)).foregroundStyle(Theme.gold)
                }.accessibilityLabel(player.playing ? "Pause" : "Play")
                Button { player.next() } label: { Image(systemName: "forward.end.fill") }
                    .accessibilityLabel("Next")
                Button { player.toggleShuffle() } label: { Image(systemName: "shuffle").foregroundStyle(player.shuffleEnabled ? Theme.gold : .white) }
                    .accessibilityLabel("Shuffle")
            }.font(.title2).buttonStyle(.plain)
        }
    }
}

struct QueueScreen: View {
    @Environment(Playback.self) private var player
    @Environment(Accounts.self) private var accounts
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollViewReader { scroll in
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        if let current = player.current, let profile = accounts.active {
                            Text("Now playing").font(.headline).padding(.horizontal, 16).padding(.top, 18)
                            SongRow(song: current, profile: profile).padding(.horizontal, 16)
                            Text("Up next · \(player.upcoming.count)")
                                .font(.headline).padding(.horizontal, 16).padding(.top, 20).padding(.bottom, 8)
                            ForEach(player.upcoming) { entry in
                                queueRow(entry, scroll: scroll)
                                    .id(entry.id)
                                Divider().padding(.leading, 16)
                            }
                            if player.upcoming.isEmpty {
                                Text("Nothing else queued.").foregroundStyle(Theme.muted).padding(16)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Queue")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Clear queue", role: .destructive) { player.clearUpcoming() }
                        .disabled(player.upcoming.isEmpty)
                }
                ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } }
            }
        }
    }

    private func queueRow(_ entry: QueueEntry, scroll: ScrollViewProxy) -> some View {
        HStack {
            Button { player.select(entry.id) } label: { Text(entry.song.title).lineLimit(1) }
                .buttonStyle(.plain).accessibilityIdentifier("queue-song")
            Spacer()
            Button { move(entry.id, by: -1, scroll: scroll) } label: { Image(systemName: "arrow.up") }
                .disabled(player.upcoming.first?.id == entry.id)
                .accessibilityLabel("Move up \(entry.song.title)")
            Button { move(entry.id, by: 1, scroll: scroll) } label: { Image(systemName: "arrow.down") }
                .disabled(player.upcoming.last?.id == entry.id)
                .accessibilityLabel("Move down \(entry.song.title)")
            Button(role: .destructive) { player.remove(entry.id) } label: { Image(systemName: "xmark") }
                .accessibilityLabel("Remove \(entry.song.title)")
        }
        .padding(.horizontal, 16).frame(minHeight: 56)
    }

    private func move(_ id: UUID, by direction: Int, scroll: ScrollViewProxy) {
        player.move(id, by: direction)
        DispatchQueue.main.async {
            withAnimation { scroll.scrollTo(id, anchor: .center) }
        }
    }
}

struct VisualizationScreen: View {
    @Environment(Accounts.self) private var accounts
    @Environment(Playback.self) private var player
    @Environment(\.dismiss) private var dismiss
    @State private var video: AVPlayer?

    var body: some View {
        ZStack(alignment: .topTrailing) {
            Color.black.ignoresSafeArea()
            if accounts.visualization == "night-woods", let video {
                VideoPlayer(player: video).ignoresSafeArea().allowsHitTesting(false)
            } else if let current = player.current, let profile = accounts.active {
                VisualizationCover(id: current.coverArt ?? current.albumId, profile: profile)
                    .ignoresSafeArea()
            }
            HStack {
                Button { dismiss() } label: { Image(systemName: "xmark").frame(width: 48, height: 48).background(.black.opacity(0.6), in: Circle()) }
                    .accessibilityLabel("Close visualization")
                Spacer()
                Menu {
                    Button("Album cover") { accounts.visualization = "cover"; video?.pause() }
                    Button("Steven and Alex in the Night Woods") { accounts.visualization = "night-woods"; startVideo() }
                } label: {
                    Image(systemName: "gearshape").frame(width: 48, height: 48).background(.black.opacity(0.6), in: Circle())
                }.accessibilityLabel("Visualization settings")
            }.foregroundStyle(.white).padding()
        }
        .onAppear { if accounts.visualization == "night-woods" { startVideo() } }
        .onDisappear { video?.pause(); video = nil }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemDidPlayToEndTime)) { notice in
            guard notice.object as? AVPlayerItem === video?.currentItem else { return }
            video?.seek(to: .zero); video?.play()
        }
    }

    private func startVideo() {
        guard let url = Bundle.main.url(forResource: "night-woods", withExtension: "mp4") else { return }
        video?.pause()
        let player = AVPlayer(url: url)
        player.isMuted = true
        video = player
        player.play()
    }
}

private struct VisualizationCover: View {
    let id: String?
    let profile: Profile
    @Environment(Downloads.self) private var downloads
    @State private var url: URL?

    var body: some View {
        GeometryReader { geometry in
            Group {
                if let image = localImage {
                    image.resizable().scaledToFill()
                } else if let url {
                    AsyncImage(url: url) { image in image.resizable().scaledToFill() }
                        placeholder: { Color.black }
                } else { Color.black }
            }
            .frame(width: geometry.size.width, height: geometry.size.height)
            .clipped()
        }
        .task(id: "\(profile.id)-\(id ?? "")") { url = Subsonic(profile: profile).artwork(id, size: 1400) }
    }

    private var localImage: Image? {
        guard let id, let file = downloads.localArtwork(id, profile: profile) else { return nil }
        #if os(iOS)
        guard let image = UIImage(contentsOfFile: file.path) else { return nil }
        return Image(uiImage: image)
        #else
        guard let image = NSImage(contentsOfFile: file.path) else { return nil }
        return Image(nsImage: image)
        #endif
    }
}

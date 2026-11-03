import AVFoundation
import MediaPlayer
import Observation
import SwiftUI
#if os(iOS)
import UIKit
#endif

struct QueueEntry: Identifiable {
    let id = UUID()
    var song: Song
}

@MainActor @Observable final class Playback {
    private var entries: [QueueEntry] = []
    private var canonical: [UUID] = []
    private(set) var index = -1
    private(set) var playing = false
    private(set) var position = 0.0
    private(set) var duration = 0.0
    private(set) var repeatEnabled = false
    private(set) var shuffleEnabled = false
    private(set) var book: Album?
    private(set) var chapterIndex = 0
    private(set) var speed = 1.0
    var error: String?
    var current: Song? { entries.indices.contains(index) ? entries[index].song : nil }
    var queue: [Song] { entries.map(\.song) }
    var upcoming: [QueueEntry] { Array(entries.dropFirst(max(0, index + 1))) }

    @ObservationIgnored private let audio = AVPlayer()
    @ObservationIgnored private var observer: Any?
    @ObservationIgnored private var statusObserver: NSKeyValueObservation?
    @ObservationIgnored private var endObserver: NSObjectProtocol?
    @ObservationIgnored private var failObserver: NSObjectProtocol?
    @ObservationIgnored private var interruption: NSObjectProtocol?
    @ObservationIgnored private var profile: Profile?
    @ObservationIgnored private var downloads: Downloads?
    @ObservationIgnored private var mp3Fallback = false
    @ObservationIgnored private var scrobbled = false
    @ObservationIgnored private var lastProgressSave = 0
    @ObservationIgnored private var nowArtwork: MPMediaItemArtwork?

    init() {
        #if os(iOS)
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
        #endif
        observer = audio.addPeriodicTimeObserver(forInterval: CMTime(seconds: 1, preferredTimescale: 1), queue: .main) { [weak self] time in
            Task { @MainActor [weak self] in self?.tick(time) }
        }
        let commands = MPRemoteCommandCenter.shared()
        commands.playCommand.addTarget { [weak self] _ in Task { @MainActor in self?.resume() }; return .success }
        commands.pauseCommand.addTarget { [weak self] _ in Task { @MainActor in self?.pause() }; return .success }
        commands.nextTrackCommand.addTarget { [weak self] _ in Task { @MainActor in self?.next() }; return .success }
        commands.previousTrackCommand.addTarget { [weak self] _ in Task { @MainActor in self?.previous() }; return .success }
        commands.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let event = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            Task { @MainActor in self?.seek(event.positionTime) }
            return .success
        }
        #if os(iOS)
        interruption = NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] notice in
            guard let raw = notice.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  raw == AVAudioSession.InterruptionType.began.rawValue else { return }
            Task { @MainActor in self?.pause() }
        }
        #endif
    }

    func play(_ songs: [Song], at selected: Int = 0, profile: Profile, downloads: Downloads) {
        guard !songs.isEmpty else { return }
        saveBookProgress()
        book = nil
        self.profile = profile; self.downloads = downloads
        let selected = min(max(selected, 0), songs.count - 1)
        let start = max(0, selected - 20)
        entries = songs[start..<min(songs.count, selected + 201)].map { QueueEntry(song: $0) }
        canonical = entries.map(\.id)
        index = selected - start
        if shuffleEnabled { shuffleUpcoming() }
        loadCurrent()
    }

    func append(_ song: Song) {
        guard entries.count - index - 1 < 200 else { error = "Queue full (200)."; return }
        let entry = QueueEntry(song: song)
        entries.append(entry); canonical.append(entry.id)
        if index < 0 { index = 0; loadCurrent() }
    }

    func select(_ at: Int) { guard entries.indices.contains(at) else { return }; index = at; trimHistory(); loadCurrent() }
    func remove(_ at: Int) {
        guard entries.indices.contains(at), at > index else { return }
        let id = entries.remove(at: at).id
        canonical.removeAll { $0 == id }
    }
    func move(_ at: Int, to target: Int) {
        guard entries.indices.contains(at), entries.indices.contains(target), at > index, target > index else { return }
        guard abs(target - at) == 1 else { return }
        let moved = entries[at].id
        let neighbor = entries[target].id
        entries.swapAt(at, target)
        canonical.removeAll { $0 == moved }
        if let location = canonical.firstIndex(of: neighbor) {
            canonical.insert(moved, at: target < at ? location : location + 1)
        } else { canonical = entries.map(\.id) }
    }
    func select(_ occurrence: UUID) {
        guard let at = entries.firstIndex(where: { $0.id == occurrence }) else { return }
        select(at)
    }
    func remove(_ occurrence: UUID) {
        guard let at = entries.firstIndex(where: { $0.id == occurrence }) else { return }
        remove(at)
    }
    func move(_ occurrence: UUID, by direction: Int) {
        guard let at = entries.firstIndex(where: { $0.id == occurrence }) else { return }
        move(at, to: at + direction)
    }
    func clearUpcoming() {
        guard entries.count > index + 1 else { return }
        let removed = Set(entries.dropFirst(index + 1).map(\.id))
        entries.removeSubrange((index + 1)..<entries.count)
        canonical.removeAll { removed.contains($0) }
    }
    func toggleShuffle() {
        shuffleEnabled.toggle()
        if shuffleEnabled { shuffleUpcoming() }
        else {
            let upcoming = Dictionary(uniqueKeysWithValues: entries.dropFirst(index + 1).map { ($0.id, $0) })
            entries = Array(entries.prefix(index + 1)) + canonical.compactMap { upcoming[$0] }
        }
    }
    func toggleRepeat() { repeatEnabled.toggle() }

    private func shuffleUpcoming() {
        guard index + 1 < entries.count else { return }
        let upcoming = Array(entries.dropFirst(index + 1)).shuffled()
        entries = Array(entries.prefix(index + 1)) + upcoming
    }

    private func trimHistory() {
        let count = max(0, index - 20)
        guard count > 0 else { return }
        entries.removeFirst(count); index -= count
        let keep = Set(entries.map(\.id))
        canonical.removeAll { !keep.contains($0) }
    }

    func next() {
        if book != nil { nextChapter(); return }
        guard !entries.isEmpty else { return }
        if index + 1 < entries.count { index += 1; trimHistory(); loadCurrent() }
        else { pause() }
    }

    func previous() {
        if book != nil { previousChapter(); return }
        if position > 5 { seek(0) }
        else if index > 0 { index -= 1; loadCurrent() }
    }

    func playBook(_ book: Album, progress: BookProgress, profile: Profile) {
        let chapters = book.song ?? []
        guard !chapters.isEmpty else { return }
        saveBookProgress()
        let saved = progress.completed == true ? 0 : max(0, chapters.firstIndex { $0.id == progress.trackId } ?? 0)
        self.book = book; self.profile = profile; downloads = nil
        entries = chapters.map { QueueEntry(song: $0) }
        canonical = entries.map(\.id)
        chapterIndex = saved; index = saved; speed = 1
        loadCurrent(seek: progress.completed == true ? 0 : Double(progress.positionMs ?? 0) / 1000)
    }

    func playBook(_ book: Album, chapter: Int, profile: Profile) {
        if self.book?.id != book.id {
            playBook(book, progress: BookProgress(albumId: book.id, trackId: nil, positionMs: 0, completed: false), profile: profile)
        }
        guard entries.indices.contains(chapter) else { return }
        saveBookProgress()
        index = chapter; chapterIndex = chapter; loadCurrent()
    }
    var activeBookMarker: Int {
        guard let book else { return 0 }
        let markers = book.navigation
        let last = markers.lastIndex { $0.fileIndex == chapterIndex && Double($0.startMs) <= position * 1000 }
        return last ?? markers.firstIndex { $0.fileIndex == chapterIndex } ?? 0
    }
    func selectBookMarker(_ markerIndex: Int) {
        guard let book, book.navigation.indices.contains(markerIndex) else { return }
        let marker = book.navigation[markerIndex]
        if chapterIndex == marker.fileIndex { seek(Double(marker.startMs) / 1000); resume() }
        else { saveBookProgress(); index = marker.fileIndex; chapterIndex = index; loadCurrent(seek: Double(marker.startMs) / 1000) }
    }
    func previousChapter() {
        guard let book, book.navigation.indices.contains(activeBookMarker) else { return }
        let marker = book.navigation[activeBookMarker]
        selectBookMarker(position > Double(marker.startMs) / 1000 + 5 ? activeBookMarker : activeBookMarker - 1)
    }
    func nextChapter() { selectBookMarker(activeBookMarker + 1) }
    func restartBook() {
        guard let book else { return }
        let markers = book.navigation
        if markers.indices.contains(activeBookMarker), let title = markers[activeBookMarker].bookTitle,
           let first = markers.firstIndex(where: { $0.bookTitle == title }) { selectBookMarker(first) }
        else { index = 0; chapterIndex = 0; loadCurrent() }
    }
    func setSpeed(_ value: Double) { speed = value; audio.rate = playing ? Float(value) : 0; updateNowPlaying() }

    func toggle() { playing ? pause() : resume() }
    func pause() { audio.pause(); playing = false; saveBookProgress(); updateNowPlaying() }
    func resume() {
        guard current != nil else { return }
        #if os(iOS)
        try? AVAudioSession.sharedInstance().setActive(true)
        #endif
        audio.playImmediately(atRate: Float(book == nil ? 1 : speed))
        playing = true; updateNowPlaying()
    }
    func seek(_ seconds: Double) {
        let value = max(0, min(seconds, duration > 0 ? duration : seconds))
        audio.seek(to: CMTime(seconds: value, preferredTimescale: 1000))
        position = value; saveBookProgress(); updateNowPlaying()
    }

    func stop() {
        saveBookProgress()
        audio.pause(); audio.replaceCurrentItem(with: nil)
        endObserver.map(NotificationCenter.default.removeObserver)
        failObserver.map(NotificationCenter.default.removeObserver)
        endObserver = nil; failObserver = nil; statusObserver = nil
        entries = []; canonical = []; index = -1; book = nil; profile = nil; downloads = nil
        nowArtwork = nil
        position = 0; duration = 0; playing = false; error = nil
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }

    private func loadCurrent(seek: Double = 0, mp3: Bool = false) {
        guard let song = current, let profile else { return }
        error = nil; position = seek; duration = Double(song.duration ?? 0)
        nowArtwork = nil
        if !mp3 { mp3Fallback = false; scrobbled = false }
        let url = (book == nil ? downloads?.localURL(song, profile: profile) : nil) ??
            (try? Subsonic(profile: profile).stream(song, mp3: mp3))
        guard let url else { error = "Could not open this track."; return }
        let item = AVPlayerItem(url: url)
        statusObserver = nil
        if let observer = endObserver { NotificationCenter.default.removeObserver(observer) }
        if let observer = failObserver { NotificationCenter.default.removeObserver(observer) }
        audio.replaceCurrentItem(with: item)
        statusObserver = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            guard item.status == .failed else { return }
            Task { @MainActor [weak self] in self?.playbackFailed() }
        }
        endObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor [weak self] in self?.ended() }
        }
        failObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemFailedToPlayToEndTime, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor [weak self] in self?.playbackFailed() }
        }
        if seek > 0 { audio.seek(to: CMTime(seconds: seek, preferredTimescale: 1000)) }
        resume()
        #if os(iOS)
        let occurrence = entries[index].id
        Task {
            let id = song.coverArt ?? song.albumId
            let local = downloads?.localArtwork(id, profile: profile)
            let data: Data?
            if let local { data = try? Data(contentsOf: local) }
            else if let url = Subsonic(profile: profile).artwork(id, size: 512) {
                let response = try? await URLSession.shared.data(from: url)
                data = response?.0
            } else { data = nil }
            guard entries.indices.contains(index), entries[index].id == occurrence,
                  let data, let image = UIImage(data: data) else { return }
            nowArtwork = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
            updateNowPlaying()
        }
        #endif
        if book == nil && !mp3 { Task { try? await Subsonic(profile: profile).scrobble(song.id, submission: false) } }
    }

    private func ended() {
        if book != nil {
            saveBookProgress(completed: index + 1 >= entries.count)
            if index + 1 < entries.count { index += 1; chapterIndex = index; loadCurrent() }
            else { audio.pause(); playing = false; updateNowPlaying() }
        } else if repeatEnabled, entries.indices.contains(index) {
            let entry = entries.remove(at: index)
            entries.append(entry)
            loadCurrent()
        } else { next() }
    }

    private func playbackFailed() {
        guard let song = current, let profile else { return }
        if book == nil, !mp3Fallback, downloads?.localURL(song, profile: profile) == nil {
            mp3Fallback = true; loadCurrent(mp3: true)
        } else { pause(); error = "This track could not be played." }
    }

    private func tick(_ time: CMTime) {
        guard current != nil else { return }
        if time.seconds.isFinite { position = max(0, time.seconds) }
        if let seconds = audio.currentItem?.duration.seconds, seconds.isFinite, seconds > 0 { duration = seconds }
        if book != nil {
            if playing && Int(position) >= lastProgressSave + 5 {
                lastProgressSave = Int(position); saveBookProgress()
            }
        } else if !scrobbled, let song = current, let profile,
                  position >= min(240, max(1, duration / 2)) {
            scrobbled = true
            Task { try? await Subsonic(profile: profile).scrobble(song.id, submission: true) }
        }
        updateNowPlaying()
    }

    private func saveBookProgress(completed: Bool = false) {
        guard let book, let song = current, let profile else { return }
        let milliseconds = Int(max(0, position) * 1000)
        Task { try? await Subsonic(profile: profile).saveProgress(book.id, track: song.id,
                                                                milliseconds: milliseconds, completed: completed) }
    }

    private func updateNowPlaying() {
        guard let song = current else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: book?.navigation.indices.contains(activeBookMarker) == true
                ? (book?.navigation[activeBookMarker].title ?? song.title) : song.title,
            MPMediaItemPropertyArtist: book?.artist ?? song.artist ?? "Unknown artist",
            MPMediaItemPropertyAlbumTitle: book?.name ?? song.album ?? "",
            MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: position,
            MPNowPlayingInfoPropertyPlaybackRate: playing ? (book == nil ? 1 : speed) : 0
        ]
        if let nowArtwork { info[MPMediaItemPropertyArtwork] = nowArtwork }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }
}

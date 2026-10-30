import CryptoKit
import Foundation

struct SavedTrack: Codable, Identifiable {
    var id: String { key }
    var key: String
    var server: String
    var song: Song
    var album: Album
    var state: String
    var bytes: Int64 = 0
    var direct: Bool
    var fromAlbum: Bool
    var error: String?
}

final class DownloadDelegate: NSObject, URLSessionDownloadDelegate {
    weak var owner: Downloads?
    private let pendingFinishes = DispatchGroup()

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        #if os(iOS)
        DispatchQueue.global().async { [pendingFinishes] in
            pendingFinishes.wait()
            Task { @MainActor in MusicDelegate.finishBackgroundEvents() }
        }
        #endif
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let key = downloadTask.taskDescription else { return }
        pendingFinishes.enter()
        let staging = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        do {
            try FileManager.default.moveItem(at: location, to: staging)
            let good = (downloadTask.response as? HTTPURLResponse).map { (200..<300).contains($0.statusCode) } ?? false
            Task { @MainActor [weak owner, pendingFinishes] in
                await owner?.finish(key, temporary: staging, valid: good)
                pendingFinishes.leave()
            }
        } catch {
            Task { @MainActor [weak owner, pendingFinishes] in
                owner?.fail(key, message: error.localizedDescription)
                pendingFinishes.leave()
            }
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let key = task.taskDescription, let error else { return }
        Task { @MainActor [weak owner] in owner?.fail(key, message: error.localizedDescription) }
    }
}

@MainActor @Observable final class Downloads {
    private(set) var tracks: [String: SavedTrack] = [:]
    @ObservationIgnored private let delegate = DownloadDelegate()
    @ObservationIgnored private var session: URLSession!
    @ObservationIgnored private let folder: URL

    init() {
        folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("MusicDownloads", isDirectory: true)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        if let data = try? Data(contentsOf: folder.appendingPathComponent("index.json")),
           let saved = try? JSONDecoder().decode([String: SavedTrack].self, from: data) { tracks = saved }
        profiles = Accounts().profiles
        delegate.owner = self
        session = URLSession(configuration: .background(withIdentifier: "com.samhuckaby.music.downloads"), delegate: delegate, delegateQueue: nil)
    }

    func serverIdentifier(_ profile: Profile) -> String { serverKey(profile) }

    private func serverKey(_ profile: Profile) -> String {
        let data = Data("\(profile.id)/\(profile.baseURL)/\(profile.username)".utf8)
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private func key(_ song: Song, profile: Profile) -> String {
        serverKey(profile) + "-" + SHA256.hash(data: Data(song.id.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    private func file(_ key: String) -> URL { folder.appendingPathComponent(key + ".mp3") }
    private func artworkFile(_ id: String, server: String) -> URL {
        let digest = SHA256.hash(data: Data(id.utf8)).map { String(format: "%02x", $0) }.joined()
        return folder.appendingPathComponent(server + "-art-" + digest + ".jpg")
    }

    func localURL(_ song: Song, profile: Profile) -> URL? {
        let name = key(song, profile: profile)
        return tracks[name]?.state == "saved" && FileManager.default.fileExists(atPath: file(name).path) ? file(name) : nil
    }

    func localArtwork(_ id: String?, profile: Profile) -> URL? {
        guard let id else { return nil }
        let url = artworkFile(id, server: serverKey(profile))
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    func isSaved(_ song: Song, profile: Profile) -> Bool { localURL(song, profile: profile) != nil }
    func savedCount(profile: Profile) -> Int { tracks.values.filter { $0.server == serverKey(profile) && $0.state == "saved" }.count }
    func bytes(profile: Profile) -> Int64 { tracks.values.filter { $0.server == serverKey(profile) && $0.state == "saved" }.reduce(0) { $0 + $1.bytes } }
    func songs(profile: Profile) -> [Song] { tracks.values.filter { $0.server == serverKey(profile) && $0.state == "saved" }.map(\.song).sorted { $0.title < $1.title } }
    func albums(profile: Profile) -> [Album] {
        var byID: [String: Album] = [:]
        for track in tracks.values where track.server == serverKey(profile) && track.state == "saved" {
            var album = byID[track.album.id] ?? track.album
            if byID[track.album.id] == nil { album.song = [] }
            var songs = album.song ?? []
            if !songs.contains(where: { $0.id == track.song.id }) { songs.append(track.song) }
            album.song = songs.sorted { ($0.track ?? 0) < ($1.track ?? 0) }
            byID[album.id] = album
        }
        return byID.values.sorted { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
    }
    func album(_ id: String, profile: Profile) -> Album? { albums(profile: profile).first { $0.id == id } }

    func save(_ album: Album, profile: Profile) {
        for song in album.song ?? [] { save(song, profile: profile, album: album, fromAlbum: true) }
    }

    func save(_ song: Song, profile: Profile, album: Album? = nil, fromAlbum: Bool = false) {
        if !profiles.contains(where: { $0.id == profile.id }) { profiles.append(profile) }
        let name = key(song, profile: profile)
        var metadata = album ?? Album(id: song.albumId ?? "song:" + song.id, name: song.album ?? song.title,
                                      artist: song.artist, artistId: song.artistId, coverArt: song.coverArt)
        metadata.song = nil
        var item = tracks[name] ?? SavedTrack(key: name, server: serverKey(profile), song: song,
            album: metadata,
            state: "queued", direct: !fromAlbum, fromAlbum: fromAlbum)
        item.direct = item.direct || !fromAlbum
        item.fromAlbum = item.fromAlbum || fromAlbum
        if item.state == "saved" && FileManager.default.fileExists(atPath: file(name).path) { tracks[name] = item; persist(); return }
        item.state = "queued"; item.error = nil
        tracks[name] = item; persist()
        do {
            var request = URLRequest(url: try Subsonic(profile: profile).stream(song, mp3: true))
            request.timeoutInterval = 60
            let task = session.downloadTask(with: request)
            task.taskDescription = name
            item.state = "downloading"; tracks[name] = item; persist()
            task.resume()
        } catch { fail(name, message: error.localizedDescription) }
    }

    func finish(_ key: String, temporary: URL, valid: Bool) async {
        defer { try? FileManager.default.removeItem(at: temporary) }
        guard var item = tracks[key] else { return }
        guard valid else { fail(key, message: "Server returned an invalid download."); return }
        do {
            let bytes = Int64((try FileManager.default.attributesOfItem(atPath: temporary.path)[.size] as? NSNumber)?.int64Value ?? 0)
            guard bytes > 0 else { fail(key, message: "Downloaded file is empty."); return }
            try? FileManager.default.removeItem(at: file(key))
            try FileManager.default.moveItem(at: temporary, to: file(key))
            item.state = "saved"; item.bytes = bytes; item.error = nil
            tracks[key] = item; persist()
            if let art = item.song.coverArt, let profile = currentProfile(for: item),
               let url = Subsonic(profile: profile).artwork(art, size: 512) {
                let destination = artworkFile(art, server: item.server)
                if !FileManager.default.fileExists(atPath: destination.path),
                   let (data, _) = try? await URLSession.shared.data(from: url), data.count < 6_000_000 {
                    try? data.write(to: destination, options: .atomic)
                }
            }
        } catch { fail(key, message: error.localizedDescription) }
    }

    // The current account is supplied by the app when it starts; existing background tasks still
    // complete if it is absent. Artwork is fetched on the next download request in that case.
    @ObservationIgnored var profiles: [Profile] = []
    private func currentProfile(for item: SavedTrack) -> Profile? { profiles.first { serverKey($0) == item.server } }

    func fail(_ key: String, message: String) {
        guard var item = tracks[key] else { return }
        item.state = "failed"; item.error = message
        tracks[key] = item; persist()
    }

    func remove(_ song: Song, profile: Profile) {
        let name = key(song, profile: profile)
        guard var item = tracks[name] else { return }
        if item.fromAlbum { item.direct = false; tracks[name] = item }
        else { tracks.removeValue(forKey: name); cancel(name); try? FileManager.default.removeItem(at: file(name)) }
        persist()
    }

    func removeAlbum(_ album: Album, profile: Profile) {
        for song in album.song ?? [] {
            let name = key(song, profile: profile)
            guard var item = tracks[name] else { continue }
            if item.direct { item.fromAlbum = false; tracks[name] = item }
            else { tracks.removeValue(forKey: name); cancel(name); try? FileManager.default.removeItem(at: file(name)) }
        }
        persist()
    }

    func clear(profile: Profile) {
        let server = serverKey(profile)
        for key in tracks.keys.filter({ tracks[$0]?.server == server }) {
            tracks.removeValue(forKey: key)
            cancel(key)
            try? FileManager.default.removeItem(at: file(key))
        }
        if let files = try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil) {
            for file in files where file.lastPathComponent.hasPrefix(server + "-art-") { try? FileManager.default.removeItem(at: file) }
        }
        persist()
    }

    private func cancel(_ key: String) {
        session.getAllTasks { tasks in
            for task in tasks where task.taskDescription == key { task.cancel() }
        }
    }

    private func persist() {
        if let data = try? JSONEncoder().encode(tracks) { try? data.write(to: folder.appendingPathComponent("index.json"), options: .atomic) }
    }
}

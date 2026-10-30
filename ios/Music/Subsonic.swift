import CryptoKit
import Foundation

enum SubsonicError: LocalizedError {
    case invalidURL, invalidResponse, server(String)
    var errorDescription: String? {
        switch self {
        case .invalidURL: "Enter a valid server address."
        case .invalidResponse: "The server returned an unexpected response."
        case .server(let message): message
        }
    }
}

struct Subsonic {
    let profile: Profile

    func url(_ method: String, _ parameters: [String: String] = [:]) throws -> URL {
        let salt = (0..<8).map { _ in String(format: "%02x", UInt8.random(in: 0...255)) }.joined()
        let token = Insecure.MD5.hash(data: Data((profile.password + salt).utf8))
            .map { String(format: "%02x", $0) }.joined()
        guard var parts = URLComponents(string: profile.baseURL + "/rest/" + method + ".view"),
              ["http", "https"].contains(parts.scheme?.lowercased() ?? ""),
              parts.host != nil else { throw SubsonicError.invalidURL }
        let credentials = ["u": profile.username, "t": token, "s": salt,
                           "v": "1.16.1", "c": "music", "f": "json"]
        parts.queryItems = credentials.merging(parameters) { _, new in new }
            .sorted { $0.key < $1.key }.map { URLQueryItem(name: $0.key, value: $0.value) }
        guard let url = parts.url else { throw SubsonicError.invalidURL }
        return url
    }

    func stream(_ song: Song, mp3: Bool = false) throws -> URL {
        var args = ["id": song.id]
        if let rate = profile.maxBitRate { args["maxBitRate"] = String(rate) }
        if mp3 { args["format"] = "mp3" }
        return try url("stream", args)
    }

    func artwork(_ id: String?, size: Int = 320) -> URL? {
        guard let id, !id.isEmpty else { return nil }
        return try? url("getCoverArt", ["id": id, "size": String(size)])
    }

    private func root(_ method: String, _ args: [String: String] = [:]) async throws -> [String: Any] {
        var request = URLRequest(url: try url(method, args))
        request.timeoutInterval = 25
        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw SubsonicError.server("Server returned HTTP \((response as? HTTPURLResponse)?.statusCode ?? 0).")
        }
        guard let envelope = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let root = envelope["subsonic-response"] as? [String: Any] else { throw SubsonicError.invalidResponse }
        if root["status"] as? String != "ok" {
            throw SubsonicError.server((root["error"] as? [String: Any])?["message"] as? String ?? "Subsonic request failed.")
        }
        return root
    }

    private func decode<T: Decodable>(_ value: Any?, as type: T.Type = T.self) throws -> T {
        guard let value else { throw SubsonicError.invalidResponse }
        return try JSONDecoder().decode(T.self, from: JSONSerialization.data(withJSONObject: value, options: [.fragmentsAllowed]))
    }

    private func array<T: Decodable>(_ value: Any?) throws -> [T] {
        guard let value else { return [] }
        return try decode(value is [Any] ? value : [value], as: [T].self)
    }

    func ping() async throws { _ = try await root("ping") }

    func artists() async throws -> [Artist] {
        let r = try await root("getArtists")
        let indexes = (r["artists"] as? [String: Any])?["index"]
        let entries = indexes as? [[String: Any]] ?? (indexes as? [String: Any]).map { [$0] } ?? []
        return try entries.flatMap { try array($0["artist"]) as [Artist] }
    }

    func artist(_ id: String) async throws -> Artist {
        let r = try await root("getArtist", ["id": id])
        guard var detail = r["artist"] as? [String: Any] else { throw SubsonicError.invalidResponse }
        if let album = detail["album"], !(album is [Any]) { detail["album"] = [album] }
        return try decode(detail)
    }

    func albums(_ type: String, size: Int = 40, offset: Int = 0, genre: String? = nil) async throws -> [Album] {
        var args = ["type": type, "size": String(size), "offset": String(offset)]
        if let genre { args["genre"] = genre }
        let r = try await root("getAlbumList2", args)
        return try array((r["albumList2"] as? [String: Any])?["album"])
    }

    func album(_ id: String) async throws -> Album {
        let r = try await root("getAlbum", ["id": id])
        return try decode(r["album"])
    }

    func genres() async throws -> [Genre] {
        let r = try await root("getGenres")
        return try array((r["genres"] as? [String: Any])?["genre"])
    }

    func genreSongs(_ genre: String, count: Int = 40, offset: Int = 0) async throws -> [Song] {
        let r = try await root("getSongsByGenre", ["genre": genre, "count": String(count), "offset": String(offset)])
        return try array((r["songsByGenre"] as? [String: Any])?["song"])
    }

    func search(_ query: String, count: Int = 20, offset: Int = 0, artistCount: Int? = nil,
                albumCount: Int? = nil, songCount: Int? = nil) async throws -> SearchResults {
        let r = try await root("search3", ["query": query, "artistCount": String(artistCount ?? count),
                                          "albumCount": String(albumCount ?? count),
                                          "songCount": String(songCount ?? count), "songOffset": String(offset)])
        let result = r["searchResult3"] as? [String: Any] ?? [:]
        return try SearchResults(artists: array(result["artist"]), albums: array(result["album"]), songs: array(result["song"]))
    }

    func searchWithGenres(_ query: String) async throws -> SearchResults {
        var result = try await search(query)
        result.artists = try await filterMusicArtists(result.artists)
        guard let genres = try? await genres() else { return result }
        let matches = genres.filter { $0.value.localizedCaseInsensitiveContains(query) }
            .sorted { a, b in
                let ar = a.value.caseInsensitiveCompare(query) == .orderedSame ? 0 : (a.value.lowercased().hasPrefix(query.lowercased()) ? 1 : 2)
                let br = b.value.caseInsensitiveCompare(query) == .orderedSame ? 0 : (b.value.lowercased().hasPrefix(query.lowercased()) ? 1 : 2)
                return ar == br ? a.value < b.value : ar < br
            }.prefix(5)
        for genre in matches {
            let albums = (try? await albums("byGenre", size: 20, genre: genre.value)) ?? []
            let songs = (try? await genreSongs(genre.value, count: 20)) ?? []
            for album in albums where !result.albums.contains(where: { $0.id == album.id }) { result.albums.append(album) }
            for song in songs where !result.songs.contains(where: { $0.id == song.id }) { result.songs.append(song) }
        }
        return result
    }

    func books(_ type: String, size: Int = 40, offset: Int = 0, genre: String? = nil) async throws -> [Album] {
        var args = ["type": type, "size": String(size), "offset": String(offset)]
        if let genre { args["genre"] = genre }
        let r = try await root("getAudiobooks", args)
        return try array((r["audiobooks"] as? [String: Any])?["album"])
    }

    func authors() async throws -> [Artist] {
        let r = try await root("getAudiobookAuthors")
        return try array((r["audiobookAuthors"] as? [String: Any])?["author"])
    }

    func author(_ id: String, size: Int = 41, offset: Int = 0) async throws -> Artist {
        let r = try await root("getAudiobookAuthor", ["id": id, "size": String(size), "offset": String(offset)])
        guard var detail = r["audiobookAuthor"] as? [String: Any] else { throw SubsonicError.invalidResponse }
        if let album = detail["album"], !(album is [Any]) { detail["album"] = [album] }
        return try decode(detail)
    }

    func musicArtists() async throws -> [Artist] {
        try await filterMusicArtists(artists())
    }

    func filterMusicArtists(_ candidates: [Artist]) async throws -> [Artist] {
        guard !candidates.isEmpty else { return candidates }
        let authors: [Artist]
        do { authors = try await self.authors() }
        catch {
            if Task.isCancelled { throw error }
            return candidates
        }
        var included: [Artist] = []
        for start in stride(from: 0, to: candidates.count, by: 4) {
            let batch = Array(candidates[start..<min(start + 4, candidates.count)])
            let verified = await withTaskGroup(of: (Int, Artist?).self) { group in
                for (index, candidate) in batch.enumerated() {
                    group.addTask {
                        guard let author = matchingAuthor(candidate, authors: authors) else { return (index, candidate) }
                        do {
                            let keep = try await hasMusic(candidate, author: author)
                            return (index, keep ? candidate : nil)
                        } catch { return (index, candidate) }
                    }
                }
                var results = Array<Artist?>(repeating: nil, count: batch.count)
                for await (index, artist) in group { results[index] = artist }
                return results
            }
            included.append(contentsOf: verified.compactMap { $0 })
            try Task.checkCancellation()
        }
        return included
    }

    private func matchingAuthor(_ artist: Artist, authors: [Artist]) -> Artist? {
        if let exact = authors.first(where: { $0.id == artist.id }) { return exact }
        let matches = authors.filter {
            $0.name.trimmingCharacters(in: .whitespaces).localizedCaseInsensitiveCompare(
                artist.name.trimmingCharacters(in: .whitespaces)) == .orderedSame
        }
        return matches.count == 1 ? matches[0] : nil
    }

    private func hasMusic(_ artist: Artist, author: Artist) async throws -> Bool {
        async let detail = self.artist(artist.id)
        async let books = self.bookIDs(author.id)
        let (albums, bookIDs) = try await (detail.album ?? [], books)
        if albums.contains(where: { !bookIDs.contains($0.id) }) { return true }
        for offset in stride(from: 0, to: 2000, by: 250) {
            let response = try await root("search3", ["query": artist.name, "artistCount": "0",
                                                      "albumCount": "0", "songCount": "250",
                                                      "songOffset": String(offset)])
            guard let result = response["searchResult3"] as? [String: Any] else { throw SubsonicError.invalidResponse }
            let page: [Song] = try array(result["song"])
            if page.contains(where: { $0.connected(to: artist.id) && ($0.albumId == nil || !bookIDs.contains($0.albumId!)) }) {
                return true
            }
            if page.count < 250 { return false }
        }
        return true // An incomplete credit scan must not hide a real musician.
    }

    private func bookIDs(_ authorID: String) async throws -> Set<String> {
        var ids = Set<String>()
        for offset in stride(from: 0, to: 2000, by: 40) {
            let books = try await author(authorID, size: 40, offset: offset).album ?? []
            ids.formUnion(books.map(\.id))
            if books.count < 40 { return ids }
        }
        throw SubsonicError.server("Audiobook author catalog is too large to classify safely.")
    }

    func bookGenres() async throws -> [Genre] {
        let r = try await root("getAudiobookGenres")
        return try array((r["audiobookGenres"] as? [String: Any])?["genre"])
    }

    func searchBooks(_ query: String, offset: Int = 0) async throws -> [Album] {
        let r = try await root("searchAudiobooks", ["query": query, "size": "41", "offset": String(offset)])
        return try array((r["audiobooks"] as? [String: Any])?["album"])
    }

    func book(_ id: String) async throws -> Album {
        let r = try await root("getAudiobook", ["id": id])
        return try decode(r["audiobook"])
    }

    func progress(_ id: String) async throws -> BookProgress {
        let r = try await root("getAudiobookProgress", ["id": id])
        return try decode(r["audiobookProgress"])
    }

    func saveProgress(_ id: String, track: String, milliseconds: Int, completed: Bool) async throws {
        _ = try await root("saveAudiobookProgress", ["id": id, "trackId": track,
            "positionMs": String(max(0, milliseconds)), "completed": completed ? "true" : "false"])
    }

    func scrobble(_ id: String, submission: Bool) async throws {
        _ = try await root("scrobble", ["id": id, "submission": submission ? "true" : "false"])
    }
}

import Foundation

struct Profile: Codable, Identifiable, Hashable {
    var id = UUID().uuidString
    var name: String
    var url: String
    var username: String
    var password: String
    var maxBitRate: Int?

    var baseURL: String {
        var value = url.trimmingCharacters(in: .whitespacesAndNewlines)
        while value.hasSuffix("/") { value.removeLast() }
        if value.hasSuffix("/rest") { value.removeLast(5) }
        return value
    }
}

struct Artist: Codable, Identifiable, Hashable {
    var id: String
    var name: String
    var albumCount: Int?
    var coverArt: String?
    var album: [Album]?
}

struct Album: Codable, Identifiable, Hashable {
    var id: String
    var name: String
    var artist: String?
    var artistId: String?
    var coverArt: String?
    var songCount: Int?
    var duration: Int?
    var year: Int?
    var genre: String?
    var genres: [GenreName]?
    var song: [Song]?
    var embeddedChapter: [ChapterMarker]? = nil
    var bookGroup: [BookGroup]? = nil

    var navigation: [BookMarker] {
        (song ?? []).enumerated().flatMap { index, file -> [BookMarker] in
            let markers = (embeddedChapter ?? []).filter { $0.trackId == file.id }
            if markers.isEmpty {
                return [BookMarker(id: file.id, fileIndex: index, title: file.title, startMs: 0, endMs: (file.duration ?? 0) * 1000, bookTitle: nil)]
            }
            return markers.map { marker in
                let group = bookGroup?.first { $0.trackId == file.id && $0.chapterIds.contains(marker.id) }
                return BookMarker(id: marker.id, fileIndex: index, title: marker.title, startMs: marker.startMs, endMs: marker.endMs, bookTitle: group?.title)
            }
        }
    }
}

struct ChapterMarker: Codable, Hashable {
    var id: String
    var trackId: String
    var title: String
    var startMs: Int
    var endMs: Int
}

struct BookGroup: Codable, Hashable {
    var id: String
    var trackId: String
    var title: String
    var startMs: Int
    var endMs: Int
    var chapterIds: [String]
}

struct BookMarker: Identifiable {
    var id: String
    var fileIndex: Int
    var title: String
    var startMs: Int
    var endMs: Int
    var bookTitle: String?
}

struct GenreName: Codable, Hashable { var name: String }

struct Song: Codable, Identifiable, Hashable {
    var id: String
    var title: String
    var album: String?
    var albumId: String?
    var artist: String?
    var artistId: String?
    var artists: [ArtistRef]?
    var albumArtists: [ArtistRef]?
    var contributors: [Contributor]?
    var coverArt: String?
    var duration: Int?
    var year: Int?
    var track: Int?
    var suffix: String?
    var contentType: String?

    func connected(to id: String) -> Bool {
        artistId == id || artists?.contains(where: { $0.id == id }) == true ||
        albumArtists?.contains(where: { $0.id == id }) == true ||
        contributors?.contains(where: { $0.artist.id == id }) == true
    }
}

struct ArtistRef: Codable, Hashable { var id: String; var name: String? }
struct Contributor: Codable, Hashable { var role: String; var subRole: String?; var artist: ArtistRef }

struct Genre: Codable, Identifiable, Hashable {
    var value: String
    var name: String?
    var songCount: Int?
    var albumCount: Int?
    var id: String { value }
    var label: String { value == "__audiobook_uncategorized__" ? "Uncategorized" : (name ?? value) }
}

struct BookProgress: Codable {
    var albumId: String?
    var trackId: String?
    var positionMs: Int?
    var completed: Bool?
}

struct SearchResults {
    var artists: [Artist] = []
    var albums: [Album] = []
    var songs: [Song] = []
}

enum LibraryMode: String, CaseIterable { case music = "Music", audiobooks = "Audiobooks" }
enum LibrarySection: String, CaseIterable, Identifiable {
    case artists = "Artists", albums = "Albums", genres = "Genres"
    case authors = "Authors", books = "Audiobooks"
    var id: String { rawValue }
}

enum Destination: Hashable {
    case section(LibrarySection), artist(String), album(String), genre(String)
    case author(String), book(String), bookGenre(String), nowPlaying
}

func durationText(_ seconds: Double) -> String {
    guard seconds.isFinite else { return "0:00" }
    let total = max(0, Int(seconds))
    return total >= 3600
        ? String(format: "%d:%02d:%02d", total / 3600, total / 60 % 60, total % 60)
        : String(format: "%d:%02d", total / 60, total % 60)
}

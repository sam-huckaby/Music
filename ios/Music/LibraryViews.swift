import SwiftUI

struct HomeScreen: View {
    let mode: LibraryMode
    let profile: Profile
    let offline: Bool
    @Binding var path: [Destination]
    @Environment(Downloads.self) private var downloads

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 28) {
                Text("Your \(mode == .music ? "music" : "stories"), where you live.")
                    .font(.system(.largeTitle, design: .serif).weight(.semibold)).padding(.horizontal)
                if offline && mode == .music {
                    Text("Downloaded albums").font(.title2).padding(.horizontal)
                    albumGrid(downloads.albums(profile: profile), profile: profile, path: $path).padding(.horizontal)
                } else if mode == .music {
                    albumShelf("Recently played", type: "recent", section: .albums)
                    artistShelf("Across your library", books: false)
                    genreShelf("Pick a genre", books: false)
                    albumShelf("New to the shelf", type: "newest", section: .albums)
                } else {
                    albumShelf("Recently played", type: "recent", section: .books)
                    artistShelf("Across your library", books: true)
                    genreShelf("Pick a genre", books: true)
                    albumShelf("New to the shelf", type: "newest", section: .books)
                }
            }.padding(.vertical)
        }
        .navigationTitle(mode.rawValue)
        .background(Theme.background)
    }

    private func heading(_ name: String, _ section: LibrarySection) -> some View {
        HStack {
            Text(name).font(.system(.title2, design: .serif))
            Spacer()
            Button("See all") { path.append(.section(section)) }.font(.subheadline)
        }.padding(.horizontal)
    }

    private func albumShelf(_ name: String, type: String, section: LibrarySection) -> some View {
        VStack(alignment: .leading) {
            heading(name, section)
            Loading(key: "\(profile.id)-\(section)-\(type)", load: {
                if section == .books { return try await Subsonic(profile: profile).books(type, size: 16) }
                return try await Subsonic(profile: profile).albums(type, size: type == "recent" ? 100 : 16)
            }) { (albums: [Album]) in
                ScrollView(.horizontal) {
                    HStack(alignment: .top, spacing: 14) {
                        ForEach(albums.prefix(16)) { album in
                            Button { path.append(section == .books ? .book(album.id) : .album(album.id)) } label: {
                                AlbumTile(album: album, profile: profile).frame(width: 145)
                            }.buttonStyle(.plain)
                        }
                    }.padding(.horizontal)
                }.scrollIndicators(.hidden)
            }.frame(minHeight: 170)
        }
    }

    private func artistShelf(_ name: String, books: Bool) -> some View {
        VStack(alignment: .leading) {
            heading(name, books ? .authors : .artists)
            Loading(key: "\(profile.id)-\(books)-artists", load: {
                books ? try await Subsonic(profile: profile).authors() : try await Subsonic(profile: profile).musicArtists()
            }) { (artists: [Artist]) in
                ScrollView(.horizontal) {
                    HStack(alignment: .top, spacing: 14) {
                        ForEach(Array(artists.prefix(16))) { artist in
                            Button { path.append(books ? .author(artist.id) : .artist(artist.id)) } label: {
                                ArtistTile(artist: artist, profile: profile).frame(width: 145)
                            }.buttonStyle(.plain)
                        }
                    }.padding(.horizontal)
                }.scrollIndicators(.hidden)
            }.frame(minHeight: 170)
        }
    }

    private func genreShelf(_ name: String, books: Bool) -> some View {
        VStack(alignment: .leading) {
            heading(name, .genres)
            Loading(key: "\(profile.id)-\(books)-genres", load: {
                books ? try await Subsonic(profile: profile).bookGenres() : try await Subsonic(profile: profile).genres()
            }) { (genres: [Genre]) in
                ScrollView(.horizontal) {
                    HStack(alignment: .top, spacing: 14) {
                        ForEach(Array(genres.prefix(16))) { genre in
                            Button { path.append(books ? .bookGenre(genre.value) : .genre(genre.value)) } label: {
                                GenreTile(genre: genre).frame(width: 125)
                            }.buttonStyle(.plain)
                        }
                    }.padding(.horizontal)
                }.scrollIndicators(.hidden)
            }.frame(minHeight: 150)
        }
    }
}

struct LibraryScreen: View {
    let mode: LibraryMode
    let profile: Profile
    @Binding var offline: Bool
    @Binding var path: [Destination]
    @Environment(Downloads.self) private var downloads

    var body: some View {
        List {
            if mode == .music {
                Toggle("Downloaded music only", isOn: $offline)
                if offline {
                    Button { path.append(.section(.artists)) } label: { Label("Downloaded artists", systemImage: "person.2") }
                    ForEach(downloads.albums(profile: profile)) { album in
                        Button { path.append(.album(album.id)) } label: {
                            Label(album.name, systemImage: "arrow.down.circle.fill")
                        }
                    }
                    if downloads.albums(profile: profile).isEmpty { Text("No downloaded music yet.").foregroundStyle(Theme.muted) }
                } else {
                    ForEach([LibrarySection.artists, .albums, .genres]) { section in
                        Button { path.append(.section(section)) } label: { Label(section.rawValue, systemImage: icon(section)) }
                    }
                }
            } else {
                ForEach([LibrarySection.authors, .books, .genres]) { section in
                    Button { path.append(.section(section)) } label: { Label(section.rawValue, systemImage: icon(section)) }
                }
            }
        }
        .navigationTitle("Library")
        .scrollContentBackground(.hidden).background(Theme.background)
    }

    private func icon(_ section: LibrarySection) -> String {
        switch section {
        case .artists, .authors: "person.2"
        case .genres: "tag"
        case .albums: "square.stack"
        case .books: "books.vertical"
        }
    }
}

struct CollectionScreen: View {
    let section: LibrarySection
    let mode: LibraryMode
    let offline: Bool
    let profile: Profile
    @Binding var path: [Destination]
    @State private var page = 0
    @State private var filter = ""
    @Environment(Downloads.self) private var downloads

    var body: some View {
        Loading(key: "\(profile.id)-\(section)-\(page)", load: {
            let api = Subsonic(profile: profile)
            if offline && mode == .music {
                switch section {
                case .albums: return CollectionItems(albums: downloads.albums(profile: profile))
                case .artists:
                    let artists = Dictionary(grouping: downloads.albums(profile: profile), by: { $0.artistId ?? $0.artist ?? "Unknown artist" })
                        .map { id, albums in Artist(id: id, name: albums.first?.artist ?? "Unknown artist", albumCount: albums.count) }
                    return CollectionItems(artists: artists.sorted { $0.name < $1.name })
                default: return CollectionItems()
                }
            }
            switch section {
            case .artists: return CollectionItems(artists: try await api.musicArtists())
            case .authors: return CollectionItems(artists: try await api.authors())
            case .genres: return CollectionItems(genres: mode == .audiobooks ? try await api.bookGenres() : try await api.genres(), bookGenres: mode == .audiobooks)
            case .albums: return CollectionItems(albums: try await api.albums("alphabeticalByName", size: 41, offset: page * 40))
            case .books: return CollectionItems(albums: try await api.books("alphabeticalByName", size: 41, offset: page * 40))
            }
        }) { items in
            ScrollView {
                VStack(spacing: 16) {
                    if section == .artists || section == .authors {
                        TextField("Filter \(section.rawValue.lowercased())", text: $filter)
                            .textFieldStyle(.roundedBorder)
                    }
                    let filteredArtists = items.artists.filter { filter.isEmpty || $0.name.localizedCaseInsensitiveContains(filter) }
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 18) {
                    ForEach(section == .albums || section == .books ? (offline ? items.albums : Array(items.albums.prefix(40))) : [], id: \.id) { album in
                        Button { path.append(section == .books ? .book(album.id) : .album(album.id)) } label: {
                            AlbumTile(album: album, profile: profile)
                        }.buttonStyle(.plain).accessibilityIdentifier("album-tile")
                    }
                    ForEach(Array(filteredArtists.dropFirst(page * 40).prefix(40)), id: \.id) { artist in
                        Button { path.append(section == .authors ? .author(artist.id) : .artist(artist.id)) } label: {
                            ArtistTile(artist: artist, profile: profile)
                        }.buttonStyle(.plain)
                    }
                    ForEach(items.genres.sorted(by: { $0.value.localizedStandardCompare($1.value) == .orderedAscending })) { genre in
                        Button { path.append(section == .genres && items.bookGenres ? .bookGenre(genre.value) : .genre(genre.value)) } label: {
                            GenreTile(genre: genre)
                        }.buttonStyle(.plain)
                    }
                    }
                }
                if ((section == .albums || section == .books) && !offline) || section == .artists || section == .authors {
                    HStack {
                        Button("Previous") { page -= 1 }.disabled(page == 0)
                        Spacer()
                        Text("Page \(page + 1)").foregroundStyle(Theme.muted)
                        Spacer()
                        Button("Next") { page += 1 }.disabled(
                            section == .artists || section == .authors
                                ? items.artists.filter { filter.isEmpty || $0.name.localizedCaseInsensitiveContains(filter) }.count <= (page + 1) * 40
                                : items.albums.count <= 40)
                    }.padding()
                }
            }.padding()
        }
        .navigationTitle(section.rawValue)
        .background(Theme.background)
        .onChange(of: filter) { _, _ in page = 0 }
    }
}

struct CollectionItems {
    var artists: [Artist] = []
    var albums: [Album] = []
    var genres: [Genre] = []
    var bookGenres = false
}

struct ArtistScreen: View {
    let id: String
    let offline: Bool
    let profile: Profile
    @Binding var path: [Destination]
    @Environment(Downloads.self) private var downloads
    @State private var songs: [Song] = []
    @State private var scanned = 0
    @State private var broad = false
    @State private var more = true

    var body: some View {
        Loading(key: "\(profile.id)-artist-\(id)-\(offline)", load: {
            if offline {
                let albums = downloads.albums(profile: profile).filter { $0.artistId == id || $0.artist == id }
                return Artist(id: id, name: albums.first?.artist ?? id, albumCount: albums.count, album: albums)
            }
            return try await Subsonic(profile: profile).artist(id)
        }) { (artist: Artist) in
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text(artist.name).font(.system(.largeTitle, design: .serif))
                    Text("Albums").font(.title2)
                    albumGrid(artist.album ?? [], profile: profile, path: $path)
                    let own = Set((artist.album ?? []).map(\.id))
                    let appearances = Dictionary(grouping: songs.filter { !own.contains($0.albumId ?? "") && $0.albumId != nil }, by: { $0.albumId ?? "" })
                        .compactMap { id, tracks -> Album? in
                            guard let song = tracks.first else { return nil }
                            return Album(id: id, name: song.album ?? "Unknown album", artist: song.artist, coverArt: song.coverArt)
                        }
                    if !appearances.isEmpty {
                        Text("Appears on").font(.title2)
                        albumGrid(appearances, profile: profile, path: $path)
                    }
                    Text("Connected songs").font(.title2)
                    ForEach(Array(songs.enumerated()), id: \.element.id) { index, song in
                        SongRow(song: song, profile: profile, songs: songs, index: index)
                    }
                    if more {
                        Button("Load more connected songs") { Task { await loadSongs(artist) } }
                            .frame(maxWidth: .infinity).padding()
                    } else if songs.isEmpty { Text("No accessible music").foregroundStyle(Theme.muted) }
                }.padding()
            }
            .task(id: "\(profile.id)-\(id)-\(offline)") {
                songs = offline ? downloads.songs(profile: profile).filter { $0.artistId == id || $0.artist == id } : []
                scanned = 0; broad = false; more = !offline
                if !offline { await loadSongs(artist) }
            }
        }
        .navigationTitle("Artist")
        .background(Theme.background)
    }

    private func loadSongs(_ artist: Artist) async {
        do {
            let page = try await Subsonic(profile: profile).search(broad ? "" : artist.name,
                count: 250, offset: scanned, artistCount: 0, albumCount: 0, songCount: 250)
            let ids = Set(songs.map(\.id))
            songs += page.songs.filter { $0.connected(to: id) && !ids.contains($0.id) }
            scanned += page.songs.count
            more = page.songs.count == 250
            if !more && songs.isEmpty && !broad { broad = true; scanned = 0; more = true }
        } catch { more = false }
    }
}

func albumGrid(_ albums: [Album], profile: Profile, path: Binding<[Destination]>, books: Bool = false) -> some View {
    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 18) {
        ForEach(albums) { album in
            Button { path.wrappedValue.append(books ? .book(album.id) : .album(album.id)) } label: {
                AlbumTile(album: album, profile: profile)
            }.buttonStyle(.plain)
        }
    }
}

struct AlbumScreen: View {
    let id: String
    let offline: Bool
    let profile: Profile
    @Binding var path: [Destination]
    @Environment(Playback.self) private var player
    @Environment(Downloads.self) private var downloads

    var body: some View {
        Loading(key: "\(profile.id)-album-\(id)-\(offline)", load: {
            if offline, let local = downloads.album(id, profile: profile) { return local }
            do { return try await Subsonic(profile: profile).album(id) }
            catch {
                if let local = downloads.album(id, profile: profile) { return local }
                throw error
            }
        }) { (album: Album) in
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Cover(id: album.coverArt ?? album.id, profile: profile, size: 512)
                        .frame(maxWidth: 260).frame(maxWidth: .infinity)
                    Text(album.name).font(.system(.largeTitle, design: .serif))
                    if let artist = album.artist { Button(artist) { if let id = album.artistId { path.append(.artist(id)) } } }
                    Text([album.year.map(String.init), album.genre, "\(album.song?.count ?? 0) songs"].compactMap { $0 }.joined(separator: " · "))
                        .foregroundStyle(Theme.muted)
                    HStack {
                        Button("Play album", systemImage: "play.fill") {
                            player.play(album.song ?? [], profile: profile, downloads: downloads)
                        }.buttonStyle(.borderedProminent)
                        if !(album.song ?? []).isEmpty && (album.song ?? []).allSatisfy({ downloads.isSaved($0, profile: profile) }) {
                            Button("Remove download", systemImage: "trash", role: .destructive) {
                                downloads.removeAlbum(album, profile: profile)
                            }.buttonStyle(.bordered)
                        } else {
                            Button("Download album", systemImage: "arrow.down.circle") {
                                downloads.save(album, profile: profile)
                            }.buttonStyle(.bordered)
                        }
                    }
                    ForEach(Array((album.song ?? []).enumerated()), id: \.element.id) { index, song in
                        SongRow(song: song, profile: profile, songs: album.song ?? [], index: index)
                    }
                }.padding()
            }
        }
        .navigationTitle("Album").phoneInlineTitle()
        .background(Theme.background)
    }
}

struct GenreScreen: View {
    let id: String
    let profile: Profile
    @Binding var path: [Destination]
    @State private var albumPage = 0
    @State private var songPage = 0

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Text(id).font(.system(.largeTitle, design: .serif))
                Text("Albums").font(.title2)
                Loading(key: "\(profile.id)-genre-albums-\(id)-\(albumPage)", load: {
                    try await Subsonic(profile: profile).albums("byGenre", size: 41, offset: albumPage * 40, genre: id)
                }) { (albums: [Album]) in
                    albumGrid(Array(albums.prefix(40)), profile: profile, path: $path)
                    HStack {
                        Button("Previous") { albumPage -= 1 }.disabled(albumPage == 0)
                        Spacer()
                        Button("Next") { albumPage += 1 }.disabled(albums.count <= 40)
                    }
                }
                Text("Songs").font(.title2)
                Loading(key: "\(profile.id)-genre-songs-\(id)-\(songPage)", load: {
                    try await Subsonic(profile: profile).genreSongs(id, count: 41, offset: songPage * 40)
                }) { (songs: [Song]) in
                    ForEach(Array(songs.prefix(40).enumerated()), id: \.element.id) { index, song in
                        SongRow(song: song, profile: profile, songs: Array(songs.prefix(40)), index: index)
                    }
                    HStack {
                        Button("Previous") { songPage -= 1 }.disabled(songPage == 0)
                        Spacer()
                        Button("Next") { songPage += 1 }.disabled(songs.count <= 40)
                    }
                }
            }.padding()
        }
        .navigationTitle("Genre").background(Theme.background)
    }
}

import SwiftUI

struct AuthorScreen: View {
    let id: String
    let profile: Profile
    @Binding var path: [Destination]
    @State private var page = 0

    var body: some View {
        Loading(key: "\(profile.id)-author-\(id)-\(page)", load: {
            try await Subsonic(profile: profile).author(id, offset: page * 40)
        }) { (author: Artist) in
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text(author.name).font(.system(.largeTitle, design: .serif))
                    albumGrid(Array((author.album ?? []).prefix(40)), profile: profile, path: $path, books: true)
                    HStack {
                        Button("Previous") { page -= 1 }.disabled(page == 0)
                        Spacer()
                        Button("Next") { page += 1 }.disabled((author.album ?? []).count <= 40)
                    }
                }.padding()
            }
        }
        .navigationTitle("Author").background(Theme.background)
    }
}

struct BookGenreScreen: View {
    let id: String
    let profile: Profile
    @Binding var path: [Destination]
    @State private var page = 0

    var body: some View {
        Loading(key: "\(profile.id)-book-genre-\(id)-\(page)", load: {
            try await Subsonic(profile: profile).books("byGenre", size: 41, offset: page * 40, genre: id)
        }) { (books: [Album]) in
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text(id == "__audiobook_uncategorized__" ? "Uncategorized" : id).font(.system(.largeTitle, design: .serif))
                    albumGrid(Array(books.prefix(40)), profile: profile, path: $path, books: true)
                    HStack {
                        Button("Previous") { page -= 1 }.disabled(page == 0)
                        Spacer()
                        Button("Next") { page += 1 }.disabled(books.count <= 40)
                    }
                }.padding()
            }
        }
        .navigationTitle("Genre").background(Theme.background)
    }
}

struct BookScreen: View {
    let id: String
    let profile: Profile
    @Binding var path: [Destination]
    @Environment(Playback.self) private var player

    var body: some View {
        Loading(key: "\(profile.id)-book-\(id)", load: {
            async let book = Subsonic(profile: profile).book(id)
            async let progress = Subsonic(profile: profile).progress(id)
            return try await (book, progress)
        }) { (book: Album, progress: BookProgress) in
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    PlaybackClock()
                    Cover(id: book.coverArt ?? book.id, profile: profile, size: 512)
                        .frame(maxWidth: 240).frame(maxWidth: .infinity)
                    PlaybackMarquee(title: book.name).font(.system(.largeTitle, design: .serif))
                    if let name = book.artist {
                        Button(name) { if let id = book.artistId { path.append(.author(id)) } }
                    }
                    Text("\(book.navigation.count) chapters · \(durationText(Double(book.duration ?? 0)))")
                        .foregroundStyle(Theme.muted)
                    if player.book?.id != book.id {
                        Button("\(progress.completed == true ? "Restart" : "Resume") book", systemImage: "play.fill") {
                            player.playBook(book, progress: progress, profile: profile)
                        }.buttonStyle(.borderedProminent)
                    } else {
                        BookControls()
                    }
                    Text("Chapters").font(.title2)
                    ForEach(Array(book.navigation.enumerated()), id: \.offset) { index, chapter in
                        if let title = chapter.bookTitle,
                           (index == 0 || book.navigation[index - 1].bookTitle != title) {
                            Button(title) {
                                if player.book?.id != book.id { player.playBook(book, chapter: chapter.fileIndex, profile: profile) }
                                player.selectBookMarker(index)
                            }.font(.title3).foregroundStyle(Theme.gold)
                        }
                        Button {
                            if player.book?.id != book.id { player.playBook(book, chapter: chapter.fileIndex, profile: profile) }
                            player.selectBookMarker(index)
                        } label: {
                            HStack {
                                Text("\(index + 1)").frame(width: 30).foregroundStyle(Theme.muted)
                                Text(chapter.title).lineLimit(2)
                                Spacer()
                                Text(durationText(Double(chapter.endMs - chapter.startMs) / 1000)).font(.caption).foregroundStyle(Theme.muted)
                            }.padding(.vertical, 10)
                        }.buttonStyle(.plain)
                    }
                }.padding()
            }
        }
        .navigationTitle("Audiobook").phoneInlineTitle()
        .background(Theme.background)
    }
}

struct BookControls: View {
    @Environment(Playback.self) private var player
    private let speeds: [Double] = [0.75, 1, 1.25, 1.5, 2]

    var body: some View {
        VStack(spacing: 10) {
            if let book = player.book, book.navigation.indices.contains(player.activeBookMarker) {
                let marker = book.navigation[player.activeBookMarker]
                Text((marker.bookTitle.map { $0 + " · " } ?? "") + marker.title).font(.headline).lineLimit(2)
            } else {
                Text(player.current?.title ?? "Chapter").font(.headline).lineLimit(2)
            }
            Slider(value: Binding(get: { player.position }, set: { player.seek($0) }), in: 0...max(1, player.duration))
                .accessibilityLabel("Chapter position")
            HStack { Text(durationText(player.position)); Spacer(); Text(durationText(player.duration)) }
                .font(.caption).foregroundStyle(Theme.muted)
            HStack(spacing: 22) {
                Button { player.previousChapter() } label: { Image(systemName: "backward.end.fill") }
                Button { player.seek(player.position - 10) } label: { Image(systemName: "gobackward.10") }
                Button { player.toggle() } label: { Image(systemName: player.playing ? "pause.circle.fill" : "play.circle.fill").font(.system(size: 50)) }
                Button { player.seek(player.position + 30) } label: { Image(systemName: "goforward.30") }
                Button { player.nextChapter() } label: { Image(systemName: "forward.end.fill") }
            }.buttonStyle(.plain)
            HStack {
                Button("Restart book") { player.restartBook() }
                Spacer()
                Picker("Speed", selection: Binding(get: { player.speed }, set: { player.setSpeed($0) })) {
                    ForEach(speeds, id: \.self) { speed in Text("\(speed.formatted())×").tag(speed) }
                }.pickerStyle(.menu)
            }
        }
        .padding().background(Theme.surface, in: RoundedRectangle(cornerRadius: 12))
    }
}

struct SearchScreen: View {
    let mode: LibraryMode
    let profile: Profile
    let offline: Bool
    @Binding var path: [Destination]
    @Environment(Downloads.self) private var downloads
    @State private var query = ""
    @State private var page = 0
    @FocusState private var searchFocused: Bool

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Image(systemName: "magnifyingglass").foregroundStyle(Theme.gold)
                TextField("Search \(mode.rawValue.lowercased())", text: $query)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .accessibilityIdentifier("music-search")
                    .focused($searchFocused)
                    .submitLabel(.search)
                    .onSubmit { searchFocused = false }
                if !query.isEmpty {
                    Button { query = "" } label: { Image(systemName: "xmark.circle.fill") }
                        .accessibilityLabel("Clear search")
                }
                if searchFocused { Button("Done") { searchFocused = false }.font(.subheadline) }
            }
            .padding(14)
            .background(Theme.surface, in: RoundedRectangle(cornerRadius: 12))
            .padding(.horizontal, 16).padding(.top, 12)
            Group {
            if query.trimmingCharacters(in: .whitespaces).count < 2 {
                ContentUnavailableView("Find something worth hearing", systemImage: "magnifyingglass",
                    description: Text("Search \(mode == .music ? "artists, albums and songs" : "audiobooks and authors")."))
            } else if offline && mode == .music {
                List {
                    Section("Downloaded albums") {
                        ForEach(downloads.albums(profile: profile).filter { $0.name.localizedCaseInsensitiveContains(query) || ($0.artist?.localizedCaseInsensitiveContains(query) ?? false) }) { album in
                            Button(album.name) { path.append(.album(album.id)) }
                        }
                    }
                    Section("Downloaded songs") {
                        let songs = downloads.songs(profile: profile).filter { $0.title.localizedCaseInsensitiveContains(query) || ($0.artist?.localizedCaseInsensitiveContains(query) ?? false) }
                        ForEach(Array(songs.enumerated()), id: \.element.id) { index, song in
                            SongRow(song: song, profile: profile, songs: songs, index: index)
                        }
                    }
                }.scrollContentBackground(.hidden)
            } else if mode == .music {
                Loading(key: "\(profile.id)-music-\(query)", load: {
                    try await Subsonic(profile: profile).searchWithGenres(query.trimmingCharacters(in: .whitespaces))
                }) { (results: SearchResults) in
                    List {
                        if !results.artists.isEmpty {
                            Section("Artists") {
                                ForEach(results.artists) { artist in
                                    Button(artist.name) { path.append(.artist(artist.id)) }
                                }
                            }
                        }
                        if !results.albums.isEmpty {
                            Section("Albums") {
                                ForEach(results.albums) { album in
                                    Button(album.name) { path.append(.album(album.id)) }
                                }
                            }
                        }
                        if !results.songs.isEmpty {
                            Section("Songs") {
                                ForEach(Array(results.songs.enumerated()), id: \.element.id) { index, song in
                                    SongRow(song: song, profile: profile, songs: results.songs, index: index)
                                }
                            }
                        }
                        if results.artists.isEmpty && results.albums.isEmpty && results.songs.isEmpty {
                            Text("No matches").foregroundStyle(Theme.muted)
                        }
                    }.scrollContentBackground(.hidden)
                }
            } else {
                Loading(key: "\(profile.id)-books-\(query)-\(page)", load: {
                    try await Subsonic(profile: profile).searchBooks(query, offset: page * 40)
                }) { (books: [Album]) in
                    ScrollView {
                        VStack {
                            albumGrid(Array(books.prefix(40)), profile: profile, path: $path, books: true)
                            HStack {
                                Button("Previous") { page -= 1 }.disabled(page == 0)
                                Spacer()
                                Button("Next") { page += 1 }.disabled(books.count <= 40)
                            }.padding()
                        }.padding()
                    }
                }
            }
            }
        }
        .onChange(of: query) { _, _ in page = 0 }
        .onChange(of: mode) { _, _ in query = ""; searchFocused = false }
        .navigationTitle("Search")
        .background(Theme.background)
    }
}

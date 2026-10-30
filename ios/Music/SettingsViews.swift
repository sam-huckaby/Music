import SwiftUI

struct SetupScreen: View {
    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("M").font(.system(size: 40, design: .serif)).foregroundStyle(Theme.gold)
                    Text("Bring the library home.").font(.system(.title, design: .serif))
                    Text("Connect Music to Navidrome. Add more servers later.")
                        .font(.subheadline).foregroundStyle(Theme.muted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 24).padding(.vertical, 16)
                ProfileForm(profile: Profile(name: "", url: "http://", username: "", password: ""))
            }
            .navigationTitle("Connect a server")
            .background(Theme.background)
        }
    }
}

struct SettingsScreen: View {
    @Environment(Accounts.self) private var accounts
    @Environment(Downloads.self) private var downloads
    @Environment(Playback.self) private var player
    @State private var editing: Profile?
    @State private var showingClear = false

    var body: some View {
        @Bindable var accounts = accounts
        Form {
            Section("This device") {
                Toggle("Reduced artwork quality", isOn: $accounts.reducedArtwork)
                Text("Request smaller images to use less memory.").font(.caption).foregroundStyle(Theme.muted)
            }
            Section("Offline listening") {
                if let active = accounts.active {
                    Text("\(downloads.savedCount(profile: active)) downloaded · \(downloads.bytes(profile: active).formatted(.byteCount(style: .file)))")
                    let failed = downloads.tracks.values.filter { $0.server == downloads.serverIdentifier(active) && $0.state == "failed" }
                    if !failed.isEmpty {
                        Text("\(failed.count) failed downloads").foregroundStyle(.red)
                        ForEach(failed) { item in
                            HStack {
                                Text(item.song.title).lineLimit(1)
                                Spacer()
                                Button("Retry") { downloads.save(item.song, profile: active, album: item.album, fromAlbum: item.fromAlbum) }
                            }
                        }
                    }
                    Button("Clear downloads", role: .destructive) { showingClear = true }
                        .disabled(downloads.tracks.values.allSatisfy { $0.server != downloads.serverIdentifier(active) })
                }
            }
            Section("Music servers") {
                ForEach(accounts.profiles) { profile in
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(profile.name).font(.headline)
                            Spacer()
                            if accounts.active?.id == profile.id { Label("Active", systemImage: "checkmark").font(.caption).foregroundStyle(Theme.gold) }
                        }
                        Text(profile.url).font(.caption).foregroundStyle(Theme.muted).lineLimit(1)
                        HStack {
                            if accounts.active?.id != profile.id {
                                Button("Connect") { accounts.select(profile.id) }
                            }
                            Button("Edit") { editing = profile }
                            if accounts.profiles.count > 1 {
                                Button("Remove", role: .destructive) { accounts.remove(profile.id) }
                            }
                        }.font(.subheadline)
                    }.padding(.vertical, 4)
                }
                Button("Add server", systemImage: "plus") {
                    editing = Profile(name: "", url: "http://", username: "", password: "")
                }
            }
        }
        .navigationTitle("Settings")
        .sheet(item: $editing) { profile in
            NavigationStack {
                ProfileForm(profile: profile) { editing = nil }
                    .navigationTitle(profile.name.isEmpty ? "Add server" : "Edit server")
                    .toolbar { Button("Close") { editing = nil } }
            }.presentationDetents([.large])
        }
        .confirmationDialog("Clear downloads for this server?", isPresented: $showingClear) {
            if let active = accounts.active {
                Button("Clear downloads", role: .destructive) { player.stop(); downloads.clear(profile: active) }
            }
        }
    }
}

struct ProfileForm: View {
    @Environment(Accounts.self) private var accounts
    @State var profile: Profile
    var onSave: (() -> Void)?
    @State private var error: String?
    @State private var checking = false

    var body: some View {
        Form {
            Section("Server") {
                TextField("Name", text: $profile.name)
                TextField("Address", text: $profile.url)
                    .serverAddressInput()
                Text("Use the base server address without /rest.").font(.caption).foregroundStyle(Theme.muted)
            }
            Section("Account") {
                TextField("Username", text: $profile.username).serverUsernameInput()
                SecureField("Password", text: $profile.password)
                Picker("Maximum bitrate", selection: $profile.maxBitRate) {
                    Text("Original quality").tag(nil as Int?)
                    ForEach([320, 192, 128], id: \.self) { rate in Text("\(rate) kbps").tag(rate as Int?) }
                }
            }
            if let error { Text(error).foregroundStyle(.red) }
            Button(checking ? "Testing…" : "Test connection") {
                checking = true
                Task {
                    do { try await Subsonic(profile: profile).ping(); error = "Connected successfully." }
                    catch { self.error = error.localizedDescription }
                    checking = false
                }
            }.disabled(checking || !valid)
            Button("Save server") {
                if accounts.save(profile) { onSave?() }
                else { error = accounts.saveError ?? "Could not save credentials to Keychain." }
            }.disabled(!valid)
        }
        .scrollContentBackground(.hidden).background(Theme.background)
    }

    private var valid: Bool {
        !profile.name.trimmingCharacters(in: .whitespaces).isEmpty &&
        !profile.username.trimmingCharacters(in: .whitespaces).isEmpty &&
        !profile.password.isEmpty &&
        (try? Subsonic(profile: profile).url("ping")) != nil
    }
}

private extension View {
    @ViewBuilder func serverAddressInput() -> some View {
        #if os(iOS)
        textInputAutocapitalization(.never).keyboardType(.URL).autocorrectionDisabled()
        #else
        self
        #endif
    }
    @ViewBuilder func serverUsernameInput() -> some View {
        #if os(iOS)
        textInputAutocapitalization(.never).autocorrectionDisabled()
        #else
        self
        #endif
    }
}

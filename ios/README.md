# Music for iPhone

Native SwiftUI Navidrome client, targeting iOS 17 and later in portrait orientation.

## Build

Open `Music.xcodeproj` in Xcode 16 or later, choose an iPhone simulator or device, set your development team in Signing & Capabilities for physical devices, then run the Music scheme. There are no third-party packages. The project deliberately permits HTTP server connections for trusted local servers; prefer HTTPS for remote servers.

## Features

- Multiple server profiles and connection testing; passwords in the iOS Keychain
- Music and audiobook shelves, artists/authors, albums/books, genres, search and detail screens; audiobook-only authors stay in Audiobooks
- Music queue, shuffle, repeat, seeking, scrobbling and lock-screen playback controls; clearing the queue keeps the current song playing
- Audiobook chapter playback, speed and server-synchronized progress
- Background song and album downloads, offline albums and artwork
- Album-cover or muted video visualization

Test with a Navidrome server that implements the audiobook API used by the existing web and Android apps. With Xcode selected, check the simulator build using:

```sh
xcodebuild -project Music.xcodeproj -scheme Music -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=YES CODE_SIGN_IDENTITY=- CODE_SIGN_STYLE=Manual build
```

Keep simulator signing enabled: the app uses Keychain for server credentials, and an unsigned simulator build cannot save them. If Command Line Tools are selected instead of Xcode, prefix the build command with `DEVELOPER_DIR="$HOME/Applications/Xcode-26.3.0.app/Contents/Developer"` (or the location of your Xcode installation). Install an iOS Simulator runtime in Xcode > Settings > Components if no simulator destinations are available.

After configuring a server in the simulator, run the connected-library UI test with:

```sh
xcodebuild -project Music.xcodeproj -scheme Music -destination 'platform=iOS Simulator,name=Music iPhone 13' -parallel-testing-enabled NO CODE_SIGNING_ALLOWED=YES CODE_SIGN_IDENTITY=- CODE_SIGN_STYLE=Manual test
```

Disabling parallel testing keeps the configured server profile on the selected simulator.

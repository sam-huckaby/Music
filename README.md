# Music

A touch-friendly Navidrome web client built with Vite, React, TypeScript, and Bun.

The native Android and iOS apps are in `android/` and `ios/`. An installable iPhone-style PWA with its own build and deployment instructions is in [`pwa/`](pwa/README.md).

## Run locally

```sh
bun install
bun run dev --host 0.0.0.0
```

Open the printed LAN address from another device. When using a same-network HTTP
Navidrome server, load Music over HTTP as well; browsers block HTTP media and API
requests from an HTTPS page.

Navidrome must allow browser requests from the address hosting Music. Server
profiles and their credentials are stored in the browser's local storage, so use
this prototype only on a trusted device and network.

## Checks

```sh
bun run lint
bun run test
bun run build
```

## Included

- Multiple saved Navidrome server profiles with connection testing
- Recently played, genre, and newest album rows
- Artist and paginated album libraries
- Alphabetical genre library with paginated album and song views
- Search across artists, albums, and songs, including matches from genre names
- Album, artist, and genre detail views
- In-memory playback queue, scrobbling, seeking, and skip controls
- Persistent mini-player and full-screen Now Playing view
- Full-viewport Now Playing visualization with persisted album-cover and muted video modes
- Compact landscape styling for a 960x480 Android display

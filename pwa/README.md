# Music PWA

Installable, portrait-first Music client built from the existing React/Subsonic library. Its music and audiobook screens, queues, search, server profiles, and visualization share code with the web app. Music downloads and the audio session are PWA-specific.

## Build and handoff

From `Music/`:

```sh
bun install
bun run pwa:build
```

In the Navidrome checkout (`~/development/navidrome`), run `make pwa` to validate
and mirror this build into `ui/pwa/`, deleting stale bundles. Use
`make pwa PWA_SOURCE=/absolute/path/to/dist` for another source. Then rebuild
Navidrome with `make build` in the appropriate server build environment and deploy
through the existing service procedure. Copying files or pulling Git changes does
not update the running binary. See Navidrome's `PWA_DEPLOYMENT.md` for the full
handoff and verification procedure.

Serve the built files under `/pwa/` on the same trusted HTTPS origin as Navidrome's
`/rest/` endpoints, for example `https://music.example/pwa/` and
`https://music.example/rest/ping.view`. The home-server arrangement terminates HTTPS
at nginx and proxies to Navidrome over loopback HTTP. Navidrome's built-in TLS is
an alternative, not an additional requirement. Same-origin serving needs no extra
CORS configuration.

The server should:

- Serve `/pwa/` and `/pwa/index.html` as HTML, and serve files in `/pwa/assets/`, `/pwa/icons/`, `/pwa/fonts/`, `/pwa/manifest.webmanifest`, and `/pwa/sw.js` with their actual MIME types.
- Return `/pwa/index.html` for **browser navigations** to PWA paths such as `/pwa/albums/123` or `/pwa/audiobooks/123`; never replace missing asset, download, or `/rest/` responses with HTML.
- Keep `/pwa/sw.js` and the HTML revalidatable, and allow long caching for fingerprinted `/pwa/assets/` files. The current `make pwa` mirror removes old hashes; open clients may need to reload after deployment. Retaining old bundles for uninterrupted old-client sessions would require a different rollout policy.
- Preserve Navidrome's `/rest/stream.view` requests, including authentication query parameters, `Range` requests, `206 Partial Content`, `Content-Range`, and playable audio MIME types. Artwork and audiobook progress endpoints must also remain available.
- Present a certificate trusted by the phone. The installed PWA needs HTTPS; an HTTPS app cannot access an HTTP-only Navidrome server.

The server address on the first-run setup screen defaults to the PWA's HTTPS origin. Browser-stored server profiles do not migrate from the native iOS app. Like the existing web app, the PWA keeps credentials in browser local storage on the device; use a trusted device and HTTPS.

## Install on iPhone

Visit `https://YOUR-HOST/pwa/` in Safari, use **Share → Add to Home Screen**, then launch Music from its new icon and connect the server. Saved music is local to that PWA installation. To test locally on this Mac, `bun run pwa:preview --host 127.0.0.1` serves the production build at `http://127.0.0.1:4173/pwa/`; iPhone testing requires the HTTPS deployment.

## Playback and offline

Music uses a single `HTMLAudioElement` kept alive as you browse. Audiobooks have a second persistent player; starting either one stops the other. Where supported, Media Session exposes metadata, artwork, play/pause, seeking, and next/previous on the lock screen. The service worker caches the app shell and downloaded music and serves saved MP3s with byte-range responses for seeking. Downloads can be saved/removed by song or album; Settings shows failures and lets you retry or clear them. Use **Library → Downloaded music only** to browse without a connection.

Music also keeps a temporary audio buffer for the current song, the next queued
song, and one previous song. Unbuffered selections stream immediately while full
MP3 copies load in the background; fully buffered selections play from local Blob
URLs. Going Back preloads the earlier neighbor, and rapid skips still stream
without waiting. Queue changes cancel obsolete fetches and revoke obsolete Blob
URLs; clearing playback, switching servers, or closing the player releases the
buffer. This does not add permanent downloads or retain the full queue's audio.

The first streaming song is not switched to its completed background copy
mid-playback, avoiding a disruptive reload. Signal loss can therefore still affect
that live stream until the browser has buffered enough; subsequent fully buffered
songs do not need the network. Fetches retry briefly and retry again on the
browser's online event. Temporary buffering is not a substitute for downloading
music for long outages, and iOS may suspend background preloading.

Artist names on album cards, album details, and Now Playing link to the artist
page. In song lists, the entire tile (including artist and duration) starts the
song, while the right-side options menu stays independent. The mini-player opens
Now Playing when its track information is tapped. Saved tracks retain their artist IDs for offline artist browsing;
when the server supplies only a name, the PWA resolves an exact artist match
before opening a page.

The PWA also saves each server's playlist names and ordered song lists in IndexedDB while connected. In **Downloaded music only** mode, or when playlist requests fail, cached playlists remain available read-only. Playing one skips songs that are not downloaded while preserving the order and duplicate occurrences of saved songs. Reconnect to create, edit, delete, or add to playlists; caching a playlist does not download its audio.

Lock-screen playback is **best effort** on iOS: the browser controls whether a Home Screen web app keeps playing or runs the next-track handler after locking or suspending the page. A service worker cannot run the audio player or finish downloads in the background, so keep the PWA open while saving albums. Verify uninterrupted playback, automatic transitions, audiobook progress, and remote controls on the actual phone. Browser storage can also be evicted by iOS when space is low; keep essential media backed up on the Navidrome server.

## Checks

```sh
bun run lint
bun run test
bun run build
bun run pwa:build
```

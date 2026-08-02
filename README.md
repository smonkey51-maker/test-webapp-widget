# Music Shelf

An Android home-screen widget that browses your saved Spotify albums, built with
[Glance](https://developer.android.com/develop/ui/compose/glance). Supports 2×2 and 3×2.

- **2×2** — one cover, with the album title, artist, position counter and `‹ ›` controls
  in a caption strip along the bottom.
- **3×2** — the current cover flanked by its neighbours. Tapping a neighbouring cover
  steps to it, so the browse target is the thing you are moving to.

Tapping the current cover hands off to the Spotify app, or the web player if Spotify
isn't installed.

## Setup

1. Create an app in the [Spotify developer dashboard](https://developer.spotify.com/dashboard).
2. Add `musicshelf://auth` as a redirect URI.
3. Copy `local.properties.sample` to `local.properties` and set your client id:

   ```properties
   SPOTIFY_CLIENT_ID=your_client_id_here
   ```

4. `./gradlew installDebug`, open the app, tap **Connect Spotify**, then add the widget.

There is no client secret. The app uses the authorization-code flow with **PKCE**, which
is the correct flow for a public client — nothing secret ships in the APK. The client id
still lives in `local.properties` because it's per-developer configuration, not because
it's sensitive.

## Architecture

```
MainActivity ──connect──► SpotifyAuth (PKCE) ──redirect──► AuthRedirectActivity
                                                                  │
                                                            TokenStore
                                                        (EncryptedSharedPreferences)
                                                                  │
CatalogSyncWorker ──► SpotifyApi ──► CatalogRepository ──► CatalogStore (catalog.json)
   (WorkManager,                            │              ArtworkCache (disk, scaled)
    every 6h)                               │
                                            ▼
                              MusicShelfWidget.updateAll()
                                            │
MusicShelfWidget (Glance) ◄─── reads local state only ───┘
   │
   └─ BrowseAction ──► WidgetState (cursor, per GlanceId) ──► update(glanceId)
```

### Why sync is a worker, not part of the widget

`provideGlance` runs on a tight budget in response to the launcher. A network round trip
there means a widget that is blank for seconds. So `CatalogSyncWorker` refreshes into
local storage and the widget only ever reads what's already on disk.

`updatePeriodMillis` is `0` in the provider XML on purpose: the platform's own update
alarm is capped at 30 minutes and fires unreliably. WorkManager drives refreshes instead,
started when the first widget is placed and cancelled when the last one is removed.

### The bitmap budget

A widget's layout crosses a Binder transaction to the launcher process, against a hard
~1 MB limit. Bitmaps are the only thing in the tree big enough to matter, so `ArtworkCache`
spends that budget deliberately:

| Layout | Covers | Size | Config | Total |
|---|---|---|---|---|
| 2×2 | 1 | 320px | RGB_565 | 205 KB |
| 3×2 | 3 | 176px | RGB_565 | 186 KB |

Album art has no alpha, so `RGB_565` costs nothing visually and halves every figure
against `ARGB_8888`. Decoding is two-pass via `inJustDecodeBounds`, so Spotify's 640px
originals are never fully allocated. Only three covers are ever loaded — current,
previous, next.

### Per-instance cursor

The browse position lives in Glance's per-`GlanceId` state, so two Music Shelf widgets on
the same home screen sit on different albums independently.

## What this is not

This started as a port of the interaction ideas in
[MengTo/complete-shelf](https://github.com/MengTo/complete-shelf) — a Three.js shelf with
spring-driven page turns and drag-to-browse. **Almost none of that survives the move to a
widget**, and it's worth being explicit about why:

- Glance compiles to `RemoteViews`, rendered by the launcher. There is no canvas, no
  animation loop, and no continuous gesture stream.
- So there is no swipe, no spring settle, no velocity-based release. Browsing is discrete
  taps that persist a cursor and trigger a recomposition.
- Procedural cover artwork is also gone: with real Spotify artwork there's nothing to
  generate. The placeholder for a missing cover is a plain initial, not a generated one.

What did carry over is the smaller lesson: keep expensive work off the render path, and
know your budget before you spend it.

## Status

⚠️ **This code has not been compiled.** The environment it was written in has no Android
SDK and blocks `dl.google.com`, so neither the SDK nor the AndroidX/AGP artifacts could be
fetched — `./gradlew :app:compileDebugKotlin` fails at plugin resolution before reaching
any source file. Expect to fix compile errors on first build, and treat the dependency
versions in `gradle/libs.versions.toml` as a starting point to bump.

Nothing has been run against a real Spotify account either, so the auth flow and sync path
are unverified end to end.

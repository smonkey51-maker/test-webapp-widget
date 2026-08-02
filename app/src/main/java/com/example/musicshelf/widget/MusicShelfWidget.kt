package com.example.musicshelf.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.musicshelf.MusicShelfApp
import com.example.musicshelf.data.Album
import com.example.musicshelf.data.ArtworkCache
import com.example.musicshelf.ui.AlbumActivity
import com.example.musicshelf.ui.MainActivity

/**
 * The home-screen catalog.
 *
 * A note on what a widget can and cannot be: this composes to `RemoteViews` rendered by
 * the launcher process, so there is no canvas, no animation loop, and no continuous
 * gesture stream. Browsing is therefore discrete taps that persist a cursor and trigger
 * a recomposition — the swipe-and-settle interaction of a real in-app shelf has no
 * equivalent here, and pretending otherwise produces a widget that feels broken.
 *
 * Everything rendered comes from local state. See [com.example.musicshelf.work.CatalogSyncWorker]
 * for why no network work happens in this class.
 */
class MusicShelfWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    /**
     * Two breakpoints, matching the two supported cells. Responsive means Glance builds
     * a layout for each and the launcher picks without a round trip back to this process.
     */
    override val sizeMode = SizeMode.Responsive(setOf(SIZE_2X2, SIZE_3X2))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as MusicShelfApp
        val catalog = app.repository.catalog()
        val connected = app.repository.isConnected()

        val cursor = WidgetState.readCursor(context, id).coerceIn(
            0,
            (catalog.albums.size - 1).coerceAtLeast(0)
        )

        // Bitmaps are loaded here, outside composition: provideGlance is the suspending
        // half, and decoding in a composable would block the render pass.
        val artwork = if (catalog.isEmpty) {
            emptyMap()
        } else {
            loadArtworkWindow(app.artworkCache, catalog.albums, cursor)
        }

        provideContent {
            WidgetSurface {
                when {
                    !connected -> MessageState(
                        headline = "Connect Spotify",
                        detail = "Tap to sign in"
                    )

                    catalog.isEmpty -> MessageState(
                        headline = "No albums yet",
                        detail = "Tap to sync your library"
                    )

                    LocalSize.current.width >= SIZE_3X2.width -> ShelfLayout(
                        albums = catalog.albums,
                        cursor = cursor,
                        artwork = artwork
                    )

                    else -> SingleLayout(
                        album = catalog.albums[cursor],
                        artwork = artwork[catalog.albums[cursor].id],
                        position = cursor + 1,
                        total = catalog.albums.size
                    )
                }
            }
        }
    }

    /**
     * Loads only the covers that can be on screen: current, previous, next.
     *
     * The whole catalog would be hundreds of bitmaps and blow both the memory budget and
     * the Binder transaction limit — see [ArtworkCache] for the arithmetic.
     */
    private suspend fun loadArtworkWindow(
        cache: ArtworkCache,
        albums: List<Album>,
        cursor: Int
    ): Map<String, Bitmap> {
        val indices = listOf(cursor - 1, cursor, cursor + 1)
            .filter { it in albums.indices }

        return indices.mapNotNull { index ->
            val album = albums[index]
            val size = if (index == cursor) ArtworkCache.Size.LARGE else ArtworkCache.Size.SMALL
            cache.load(album.id, size)?.let { album.id to it }
        }.toMap()
    }

    companion object {
        val SIZE_2X2 = DpSize(140.dp, 140.dp)
        val SIZE_3X2 = DpSize(220.dp, 140.dp)

        suspend fun updateAll(context: Context) {
            MusicShelfWidget().updateAll(context)
        }
    }
}

// --- Layouts ---

@Composable
private fun WidgetSurface(content: @Composable () -> Unit) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(SURFACE))
            .cornerRadius(20.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** 2x2: one cover, with the browse controls sharing the caption strip. */
@Composable
private fun SingleLayout(
    album: Album,
    artwork: Bitmap?,
    position: Int,
    total: Int
) {
    Box(modifier = GlanceModifier.fillMaxSize()) {
        CoverImage(
            album = album,
            bitmap = artwork,
            modifier = GlanceModifier.fillMaxSize().clickable(openAlbumAction(album))
        )

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = album.name,
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(INK),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            Text(
                text = album.artist,
                maxLines = 1,
                style = TextStyle(color = ColorProvider(INK_SOFT), fontSize = 11.sp)
            )

            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StepButton(glyph = "‹", forward = false, enabled = position > 1)
                Text(
                    text = "$position/$total",
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = ColorProvider(INK_SOFT),
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center
                    )
                )
                StepButton(glyph = "›", forward = true, enabled = position < total)
            }
        }
    }
}

/**
 * 3x2: the current cover flanked by its neighbours.
 *
 * The neighbouring covers are the browse controls — tapping one steps to it. This is the
 * closest a RemoteViews widget gets to browsing a shelf, and it beats arrow buttons
 * because the target of the tap is the thing you are moving to.
 */
@Composable
private fun ShelfLayout(
    albums: List<Album>,
    cursor: Int,
    artwork: Map<String, Bitmap>
) {
    val previous = albums.getOrNull(cursor - 1)
    val current = albums[cursor]
    val next = albums.getOrNull(cursor + 1)

    Column(
        modifier = GlanceModifier.fillMaxSize().padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NeighbourCover(album = previous, bitmap = previous?.let { artwork[it.id] }, forward = false)

            CoverImage(
                album = current,
                bitmap = artwork[current.id],
                modifier = GlanceModifier
                    .size(84.dp)
                    .padding(horizontal = 6.dp)
                    .clickable(openAlbumAction(current))
            )

            NeighbourCover(album = next, bitmap = next?.let { artwork[it.id] }, forward = true)
        }

        Text(
            text = current.name,
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(INK),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
        )
        Text(
            text = current.artist,
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(INK_SOFT),
                fontSize = 10.sp,
                textAlign = TextAlign.Center
            )
        )
    }
}

@Composable
private fun NeighbourCover(album: Album?, bitmap: Bitmap?, forward: Boolean) {
    if (album == null) {
        // Keep the slot so the current cover stays centred at the ends of the catalog.
        Box(modifier = GlanceModifier.size(56.dp)) {}
        return
    }

    CoverImage(
        album = album,
        bitmap = bitmap,
        dimmed = true,
        modifier = GlanceModifier
            .size(56.dp)
            .clickable(actionRunCallback<BrowseAction>(BrowseAction.parameters(forward)))
    )
}

@Composable
private fun CoverImage(
    album: Album,
    bitmap: Bitmap?,
    modifier: GlanceModifier = GlanceModifier,
    dimmed: Boolean = false
) {
    val shaped = modifier.cornerRadius(if (dimmed) 6.dp else 12.dp)

    if (bitmap == null) {
        // Artwork missing or not yet cached: fall back to a readable placeholder rather
        // than an empty box, since a widget has no loading state worth showing.
        Box(
            modifier = shaped.background(ColorProvider(if (dimmed) SURFACE_MUTED else SURFACE_RAISED)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = album.name.take(1).uppercase(),
                style = TextStyle(color = ColorProvider(INK_SOFT), fontSize = 18.sp)
            )
        }
        return
    }

    Image(
        provider = ImageProvider(bitmap),
        contentDescription = "${album.name} by ${album.artist}",
        contentScale = ContentScale.Crop,
        modifier = shaped
    )
}

@Composable
private fun StepButton(glyph: String, forward: Boolean, enabled: Boolean) {
    val modifier = if (enabled) {
        GlanceModifier.clickable(actionRunCallback<BrowseAction>(BrowseAction.parameters(forward)))
    } else {
        GlanceModifier
    }

    Text(
        text = glyph,
        modifier = modifier.padding(horizontal = 6.dp),
        style = TextStyle(
            color = ColorProvider(if (enabled) INK else INK_DISABLED),
            fontSize = 16.sp
        )
    )
}

@Composable
private fun MessageState(headline: String, detail: String) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(12.dp)
            .clickable(actionStartMainActivity()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = headline,
            style = TextStyle(
                color = ColorProvider(INK),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
        )
        Text(
            text = detail,
            style = TextStyle(
                color = ColorProvider(INK_SOFT),
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
        )
    }
}

// --- Actions ---

@Composable
private fun openAlbumAction(album: Album) =
    actionStartActivity(
        Intent(LocalContext.current, AlbumActivity::class.java)
            .putExtra(AlbumActivity.EXTRA_ALBUM_ID, album.id)
            .putExtra(AlbumActivity.EXTRA_ALBUM_URI, album.uri)
            // A distinct data URI per album keeps PendingIntents from being collapsed
            // into one another — otherwise every cover opens whichever album was placed first.
            .setData(Uri.parse("musicshelf://album/${album.id}"))
    )

@Composable
private fun actionStartMainActivity() =
    actionStartActivity(
        Intent(LocalContext.current, MainActivity::class.java)
    )

// --- Palette ---

private val SURFACE = Color(0xFF14161C)
private val SURFACE_RAISED = Color(0xFF232733)
private val SURFACE_MUTED = Color(0xFF1B1E27)
private val INK = Color(0xFFF2EDE4)
private val INK_SOFT = Color(0xFFA8A29A)
private val INK_DISABLED = Color(0xFF4A4E58)

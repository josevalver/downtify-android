package com.henriquesebastiao.downtify.feature.artist

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.ArtistDiscover
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.network.CatalogJson
import com.henriquesebastiao.downtify.core.network.NetworkJson
import com.henriquesebastiao.downtify.ui.common.PreviewData
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Renders the artist page with payloads captured verbatim from a live
 * Downtify 3.15.0 server (`GET /api/artists/search`, `GET /api/url/resolve`
 * and `GET /api/artists/top_songs/url` for Daft Punk). Guards the whole
 * discover section — parsing, mapping and composition — against real-world
 * response shapes, not the one-album sample the other tests use.
 */
@RunWith(AndroidJUnit4::class)
class ArtistScreenRealDataTest {
    @get:Rule
    val compose = createComposeRule()

    private val artist = PreviewData.artists.first()

    private fun resource(name: String): String =
        requireNotNull(javaClass.classLoader?.getResourceAsStream("realdata/$name"))
            .bufferedReader().readText()

    private fun realDiscover(): ArtistDiscover {
        val search = CatalogJson.artists(
            NetworkJson.parseToJsonElement(resource("real-artist-search.json")).jsonArray,
        )
        val chosen = search.first()
        val resolved = CatalogJson.resolved(
            chosen.url,
            NetworkJson.parseToJsonElement(resource("real-artist-resolve.json")).jsonObject,
        )
        val top = CatalogJson.topSongs(
            NetworkJson.parseToJsonElement(resource("real-artist-topsongs.json")).jsonObject,
        )
        return ArtistDiscover(
            remoteName = chosen.name,
            coverUrl = chosen.coverUrl.takeIf { it.isNotBlank() },
            songs = top.distinctBy(RemoteSong::id),
            albums = resolved.albums,
        )
    }

    private fun show(discover: ArtistDiscover) {
        val rows = discover.songs.map { DiscoverSongRow(it, job = null, isPlaying = false, isResolving = false) }
        compose.setContent {
            DowntifyTheme {
                ArtistScreen(
                    state = ArtistUiState(
                        loading = false,
                        artist = artist.copy(albums = emptyList(), tracks = emptyList()),
                        songs = emptyList(),
                        topSongs = emptyList(),
                        discover = ArtistDiscoverState.Ready(discover, rows, emptyMap()),
                    ),
                    onBack = {},
                    onAlbum = {},
                    onOpenLink = {},
                    onSimilar = { _, _ -> },
                    onPlayVisible = {},
                    onPlayOrPause = {},
                    onShuffle = {},
                    onQueryChange = {},
                    onToggleShowAll = {},
                    onToggleLove = {},
                    discoverActions = ArtistViewModel.DiscoverActions(),
                    onDownloadAll = {},
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun rendersRealServerData() {
        show(realDiscover())
        compose.onNodeWithText("More from").assertExists()
        compose.onNodeWithText("Instant Crush", substring = true).assertExists()
    }

    @Test
    @Config(qualifiers = "pt-rBR-w360dp-h800dp")
    fun rendersRealServerDataInPortuguese() {
        show(realDiscover())
        compose.onNodeWithText("Mais de").assertExists()
        compose.onNodeWithText("Instant Crush", substring = true).assertExists()
    }
}

package io.github.felipepf.semifusa.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Crisp 16x16 pixel-grid retro/terminal icons for player transport and bottom navigation.
 * Zero external assets, razor-sharp at any DPI, matching Semifusa's pixel-art identity.
 */
object TerminalIcons {

    private fun PathBuilder.px(x: Int, y: Int, w: Int = 1, h: Int = 1) {
        val fx = x.toFloat()
        val fy = y.toFloat()
        moveTo(fx, fy)
        lineTo(fx + w, fy)
        lineTo(fx + w, fy + h)
        lineTo(fx, fy + h)
        close()
    }

    private fun buildPixelIcon(name: String, draw: PathBuilder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 16f,
            viewportHeight = 16f,
        ).apply {
            path(fill = SolidColor(Color.White)) {
                draw()
            }
        }.build()
    }

    /** Retro stepped ▶ play arrow */
    val Play: ImageVector by lazy {
        buildPixelIcon("TerminalPlay") {
            px(4, 2, 2, 12)
            px(6, 3, 2, 10)
            px(8, 4, 2, 8)
            px(10, 6, 2, 4)
            px(12, 7, 1, 2)
        }
    }

    /** Retro blocky ❚❚ pause bars */
    val Pause: ImageVector by lazy {
        buildPixelIcon("TerminalPause") {
            px(3, 2, 4, 12)
            px(9, 2, 4, 12)
        }
    }

    /** Retro |◀ skip previous */
    val SkipPrevious: ImageVector by lazy {
        buildPixelIcon("TerminalSkipPrevious") {
            // Vertical stop bar
            px(2, 3, 2, 10)
            // Stepped left-pointing triangle
            px(6, 7, 1, 2)
            px(7, 6, 2, 4)
            px(9, 4, 2, 8)
            px(11, 3, 3, 10)
        }
    }

    /** Retro ▶| skip next */
    val SkipNext: ImageVector by lazy {
        buildPixelIcon("TerminalSkipNext") {
            // Stepped right-pointing triangle
            px(2, 3, 3, 10)
            px(5, 4, 2, 8)
            px(7, 6, 2, 4)
            px(9, 7, 1, 2)
            // Vertical stop bar
            px(12, 3, 2, 10)
        }
    }

    /** Retro pixel house (Home) */
    val Home: ImageVector by lazy {
        buildPixelIcon("TerminalHome") {
            // Stepped roof
            px(7, 2, 2, 1)
            px(5, 3, 6, 1)
            px(4, 4, 8, 1)
            px(3, 5, 10, 1)
            px(2, 6, 12, 2)
            // Walls with open center door
            px(3, 8, 10, 2)
            px(3, 10, 3, 4)
            px(10, 10, 3, 4)
        }
    }

    /** Retro pixel album shelf (Library) */
    val Library: ImageVector by lazy {
        buildPixelIcon("TerminalLibrary") {
            // Three upright record spines + leaning spine
            px(2, 3, 2, 9)
            px(5, 2, 2, 10)
            px(8, 4, 2, 8)
            px(11, 3, 2, 4)
            px(12, 7, 2, 5)
            // Shelf base
            px(1, 13, 14, 2)
        }
    }

    /** Retro pixel beamed note / semifusa (Player) */
    val Player: ImageVector by lazy {
        buildPixelIcon("TerminalPlayer") {
            // Top double retro flag
            px(7, 2, 6, 2)
            px(7, 5, 5, 2)
            // Vertical stem
            px(7, 2, 2, 10)
            // Pixel notehead
            px(4, 10, 5, 4)
            px(3, 11, 1, 2)
        }
    }

    /** Retro terminal list + mini play arrow (Queue) */
    val Queue: ImageVector by lazy {
        buildPixelIcon("TerminalQueue") {
            // Top 2 full track lines
            px(2, 3, 12, 2)
            px(2, 7, 12, 2)
            // Shorter bottom line
            px(2, 11, 6, 2)
            // Mini pixel play arrow on bottom right
            px(10, 10, 2, 4)
            px(12, 11, 2, 2)
        }
    }

    /** Retro 3 vertical pixel squares (More / Menu) */
    val MoreVert: ImageVector by lazy {
        buildPixelIcon("TerminalMoreVert") {
            px(7, 2, 2, 2)
            px(7, 7, 2, 2)
            px(7, 12, 2, 2)
        }
    }

    /** Retro pixel hourglass (Sleep Timer active) */
    val Hourglass: ImageVector by lazy {
        buildPixelIcon("TerminalHourglass") {
            px(3, 2, 10, 2)
            px(4, 4, 8, 1)
            px(5, 5, 6, 1)
            px(6, 6, 4, 1)
            px(7, 7, 2, 2)
            px(6, 9, 4, 1)
            px(5, 10, 6, 1)
            px(4, 11, 8, 1)
            px(3, 12, 10, 2)
        }
    }

    /** Retro pixel ↑ arrow (Sort ascending) */
    val ArrowUp: ImageVector by lazy {
        buildPixelIcon("TerminalArrowUp") {
            px(7, 2, 2, 12)
            px(5, 4, 2, 2)
            px(9, 4, 2, 2)
            px(3, 6, 2, 2)
            px(11, 6, 2, 2)
        }
    }

    /** Retro pixel ↓ arrow (Sort descending) */
    val ArrowDown: ImageVector by lazy {
        buildPixelIcon("TerminalArrowDown") {
            px(7, 2, 2, 12)
            px(5, 10, 2, 2)
            px(9, 10, 2, 2)
            px(3, 8, 2, 2)
            px(11, 8, 2, 2)
        }
    }

    /** Retro pixel list (Grouped list view) */
    val ViewList: ImageVector by lazy {
        buildPixelIcon("TerminalViewList") {
            px(2, 3, 2, 2); px(6, 3, 8, 2)
            px(2, 7, 2, 2); px(6, 7, 8, 2)
            px(2, 11, 2, 2); px(6, 11, 8, 2)
        }
    }

    /** Retro 2x2 pixel grid (Album grid view) */
    val GridView: ImageVector by lazy {
        buildPixelIcon("TerminalGridView") {
            px(2, 2, 5, 5)
            px(9, 2, 5, 5)
            px(2, 9, 5, 5)
            px(9, 9, 5, 5)
        }
    }

    /** Retro pixel folder (Folder view) */
    val Folder: ImageVector by lazy {
        buildPixelIcon("TerminalFolder") {
            px(2, 3, 5, 2)
            px(2, 5, 12, 8)
            px(1, 6, 1, 6)
            px(14, 6, 1, 6)
        }
    }

    /** Retro pixel vinyl disc (Album sort tab) */
    val Album: ImageVector by lazy {
        buildPixelIcon("TerminalAlbum") {
            px(5, 2, 6, 2)
            px(3, 3, 2, 2); px(11, 3, 2, 2)
            px(2, 5, 2, 6); px(12, 5, 2, 6)
            px(3, 11, 2, 2); px(11, 11, 2, 2)
            px(5, 12, 6, 2)
            // Inner vinyl body leaving 2x2 center spindle hole at (7,7)
            px(4, 5, 8, 2)
            px(4, 7, 3, 2); px(9, 7, 3, 2)
            px(4, 9, 8, 2)
        }
    }

    /** Retro pixel artist silhouette (Artist sort / grid) */
    val Artists: ImageVector by lazy {
        buildPixelIcon("TerminalArtists") {
            // Head
            px(6, 2, 4, 4)
            // Shoulders / torso
            px(4, 8, 8, 2)
            px(3, 10, 10, 4)
        }
    }

    /** Retro pixel magnifying glass (Search) */
    val Search: ImageVector by lazy {
        buildPixelIcon("TerminalSearch") {
            px(4, 2, 5, 2)
            px(2, 4, 2, 5)
            px(9, 4, 2, 5)
            px(4, 9, 5, 2)
            // Diagonal handle
            px(10, 10, 2, 2)
            px(12, 12, 2, 2)
        }
    }

    /** Retro pixel Cast TV + Wi-Fi arcs */
    val Cast: ImageVector by lazy {
        buildPixelIcon("TerminalCast") {
            // Outer TV frame (top, right, left-top, bottom-right)
            px(1, 2, 14, 2)
            px(13, 4, 2, 9)
            px(1, 4, 2, 2)
            px(9, 11, 6, 2)
            // Bottom-left pixel Wi-Fi arcs
            px(1, 11, 2, 2)
            px(1, 8, 4, 2); px(3, 10, 2, 3)
            px(1, 6, 6, 1); px(6, 7, 1, 6)
        }
    }

    /** Retro pixel Cast Connected (filled screen + Wi-Fi arcs) */
    val CastConnected: ImageVector by lazy {
        buildPixelIcon("TerminalCastConnected") {
            // Outer TV frame
            px(1, 2, 14, 2)
            px(13, 4, 2, 9)
            px(1, 4, 2, 2)
            px(9, 11, 6, 2)
            // Filled inner screen indicator
            px(5, 5, 7, 5)
            // Bottom-left pixel Wi-Fi arcs
            px(1, 11, 2, 2)
            px(1, 8, 4, 2); px(3, 10, 2, 3)
        }
    }

    /** Retro pixel X (Close) */
    val Close: ImageVector by lazy {
        buildPixelIcon("TerminalClose") {
            px(3, 3, 2, 2); px(11, 3, 2, 2)
            px(5, 5, 2, 2); px(9, 5, 2, 2)
            px(7, 7, 2, 2)
            px(5, 9, 2, 2); px(9, 9, 2, 2)
            px(3, 11, 2, 2); px(11, 11, 2, 2)
        }
    }

    /** Retro pixel checkmark ✓ */
    val Check: ImageVector by lazy {
        buildPixelIcon("TerminalCheck") {
            px(2, 8, 2, 2)
            px(4, 10, 2, 2)
            px(6, 11, 2, 2)
            px(8, 9, 2, 2)
            px(10, 7, 2, 2)
            px(12, 5, 2, 2)
        }
    }

    /** Retro pixel shuffle arrows (Aleatório) */
    val Shuffle: ImageVector by lazy {
        buildPixelIcon("TerminalShuffle") {
            // Top-left to bottom-right diagonal
            px(1, 3, 3, 2)
            px(4, 5, 2, 2)
            px(6, 7, 3, 2)
            px(9, 9, 2, 2)
            px(11, 11, 4, 2)
            // Bottom-right arrowhead
            px(12, 9, 2, 2)
            px(12, 13, 2, 2)
            // Bottom-left to top-right diagonal
            px(1, 11, 3, 2)
            px(4, 9, 2, 2)
            px(9, 5, 2, 2)
            px(11, 3, 4, 2)
            // Top-right arrowhead
            px(12, 1, 2, 2)
            px(12, 5, 2, 2)
        }
    }

    /** Retro pixel 4-point sparkle (Surpresa) */
    val Sparkle: ImageVector by lazy {
        buildPixelIcon("TerminalSparkle") {
            // Main 4-point pixel star centered at (7, 8)
            px(6, 2, 2, 12)
            px(1, 7, 12, 2)
            px(5, 5, 4, 6)
            px(4, 6, 6, 4)
            // Secondary mini sparkle top-right
            px(12, 2, 2, 4)
            px(11, 3, 4, 2)
        }
    }

    /** Retro pixel crescent moon (Sleep Timer idle) */
    val Snooze: ImageVector by lazy {
        buildPixelIcon("TerminalSnooze") {
            px(6, 2, 4, 2)
            px(4, 4, 3, 2)
            px(3, 6, 3, 4)
            px(4, 10, 4, 2)
            px(6, 12, 6, 2)
            px(11, 10, 2, 2)
            // Tiny pixel star inside crescent
            px(11, 4, 2, 2)
        }
    }

    /** Retro pixel 8-tooth gear (Settings) */
    val Settings: ImageVector by lazy {
        buildPixelIcon("TerminalSettings") {
            // Cardinal teeth
            px(7, 1, 2, 2)
            px(7, 13, 2, 2)
            px(1, 7, 2, 2)
            px(13, 7, 2, 2)
            // Diagonal teeth
            px(3, 3, 2, 2)
            px(11, 3, 2, 2)
            px(3, 11, 2, 2)
            px(11, 11, 2, 2)
            // Gear ring leaving 4x4 center hole at (6,6)
            px(5, 3, 6, 3)
            px(5, 10, 6, 3)
            px(3, 5, 3, 6)
            px(10, 5, 3, 6)
        }
    }

    /** Retro pixel lyrics document / lines (Letra) */
    val Lyrics: ImageVector by lazy {
        buildPixelIcon("TerminalLyrics") {
            // Outer speech/lyrics box
            px(2, 2, 12, 2)
            px(2, 4, 2, 7)
            px(12, 4, 2, 7)
            px(2, 11, 4, 2)
            px(8, 11, 6, 2)
            px(4, 13, 2, 2)
            // Lyric text lines inside
            px(5, 5, 6, 2)
            px(5, 8, 4, 2)
        }
    }

    /** Retro pixel 5-bar graphic equalizer (Lab de Áudio / Áudio) */
    val AudioLab: ImageVector by lazy {
        buildPixelIcon("TerminalAudioLab") {
            px(1, 7, 2, 6)
            px(4, 4, 2, 9)
            px(7, 2, 2, 11)
            px(10, 5, 2, 8)
            px(13, 8, 2, 5)
        }
    }

    /** Retro pixel palette (Aparência) */
    val Palette: ImageVector by lazy {
        buildPixelIcon("TerminalPalette") {
            // Rounded pixel palette contour with paint swatches cut out
            px(4, 2, 8, 2)
            px(2, 4, 12, 2)
            px(2, 6, 2, 5); px(6, 6, 2, 2); px(10, 6, 4, 3)
            px(4, 8, 4, 2); px(8, 9, 4, 2)
            px(3, 11, 7, 3)
        }
    }

    /** Retro pixel headphones (In-Ear / TWS) */
    val Headphones: ImageVector by lazy {
        buildPixelIcon("TerminalHeadphones") {
            // Headband arc
            px(5, 2, 6, 2)
            px(3, 4, 2, 2); px(11, 4, 2, 2)
            px(2, 6, 2, 7); px(12, 6, 2, 7)
            // Earcups
            px(2, 9, 4, 5)
            px(10, 9, 4, 5)
        }
    }

    /** Retro pixel horizontal EQ sliders (Equalizador Paramétrico) */
    val Tune: ImageVector by lazy {
        buildPixelIcon("TerminalTune") {
            // Top slider (knob right)
            px(2, 3, 12, 2); px(10, 2, 2, 4)
            // Middle slider (knob left)
            px(2, 7, 12, 2); px(4, 6, 2, 4)
            // Bottom slider (knob center-right)
            px(2, 11, 12, 2); px(9, 10, 2, 4)
        }
    }

    /** Retro pixel widgets layout (Widgets e Pop-ups) */
    val Widgets: ImageVector by lazy {
        buildPixelIcon("TerminalWidgets") {
            // Top-left square
            px(2, 2, 5, 5)
            // Bottom-left square
            px(2, 9, 5, 5)
            // Bottom-right square
            px(9, 9, 5, 5)
            // Top-right diamond/accent widget
            px(11, 1, 2, 2)
            px(9, 3, 6, 2)
            px(11, 5, 2, 2)
        }
    }

    /** Retro pixel globe (Idioma) */
    val Globe: ImageVector by lazy {
        buildPixelIcon("TerminalGlobe") {
            // Outer circle
            px(5, 2, 6, 2)
            px(3, 4, 2, 2); px(11, 4, 2, 2)
            px(2, 6, 2, 4); px(12, 6, 2, 4)
            px(3, 10, 2, 2); px(11, 10, 2, 2)
            px(5, 12, 6, 2)
            // Equator & meridian
            px(3, 7, 10, 2)
            px(7, 3, 2, 10)
        }
    }

    /** Retro pixel info badge (Sobre) */
    val Info: ImageVector by lazy {
        buildPixelIcon("TerminalInfo") {
            // Square terminal frame
            px(2, 2, 12, 2)
            px(2, 12, 12, 2)
            px(2, 4, 2, 8)
            px(12, 4, 2, 8)
            // Pixel 'i'
            px(7, 5, 2, 2)
            px(7, 8, 2, 3)
        }
    }

    /** Retro pixel 3-bar chart (Estatísticas) */
    val BarChart: ImageVector by lazy {
        buildPixelIcon("TerminalBarChart") {
            px(2, 8, 3, 6)
            px(6, 3, 4, 11)
            px(11, 6, 3, 8)
        }
    }

    /** Retro pixel refresh cycle (Recarregar biblioteca) */
    val Refresh: ImageVector by lazy {
        buildPixelIcon("TerminalRefresh") {
            // Top arc + right arrowhead
            px(4, 2, 7, 2)
            px(2, 4, 2, 3)
            px(11, 4, 2, 2)
            px(9, 4, 4, 2)
            px(11, 2, 2, 4)
            // Bottom arc + left arrowhead
            px(5, 12, 7, 2)
            px(12, 9, 2, 3)
            px(3, 10, 2, 2)
            px(3, 10, 4, 2)
            px(3, 10, 2, 4)
        }
    }

    /** Retro pixel plus '+' (Add / Save to playlist) */
    val Add: ImageVector by lazy {
        buildPixelIcon("TerminalAdd") {
            px(7, 2, 2, 12)
            px(2, 7, 12, 2)
        }
    }

    /** Retro pixel drag handle '=' */
    val DragHandle: ImageVector by lazy {
        buildPixelIcon("TerminalDragHandle") {
            px(2, 5, 12, 2)
            px(2, 9, 12, 2)
        }
    }

    /** Retro pixel trash can (Remove / Clear) */
    val Delete: ImageVector by lazy {
        buildPixelIcon("TerminalDelete") {
            // Lid handle + lid
            px(6, 2, 4, 1)
            px(2, 3, 12, 2)
            // Can body with vertical ribs
            px(3, 5, 2, 9)
            px(7, 5, 2, 9)
            px(11, 5, 2, 9)
            px(3, 13, 10, 2)
        }
    }

    /** Retro pixel scroll-to-current arrow into list (→≡) */
    val ScrollTo: ImageVector by lazy {
        buildPixelIcon("TerminalScrollTo") {
            // Arrow on left
            px(1, 7, 5, 2)
            px(4, 5, 2, 6)
            px(6, 6, 1, 4)
            // List lines on right
            px(9, 3, 6, 2)
            px(9, 7, 6, 2)
            px(9, 11, 6, 2)
        }
    }

    /** Retro pixel clock (Timed session / Recently played) */
    val Clock: ImageVector by lazy {
        buildPixelIcon("TerminalClock") {
            // Octagonal pixel dial
            px(5, 2, 6, 2)
            px(3, 4, 2, 2); px(11, 4, 2, 2)
            px(2, 6, 2, 4); px(12, 6, 2, 4)
            px(3, 10, 2, 2); px(11, 10, 2, 2)
            px(5, 12, 6, 2)
            // Hands (12 o'clock + 3 o'clock)
            px(7, 5, 2, 4)
            px(7, 7, 4, 2)
        }
    }

    /** Retro pixel history rewind clock (Tocados recentemente) */
    val History: ImageVector by lazy {
        buildPixelIcon("TerminalHistory") {
            // Top-left arrow head
            px(2, 3, 4, 2)
            px(2, 3, 2, 4)
            // Open circle arc
            px(6, 2, 5, 2)
            px(11, 4, 2, 2)
            px(12, 6, 2, 4)
            px(11, 10, 2, 2)
            px(5, 12, 6, 2)
            px(3, 10, 2, 2)
            // Clock hands
            px(7, 5, 2, 4)
            px(7, 7, 4, 2)
        }
    }

    /** Retro pixel star (Álbuns mais ouvidos) */
    val Star: ImageVector by lazy {
        buildPixelIcon("TerminalStar") {
            px(7, 1, 2, 4)
            px(2, 5, 12, 2)
            px(4, 7, 8, 2)
            px(5, 9, 6, 2)
            px(4, 11, 3, 2); px(9, 11, 3, 2)
            px(3, 13, 2, 2); px(11, 13, 2, 2)
        }
    }

    /** Retro pixel compass (Para redescobrir) */
    val Compass: ImageVector by lazy {
        buildPixelIcon("TerminalCompass") {
            // Crisp 1px outer compass ring
            px(5, 1, 6, 1)
            px(3, 2, 2, 1); px(11, 2, 2, 1)
            px(2, 3, 1, 1); px(13, 3, 1, 1)
            px(1, 4, 1, 8); px(14, 4, 1, 8)
            px(2, 12, 1, 1); px(13, 12, 1, 1)
            px(3, 13, 2, 1); px(11, 13, 2, 1)
            px(5, 14, 6, 1)
            // Sharp NE-SW diamond compass needle with hollow center pivot
            px(11, 4, 1, 1)
            px(10, 5, 2, 1)
            px(7, 6, 4, 1)
            px(6, 7, 1, 1); px(9, 7, 2, 1)
            px(5, 8, 2, 1); px(9, 8, 1, 1)
            px(5, 9, 4, 1)
            px(4, 10, 2, 1)
            px(4, 11, 1, 1)
        }
    }

    /** Retro pixel archive / vinyl crate (Na estante há tempo) */
    val Archive: ImageVector by lazy {
        buildPixelIcon("TerminalArchive") {
            // Top lid
            px(2, 2, 12, 3)
            // Crate walls
            px(3, 5, 2, 9)
            px(11, 5, 2, 9)
            px(3, 12, 10, 2)
            // Center label slot
            px(6, 7, 4, 2)
        }
    }

    /** Retro pixel flame with hollow core (Streak badge) */
    val Flame: ImageVector by lazy {
        buildPixelIcon("TerminalFlame") {
            // Flickering flame tip
            px(7, 1, 2, 1)
            px(6, 2, 3, 1)
            px(6, 3, 4, 1)
            // Main body + right side lick
            px(5, 4, 5, 1); px(12, 4, 1, 1)
            px(4, 5, 7, 1); px(12, 5, 2, 1)
            // Outer walls around hollow inner flame core
            px(3, 6, 4, 1); px(9, 6, 5, 1)
            px(3, 7, 3, 1); px(10, 7, 4, 1)
            px(2, 8, 3, 1); px(7, 8, 2, 2); px(11, 8, 3, 1)
            px(2, 9, 3, 1); px(11, 9, 3, 1)
            px(2, 10, 3, 1); px(11, 10, 3, 1)
            px(3, 11, 3, 1); px(10, 11, 3, 1)
            // Rounded base
            px(4, 12, 8, 1)
            px(5, 13, 6, 1)
        }
    }
}

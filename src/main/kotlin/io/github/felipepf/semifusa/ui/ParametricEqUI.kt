package io.github.felipepf.semifusa.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.felipepf.semifusa.audio.*
import io.github.felipepf.semifusa.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.*

private const val MIN_FREQ = 20.0f
private const val MAX_FREQ = 20000.0f
private const val MIN_DB = -15.0f
private const val MAX_DB = 15.0f

// Pre-allocated Skia PathEffects & grid constants (0 native allocations per drag frame)
private val EQ_DASH_HORIZONTAL = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
private val EQ_DASH_VERTICAL = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
private val EQ_DB_LEVELS = floatArrayOf(12f, 6f, 0f, -6f, -12f)
private val EQ_DB_LABELS = arrayOf("+12", "+6", "0", "-6", "-12")
private val EQ_GRID_FREQS = floatArrayOf(50f, 100f, 250f, 1000f, 4000f, 10000f)
private val EQ_GRID_FREQ_LABELS = arrayOf("50", "100", "250", "1k", "4k", "10k")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParametricEqUI(
    modifier: Modifier = Modifier,
) {
    val isEnabled by ParametricEqManager.isEnabled.collectAsState()
    val bands by ParametricEqManager.bands.collectAsState()
    val preampDb by ParametricEqManager.preampDb.collectAsState()
    val currentPreset by ParametricEqManager.currentPreset.collectAsState()
    val activeAutoEqId by ParametricEqManager.activeAutoEqProfileId.collectAsState()
    val savedAutoEqProfiles by AutoEqRepository.savedProfiles.collectAsState()
    val deviceBindings by AutoEqRepository.deviceBindings.collectAsState()

    var showAutoEqSearch by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AutoEqRepository.reloadSavedProfiles()
    }

    var selectedBandId by remember { mutableStateOf(1) }
    val selectedBand = bands.firstOrNull { it.id == selectedBandId } ?: bands.firstOrNull()

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Master Toggle & Reset Header Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(Res.string.settings_parametric_eq),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isEnabled) stringResource(Res.string.settings_peq_status_active) else stringResource(Res.string.settings_peq_status_bypass),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { ParametricEqManager.resetToFlat() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = stringResource(Res.string.settings_peq_reset),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { ParametricEqManager.setEnabled(it) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                // Preamp Slider
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(Res.string.settings_peq_preamp),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${if (preampDb > 0) "+" else ""}${String.format("%.1f", preampDb)} dB",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (preampDb < 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = preampDb,
                        onValueChange = { ParametricEqManager.setPreamp((it * 10).roundToInt() / 10f) },
                        valueRange = -15f..15f,
                        steps = 299,
                        enabled = isEnabled,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 2. Preset Selection Chips
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(Res.string.settings_peq_presets),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )

            val presetScroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(presetScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ParametricEqPreset.entries.forEach { preset ->
                    val isSelected = currentPreset == preset
                    FilterChip(
                        selected = isSelected,
                        onClick = { ParametricEqManager.applyPreset(preset) },
                        label = {
                            Text(
                                text = getPresetLocalizedName(preset),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }

        // 2.5 AutoEq Online & Local Profiles Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = stringResource(Res.string.settings_peq_autoeq_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(Res.string.settings_peq_autoeq_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    FilledTonalButton(
                        onClick = { showAutoEqSearch = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(Res.string.settings_peq_autoeq_search_btn),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                if (savedAutoEqProfiles.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.settings_peq_autoeq_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                    Text(
                        text = "${stringResource(Res.string.settings_peq_autoeq_saved_title)} (${savedAutoEqProfiles.size})",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        savedAutoEqProfiles.forEach { profile ->
                            val isActive = profile.id == activeAutoEqId
                            val boundLabels = remember(deviceBindings, profile.id) {
                                deviceBindings.values
                                    .filter { it.profileId == profile.id }
                                    .map { it.deviceLabel }
                            }
                            Surface(
                                onClick = {
                                    ParametricEqManager.applyAutoEqProfile(profile)
                                    selectedBandId = 1
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                                },
                                border = if (isActive) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                } else null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (isActive) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Text(
                                                text = profile.name,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (profile.formFactor.isNotEmpty()) {
                                                Text(
                                                    text = profile.formFactor,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = "•",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = "${profile.source} • ${profile.bands.size} ${stringResource(Res.string.settings_peq_autoeq_bands_short)} • ${String.format("%.1f", profile.preampDb)} dB",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (boundLabels.isNotEmpty()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Link,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = boundLabels.joinToString(", "),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = { AutoEqRepository.deleteSavedProfile(profile.id) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = stringResource(Res.string.settings_peq_autoeq_remove),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Interactive Frequency Response Graph
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                ) {
                    FrequencyResponseCanvas(
                        bands = bands,
                        preampDb = preampDb,
                        selectedBandId = selectedBandId,
                        onBandSelected = { selectedBandId = it },
                        onBandDrag = { id, freq, gain ->
                            val b = bands.firstOrNull { it.id == id }
                            if (b != null) {
                                ParametricEqManager.updateBand(
                                    b.copy(
                                        frequencyHz = freq,
                                        gainDb = (gain * 10f).roundToInt() / 10f
                                    )
                                )
                            }
                        }
                    )
                }
            }
        }

        // 4. Band Selection Row (supports 8..12 bands smoothly)
        val useScrollableBands = bands.size > 8
        val bandRowScroll = rememberScrollState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (useScrollableBands) Modifier.horizontalScroll(bandRowScroll) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            bands.forEach { band ->
                val isSelected = band.id == selectedBandId
                Surface(
                    onClick = { selectedBandId = band.id },
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isSelected -> MaterialTheme.colorScheme.primary
                        !band.enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    },
                    modifier = if (useScrollableBands) Modifier.width(46.dp) else Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "${band.id}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = formatFreqShort(band.frequencyHz),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 5. Selected Band Detailed Editor
        if (selectedBand != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Band Header: Band Title, Filter Type, Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "${stringResource(Res.string.settings_peq_band)} ${selectedBand.id}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${formatFreq(selectedBand.frequencyHz)} • ${if (selectedBand.gainDb > 0) "+" else ""}${String.format("%.1f", selectedBand.gainDb)} dB • Q ${String.format("%.2f", selectedBand.q)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = selectedBand.enabled,
                                onCheckedChange = {
                                    ParametricEqManager.updateBand(selectedBand.copy(enabled = it))
                                }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                    // Filter Type Chips
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(Res.string.settings_peq_filter_type),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val filterScroll = rememberScrollState()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(filterScroll),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ParametricEqFilterType.entries.forEach { type ->
                                val isTypeSelected = selectedBand.filterType == type
                                FilterChip(
                                    selected = isTypeSelected,
                                    onClick = {
                                        ParametricEqManager.updateBand(selectedBand.copy(filterType = type))
                                    },
                                    label = {
                                        Text(
                                            text = getFilterTypeLocalizedName(type),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // Frequency Slider (Logarithmic mapping)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(Res.string.settings_peq_frequency),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = formatFreq(selectedBand.frequencyHz),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        val logMin = ln(MIN_FREQ)
                        val logMax = ln(MAX_FREQ)
                        val currentLog = ln(selectedBand.frequencyHz.coerceIn(MIN_FREQ, MAX_FREQ))
                        val sliderPos = ((currentLog - logMin) / (logMax - logMin)).coerceIn(0f, 1f)

                        Slider(
                            value = sliderPos,
                            onValueChange = { pos ->
                                val newFreq = exp(logMin + pos * (logMax - logMin))
                                ParametricEqManager.updateBand(selectedBand.copy(frequencyHz = roundFreq(newFreq)))
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Gain Slider (-15 dB to +15 dB)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(Res.string.settings_peq_gain),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${if (selectedBand.gainDb > 0) "+" else ""}${String.format("%.1f", selectedBand.gainDb)} dB",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selectedBand.gainDb > 0) MaterialTheme.colorScheme.primary else if (selectedBand.gainDb < 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Slider(
                            value = selectedBand.gainDb,
                            onValueChange = {
                                val roundedGain = (it * 10f).roundToInt() / 10f
                                ParametricEqManager.updateBand(selectedBand.copy(gainDb = roundedGain))
                            },
                            valueRange = -15f..15f,
                            steps = 299,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Q Factor Slider (0.2 to 10.0)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(Res.string.settings_peq_q_factor),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = String.format("%.2f", selectedBand.q),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = selectedBand.q,
                            onValueChange = {
                                val roundedQ = (it * 100f).roundToInt() / 100f
                                ParametricEqManager.updateBand(selectedBand.copy(q = roundedQ))
                            },
                            valueRange = 0.2f..10.0f,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // 6. Audiophile Architecture Notice Card
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(Res.string.settings_peq_audiophile_info),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
        }
    }

    if (showAutoEqSearch) {
        AutoEqSearchDialog(
            savedProfiles = savedAutoEqProfiles,
            activeProfileId = activeAutoEqId,
            onDismiss = { showAutoEqSearch = false },
            onProfileApplied = {
                selectedBandId = 1
                showAutoEqSearch = false
            }
        )
    }
}

@Composable
private fun FrequencyResponseCanvas(
    bands: List<ParametricBand>,
    preampDb: Float,
    selectedBandId: Int,
    onBandSelected: (Int) -> Unit,
    onBandDrag: (id: Int, freq: Float, gain: Float) -> Unit,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val zeroLineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    val textPaint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.GRAY
            textSize = 26f
            isAntiAlias = true
        }
    }

    val logMin = ln(MIN_FREQ)
    val logMax = ln(MAX_FREQ)

    var draggingBandId by remember { mutableStateOf<Int?>(null) }
    // Reusable native SkPaths (0 JNI allocations during band drag)
    val curvePath = remember { Path() }
    val fillPath = remember { Path() }
    val latestBands by rememberUpdatedState(bands)
    val latestOnBandSelected by rememberUpdatedState(onBandSelected)
    val latestOnBandDrag by rememberUpdatedState(onBandDrag)
    val preparedBiquads = remember(bands) { ParametricEqManager.prepareMagnitudeResponse(bands) }

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()

                    // Check if tapped near any band dot (within 36dp)
                    val touchRadius = 36.dp.toPx()
                    var closestBand: ParametricBand? = null
                    var minDist = Float.MAX_VALUE

                    for (band in latestBands) {
                        val normX = (ln(band.frequencyHz) - logMin) / (logMax - logMin)
                        val px = normX * w
                        val normY = (MAX_DB - band.gainDb) / (MAX_DB - MIN_DB)
                        val py = normY * h

                        val dist = hypot((offset.x - px).toDouble(), (offset.y - py).toDouble()).toFloat()
                        if (dist < touchRadius && dist < minDist) {
                            minDist = dist
                            closestBand = band
                        }
                    }

                    if (closestBand != null) {
                        latestOnBandSelected(closestBand.id)
                    }
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val touchRadius = 40.dp.toPx()
                        var closestBand: ParametricBand? = null
                        var minDist = Float.MAX_VALUE

                        for (band in latestBands) {
                            val normX = (ln(band.frequencyHz) - logMin) / (logMax - logMin)
                            val px = normX * w
                            val normY = (MAX_DB - band.gainDb) / (MAX_DB - MIN_DB)
                            val py = normY * h

                            val dist = hypot((offset.x - px).toDouble(), (offset.y - py).toDouble()).toFloat()
                            if (dist < touchRadius && dist < minDist) {
                                minDist = dist
                                closestBand = band
                            }
                        }

                        if (closestBand != null) {
                            draggingBandId = closestBand.id
                            latestOnBandSelected(closestBand.id)
                        }
                    },
                    onDrag = { change, _ ->
                        val bandId = draggingBandId
                        if (bandId != null) {
                            change.consume()
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()

                            val normX = (change.position.x / w).coerceIn(0f, 1f)
                            val normY = (change.position.y / h).coerceIn(0f, 1f)

                            val freq = exp(logMin + normX * (logMax - logMin))
                            val gain = MAX_DB - normY * (MAX_DB - MIN_DB)

                            latestOnBandDrag(bandId, roundFreq(freq), gain.coerceIn(MIN_DB, MAX_DB))
                        }
                    },
                    onDragEnd = { draggingBandId = null },
                    onDragCancel = { draggingBandId = null }
                )
            }
            .drawWithCache {
                val w = size.width
                val h = size.height
                val invDbRange = 1f / (MAX_DB - MIN_DB)
                val invLogRange = 1f / (logMax - logMin)
                val zeroY = ((MAX_DB - 0f) * invDbRange) * h
                val dbYs = FloatArray(EQ_DB_LEVELS.size) { ((MAX_DB - EQ_DB_LEVELS[it]) * invDbRange) * h }
                val freqXs = FloatArray(EQ_GRID_FREQS.size) { ((ln(EQ_GRID_FREQS[it]) - logMin) * invLogRange) * w }
                val fillGradient = Brush.verticalGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.25f),
                        primaryColor.copy(alpha = 0.03f)
                    ),
                    startY = 0f,
                    endY = h.coerceAtLeast(1f)
                )
                val curveStroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val glowColor = primaryColor.copy(alpha = 0.35f)
                val glowRadius = 16.dp.toPx()
                val selOuterRadius = 8.dp.toPx()
                val unselOuterRadius = 6.dp.toPx()
                val selInnerRadius = 3.5.dp.toPx()
                val unselInnerRadius = 2.5.dp.toPx()

                onDrawBehind {
                    // 1. Draw Grid lines (zero per-frame PathEffect/List allocations)
                    for (i in EQ_DB_LEVELS.indices) {
                        val y = dbYs[i]
                        val isZero = EQ_DB_LEVELS[i] == 0f
                        drawLine(
                            color = if (isZero) zeroLineColor else gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = if (isZero) 1.5f else 1f,
                            pathEffect = if (isZero) null else EQ_DASH_HORIZONTAL
                        )
                        drawContext.canvas.nativeCanvas.drawText(EQ_DB_LABELS[i], 12f, y - 4f, textPaint)
                    }

                    for (i in EQ_GRID_FREQS.indices) {
                        val x = freqXs[i]
                        drawLine(
                            color = gridColor,
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1f,
                            pathEffect = EQ_DASH_VERTICAL
                        )
                        drawContext.canvas.nativeCanvas.drawText(EQ_GRID_FREQ_LABELS[i], x - 20f, h - 10f, textPaint)
                    }

                    // 2. Compute Response Curve Points across width (6px step halves biquad evals, visually identical with Round join)
                    curvePath.rewind()
                    fillPath.rewind()

                    val stepPx = 6f
                    val invW = if (w > 0f) 1f / w else 0f
                    var first = true
                    var x = 0f
                    while (x <= w) {
                        val freq = exp(logMin + (x * invW) * (logMax - logMin))
                        val magDb = ParametricEqManager.evaluateMagnitudeResponseDb(freq, preparedBiquads, preampDb)
                        val y = ((MAX_DB - magDb) * invDbRange) * h

                        if (first) {
                            curvePath.moveTo(x, y)
                            fillPath.moveTo(x, zeroY)
                            fillPath.lineTo(x, y)
                            first = false
                        } else {
                            curvePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                        x += stepPx
                    }
                    if (w > 0f) {
                        val endMagDb = ParametricEqManager.evaluateMagnitudeResponseDb(MAX_FREQ, preparedBiquads, preampDb)
                        val endY = ((MAX_DB - endMagDb) * invDbRange) * h
                        curvePath.lineTo(w, endY)
                        fillPath.lineTo(w, endY)
                    }
                    fillPath.lineTo(w, zeroY)
                    fillPath.close()

                    // Draw cached gradient fill and stroke
                    drawPath(path = fillPath, brush = fillGradient)
                    drawPath(path = curvePath, color = primaryColor, style = curveStroke)

                    // 3. Draw Band Marker Nodes (Dots 1 to 8)
                    for (band in bands) {
                        val px = ((ln(band.frequencyHz) - logMin) * invLogRange) * w
                        val py = ((MAX_DB - band.gainDb) * invDbRange) * h
                        val isSelected = band.id == selectedBandId
                        val centerOffset = Offset(px, py)

                        if (isSelected) {
                            drawCircle(color = glowColor, radius = glowRadius, center = centerOffset)
                        }
                        drawCircle(
                            color = if (band.enabled) primaryColor else Color.Gray,
                            radius = if (isSelected) selOuterRadius else unselOuterRadius,
                            center = centerOffset
                        )
                        drawCircle(
                            color = Color.White,
                            radius = if (isSelected) selInnerRadius else unselInnerRadius,
                            center = centerOffset
                        )
                    }
                }
            }
    )
}

private fun formatFreq(freq: Float): String {
    return if (freq >= 1000f) {
        val k = freq / 1000f
        if (k % 1f == 0f) "${k.toInt()} kHz" else String.format("%.1f kHz", k)
    } else {
        "${freq.roundToInt()} Hz"
    }
}

private fun formatFreqShort(freq: Float): String {
    return if (freq >= 1000f) {
        val k = freq / 1000f
        if (k % 1f == 0f) "${k.toInt()}k" else String.format("%.1fk", k)
    } else {
        "${freq.roundToInt()}"
    }
}

private fun roundFreq(freq: Float): Float {
    return when {
        freq < 100f -> freq.roundToInt().toFloat()
        freq < 1000f -> ((freq / 5f).roundToInt() * 5).toFloat()
        freq < 5000f -> ((freq / 25f).roundToInt() * 25).toFloat()
        else -> ((freq / 100f).roundToInt() * 100).toFloat()
    }
}

@Composable
private fun getPresetLocalizedName(preset: ParametricEqPreset): String = when (preset) {
    ParametricEqPreset.FLAT -> stringResource(Res.string.settings_peq_preset_flat)
    ParametricEqPreset.HARMAN_IEM -> stringResource(Res.string.settings_peq_preset_harman)
    ParametricEqPreset.BASS_BOOST -> stringResource(Res.string.settings_peq_preset_bass)
    ParametricEqPreset.TREBLE_BOOST -> stringResource(Res.string.settings_peq_preset_treble)
    ParametricEqPreset.VOCAL_CLARITY -> stringResource(Res.string.settings_peq_preset_vocal)
    ParametricEqPreset.ACOUSTIC -> stringResource(Res.string.settings_peq_preset_acoustic)
    ParametricEqPreset.ROCK -> stringResource(Res.string.settings_peq_preset_rock)
    ParametricEqPreset.ELECTRONIC -> stringResource(Res.string.settings_peq_preset_electronic)
    ParametricEqPreset.CUSTOM -> stringResource(Res.string.settings_peq_preset_custom)
}

@Composable
private fun getFilterTypeLocalizedName(type: ParametricEqFilterType): String = when (type) {
    ParametricEqFilterType.PEAK -> stringResource(Res.string.settings_peq_type_peak)
    ParametricEqFilterType.LOW_SHELF -> stringResource(Res.string.settings_peq_type_low_shelf)
    ParametricEqFilterType.HIGH_SHELF -> stringResource(Res.string.settings_peq_type_high_shelf)
    ParametricEqFilterType.LOW_PASS -> stringResource(Res.string.settings_peq_type_low_pass)
    ParametricEqFilterType.HIGH_PASS -> stringResource(Res.string.settings_peq_type_high_pass)
}

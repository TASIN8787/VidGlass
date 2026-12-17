package com.vidglass.app.feature.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Scanner
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.components.AmbientGlowPlacement
import com.vidglass.app.core.designsystem.components.GlassBackground
import com.vidglass.app.core.designsystem.components.GlassCard
import com.vidglass.app.core.designsystem.components.VidGlassIvoryButton
import com.vidglass.app.core.designsystem.components.VidGlassSecondaryButton
import com.vidglass.app.core.util.Formatters
import com.vidglass.app.domain.model.PermissionState
import com.vidglass.app.domain.model.ScanState

@Composable
fun WelcomeScreen(
    permissionState: PermissionState,
    scanState: ScanState,
    isPreviewMode: Boolean,
    hasRequestedPermissionBefore: Boolean,
    onRequestVideoPermission: () -> Unit,
    onOpenLocalLibrary: () -> Unit,
    onOpenStream: () -> Unit,
    onChooseVideosPicker: () -> Unit,
    onChooseFolderSaf: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing

    val isDenied = permissionState is PermissionState.Denied && hasRequestedPermissionBefore
    val isPermanentlyDenied = (permissionState as? PermissionState.Denied)?.isPermanentlyDenied == true

    val scannerSummary = when {
        permissionState is PermissionState.FullAccess -> when (scanState) {
            is ScanState.Complete -> {
                val tag = if (isPreviewMode) "Preview index" else "Indexed"
                "$tag \u2022 ${scanState.totalCount} videos \u2022 ${Formatters.formatBytes(scanState.totalBytes)}"
            }
            is ScanState.Scanning -> "Scanning shared storage (${scanState.scannedCount} found)..."
            else -> "Full video access granted \u2022 Ready to browse"
        }
        permissionState is PermissionState.PartialAccess -> when (scanState) {
            is ScanState.PartialAccess -> "Selected access \u2022 ${scanState.totalCount} videos accessible"
            is ScanState.Scanning -> "Indexing selected videos (${scanState.scannedCount} found)..."
            else -> "Selected video access granted"
        }
        isPermanentlyDenied -> "Permission disabled in Android Settings \u2022 Use picker or open Settings"
        isDenied -> "Video permission declined \u2022 Retry or pick videos manually"
        else -> "Scans shared videos once per cold launch using Scoped Storage"
    }

    val primaryCtaLabel = when {
        permissionState.hasAnyVideoAccess -> "Start Playing Now"
        isPermanentlyDenied -> "Open App Settings"
        isDenied -> "Grant Video Access"
        else -> "Continue & Grant Video Access"
    }

    GlassBackground(
        glowPlacement = AmbientGlowPlacement.TopCenter,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.xl, vertical = spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = spacing.md),
            ) {
                Text(
                    text = "VidGlass",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.accentAmberBright,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "The Ultimate Video Player \u2022 Feel the Motion",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(modifier = Modifier.height(spacing.md))

            WelcomeHeroEmblem()

            Spacer(modifier = Modifier.height(spacing.md))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                // Concise Permission Rationale Card (before access is granted)
                if (!permissionState.hasAnyVideoAccess) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        warmHighlight = isDenied,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (isDenied) colors.boostCaution else colors.accentAmberBright,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(20.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = if (isDenied) "Limited Access Mode" else "Why Video Access Is Needed",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = if (isDenied) {
                                        "Without video library permission, VidGlass cannot scan device storage automatically. You can grant access, pick individual videos/folders, or stream direct URLs."
                                    } else {
                                        "VidGlass requests read-only video access to index accessible shared videos once per launch. Original files stay untouched and never leave your device."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    }
                }

                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    warmHighlight = permissionState.hasAnyVideoAccess,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    onClick = {
                        if (permissionState.hasAnyVideoAccess) {
                            onOpenLocalLibrary()
                        } else if (isPermanentlyDenied) {
                            onOpenAppSettings()
                        } else {
                            onRequestVideoPermission()
                        }
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.accentAmber.copy(alpha = 0.16f))
                                .border(1.dp, colors.borderWarm, RoundedCornerShape(12.dp)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Scanner,
                                contentDescription = null,
                                tint = colors.accentAmberBright,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Local Media Scanner",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = scannerSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open local videos",
                            tint = colors.textSecondary,
                        )
                    }
                }

                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    onClick = onOpenStream,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceGlassStrong)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sensors,
                                contentDescription = null,
                                tint = colors.accentAmberBright,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Stream Network Link",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = "Paste any direct HTTPS, HLS, DASH, or RTSP stream",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open stream from URL",
                            tint = colors.textSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.xxs))

                VidGlassIvoryButton(
                    text = primaryCtaLabel,
                    leadingIcon = if (isPermanentlyDenied) Icons.Rounded.Settings else null,
                    onClick = {
                        when {
                            permissionState.hasAnyVideoAccess -> onOpenLocalLibrary()
                            isPermanentlyDenied -> onOpenAppSettings()
                            else -> onRequestVideoPermission()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                // Useful zero-permission fallback controls when user declined or prefers manual selection
                if (!permissionState.hasAnyVideoAccess) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VidGlassSecondaryButton(
                            text = "Choose Videos",
                            leadingIcon = Icons.Rounded.VideoLibrary,
                            onClick = onChooseVideosPicker,
                            modifier = Modifier.weight(1f),
                        )
                        VidGlassSecondaryButton(
                            text = "Pick Folder",
                            leadingIcon = Icons.Rounded.FolderOpen,
                            onClick = onChooseFolderSaf,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.xxs))

                Text(
                    text = "Fast \u2022 Lightweight \u2022 400% Audio Boost \u2022 Media3 Engine",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun WelcomeHeroEmblem() {
    val colors = VidGlassTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(196.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.accentAmber.copy(alpha = 0.34f),
                        colors.accentCopper.copy(alpha = 0.14f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = size.minDimension * 0.56f,
                ),
            )
            val reelCenter = Offset(size.width * 0.27f, size.height * 0.62f)
            val reelR = size.minDimension * 0.19f
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF4A443F), Color(0xFF1D1C21)),
                ),
                radius = reelR,
                center = reelCenter,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.25f),
                radius = reelR,
                center = reelCenter,
                style = Stroke(width = 2.dp.toPx()),
            )
            listOf(0f, 90f, 180f, 270f).forEach { deg ->
                val rad = Math.toRadians(deg.toDouble())
                val hx = reelCenter.x + (reelR * 0.52f * kotlin.math.cos(rad)).toFloat()
                val hy = reelCenter.y + (reelR * 0.52f * kotlin.math.sin(rad)).toFloat()
                drawCircle(
                    color = Color(0xFF0E0F12),
                    radius = reelR * 0.19f,
                    center = Offset(hx, hy),
                )
            }
            drawCircle(
                color = colors.accentAmberBright,
                radius = reelR * 0.16f,
                center = reelCenter,
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(106.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xE8FFA952),
                            Color(0xD8D46016),
                            Color(0xCC3C2314),
                        ),
                    ),
                )
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.55f),
                            colors.accentAmber.copy(alpha = 0.35f),
                        ),
                    ),
                    shape = RoundedCornerShape(26.dp),
                ),
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "VidGlass video emblem",
                tint = Color.White,
                modifier = Modifier.size(56.dp),
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-16).dp, y = (-22).dp)
                .size(50.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(colors.surfaceGlassStrong)
                .border(1.dp, colors.borderWarm, RoundedCornerShape(15.dp)),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(colors.accentAmber.copy(alpha = 0.22f)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = colors.accentAmberBright,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

package com.vidglass.app.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.rememberVidGlassHaptics
import com.vidglass.app.core.designsystem.vidGlassPressScale
import kotlin.math.abs
import kotlin.math.floor

@Composable
fun GlassFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val chipRadius = VidGlassTheme.radii.chip
    val shape = remember(chipRadius) { RoundedCornerShape(chipRadius) }
    val interactionSource = remember { MutableInteractionSource() }
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.borderWarm else colors.borderSubtle,
        animationSpec = tween(160),
        label = "chipBorder",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.White else colors.textSecondary,
        animationSpec = tween(160),
        label = "chipText",
    )
    val backgroundBrush = remember(colors, selected) {
        if (selected) {
            Brush.horizontalGradient(
                colors = listOf(colors.accentAmberBright, colors.accentCopper),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(colors.surfaceGlass, colors.surfaceGlassSubtle),
            )
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .vidGlassPressScale(interactionSource, pressedScale = 0.945f)
            .defaultMinSize(minHeight = 38.dp)
            .clip(shape)
            .background(backgroundBrush)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
            ) {
                if (!selected) haptics.tick() else haptics.tap()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    Switch(
        checked = checked,
        onCheckedChange = { next ->
            haptics.toggle(next)
            onCheckedChange(next)
        },
        enabled = enabled,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = colors.accentAmber,
            checkedBorderColor = colors.borderWarm,
            uncheckedThumbColor = colors.textSecondary,
            uncheckedTrackColor = colors.surfaceGlassSubtle,
            uncheckedBorderColor = colors.borderSubtle,
            disabledCheckedTrackColor = colors.accentAmber.copy(alpha = 0.3f),
            disabledUncheckedTrackColor = colors.surfaceGlassSubtle.copy(alpha = 0.4f),
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    activeColor: Color = VidGlassTheme.colors.accentAmber,
    bufferedFraction: Float? = null,
    hapticStep: Float? = null,
    detentValues: List<Float> = emptyList(),
    confirmOnRelease: Boolean = false,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isActiveTouch = enabled && (isDragged || isPressed)

    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)
    val safeBuffered = bufferedFraction?.coerceIn(0f, 1f)

    var wasActiveTouch by remember { mutableStateOf(false) }
    var lastHapticBucket by remember { mutableIntStateOf(Int.MIN_VALUE) }
    var lastDetentValue by remember { mutableFloatStateOf(Float.NaN) }

    LaunchedEffect(isActiveTouch) {
        if (isActiveTouch && !wasActiveTouch) {
            haptics.gestureStart()
            lastHapticBucket = hapticStep?.takeIf { it > 0f }?.let { floor(clamped / it).toInt() } ?: Int.MIN_VALUE
            lastDetentValue = Float.NaN
        }
        wasActiveTouch = isActiveTouch
    }

    val haloSize by animateDpAsState(
        targetValue = if (isActiveTouch) 28.dp else 21.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "sliderHaloSize",
    )
    val coreSize by animateDpAsState(
        targetValue = if (isActiveTouch) 15.dp else 13.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "sliderCoreSize",
    )
    val trackHeight by animateDpAsState(
        targetValue = if (isActiveTouch) 6.5.dp else 5.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "sliderTrackHeight",
    )
    val haloAlpha by animateFloatAsState(
        targetValue = when {
            !enabled -> 0.14f
            isActiveTouch -> 0.48f
            else -> 0.32f
        },
        animationSpec = tween(140),
        label = "sliderHaloAlpha",
    )

    val activeBrush = remember(colors.accentCopper, activeColor, enabled) {
        Brush.horizontalGradient(
            colors = listOf(
                colors.accentCopper.copy(alpha = if (enabled) 1f else 0.35f),
                activeColor.copy(alpha = if (enabled) 1f else 0.35f),
            ),
        )
    }

    Slider(
        value = clamped,
        onValueChange = { next ->
            if (detentValues.isNotEmpty()) {
                val tolerance = (span * 0.015f).coerceAtLeast(hapticStep?.times(0.5f) ?: 0.5f)
                val hitDetent = detentValues.firstOrNull { abs(next - it) <= tolerance }
                if (hitDetent != null && hitDetent != lastDetentValue) {
                    lastDetentValue = hitDetent
                    haptics.detent()
                } else if (hitDetent == null) {
                    lastDetentValue = Float.NaN
                    val step = hapticStep
                    if (step != null && step > 0f) {
                        val bucket = floor(next / step).toInt()
                        if (bucket != lastHapticBucket) {
                            lastHapticBucket = bucket
                            haptics.tick()
                        }
                    }
                }
            } else {
                val step = hapticStep
                if (step != null && step > 0f) {
                    val bucket = floor(next / step).toInt()
                    if (bucket != lastHapticBucket) {
                        lastHapticBucket = bucket
                        haptics.tick()
                    }
                }
            }
            onValueChange(next)
        },
        valueRange = valueRange,
        enabled = enabled,
        interactionSource = interactionSource,
        onValueChangeFinished = {
            if (confirmOnRelease) haptics.confirm() else haptics.gestureEnd()
            onValueChangeFinished?.invoke()
        },
        modifier = modifier,
        thumb = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(28.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(haloSize)
                        .clip(CircleShape)
                        .background(activeColor.copy(alpha = haloAlpha)),
                )
                Box(
                    modifier = Modifier
                        .size(coreSize)
                        .clip(CircleShape)
                        .background(if (enabled) Color.White else colors.textTertiary),
                )
            }
        },
        track = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = if (enabled) 0.14f else 0.07f)),
            ) {
                if (safeBuffered != null && safeBuffered > fraction) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(safeBuffered)
                            .height(trackHeight)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.22f)),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(999.dp))
                        .background(activeBrush),
                )
            }
        },
    )
}

@Composable
fun GlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    trailingActionIcon: ImageVector? = null,
    trailingActionDescription: String? = null,
    onTrailingActionClick: (() -> Unit)? = null,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val radiiMd = VidGlassTheme.radii.md
    val shape = remember(radiiMd) { RoundedCornerShape(radiiMd) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(shape)
            .background(colors.surfaceGlass)
            .border(1.dp, colors.borderSubtle, shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(20.dp),
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accentAmber),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {}),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) {
                        haptics.tap()
                        onQueryChange("")
                    },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (trailingActionIcon != null && onTrailingActionClick != null) {
            val actionInteraction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .vidGlassPressScale(actionInteraction, pressedScale = 0.91f)
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceGlassStrong)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = actionInteraction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                    ) {
                        haptics.tap()
                        onTrailingActionClick()
                    },
            ) {
                Icon(
                    imageVector = trailingActionIcon,
                    contentDescription = trailingActionDescription,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun GlassBadge(
    text: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    caution: Boolean = false,
) {
    val colors = VidGlassTheme.colors
    val shape = remember { RoundedCornerShape(6.dp) }
    val bg = when {
        caution -> colors.boostCaution.copy(alpha = 0.22f)
        highlighted -> colors.accentAmber.copy(alpha = 0.22f)
        else -> Color.Black.copy(alpha = 0.65f)
    }
    val border = when {
        caution -> colors.boostCaution.copy(alpha = 0.5f)
        highlighted -> colors.borderWarm
        else -> colors.borderSubtle
    }
    val fg = when {
        caution -> colors.boostCaution
        highlighted -> colors.accentAmberBright
        else -> colors.textPrimary
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun GlassSettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    val colors = VidGlassTheme.colors
    val haptics = rememberVidGlassHaptics()
    val interactionSource = if (onClick != null && enabled) remember { MutableInteractionSource() } else null

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (interactionSource != null) {
                    Modifier.vidGlassPressScale(interactionSource, pressedScale = 0.985f, enabled = enabled)
                } else {
                    Modifier
                },
            )
            .defaultMinSize(minHeight = 56.dp)
            .alpha(if (enabled) 1f else 0.48f)
            .then(
                if (onClick != null && enabled && interactionSource != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        role = Role.Button,
                    ) {
                        haptics.tap()
                        onClick()
                    }
                } else {
                    Modifier
                },
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leadingIcon != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceGlassStrong)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp)),
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.accentAmberBright,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

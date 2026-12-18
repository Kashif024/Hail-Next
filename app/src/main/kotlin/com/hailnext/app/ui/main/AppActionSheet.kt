package com.hailnext.app.ui.main

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hailnext.app.R
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.AppIconCache
import com.hailnext.app.utils.HPackages
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Single minimalist action row rendered inside [showAppActionSheet]. */
data class SheetAction(
    val title: String,
    val icon: ImageVector,
    val trailingText: String? = null,
    val highlighted: Boolean = false,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/** Optional header action chip/button rendered beside or below the sheet action list. */
data class SheetFooterButton(
    val label: String,
    val onClick: () -> Unit
)

/**
 * Displays a Material 3 minimalist rounded bottom sheet for single-app or batch actions,
 * avoiding heavy borders and keeping long-press grids dot-free.
 */
fun showAppActionSheet(
    activity: Activity,
    title: String,
    subtitle: String? = null,
    statusLabel: String? = null,
    statusHighlighted: Boolean = false,
    appInfo: ApplicationInfo? = null,
    customIcon: Bitmap? = null,
    grayscaleIcon: Boolean = false,
    actions: List<SheetAction>,
    secondaryButton: SheetFooterButton? = null,
    primaryButton: SheetFooterButton? = null
) {
    val dialog = BottomSheetDialog(activity).apply {
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        behavior.skipCollapsed = true
    }
    val iconSizePx = activity.resources.getDimensionPixelSize(R.dimen.app_icon_size)
    val composeView = ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            AppTheme {
                val iconBitmap by produceState<Bitmap?>(customIcon, appInfo?.packageName, grayscaleIcon, customIcon) {
                    if (customIcon != null) {
                        value = customIcon
                    } else if (appInfo != null) {
                        value = withContext(Dispatchers.IO) {
                            AppIconCache.getOrLoadBitmap(
                                activity,
                                appInfo,
                                HPackages.myUserId,
                                iconSizePx
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp)
                            .padding(top = 12.dp, bottom = 16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(32.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f))
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (iconBitmap != null) {
                                Image(
                                    bitmap = iconBitmap!!.asImageBitmap(),
                                    contentDescription = null,
                                    colorFilter = if (grayscaleIcon) {
                                        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                                    } else null,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .alpha(if (grayscaleIcon) 0.68f else 1f)
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!subtitle.isNullOrBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (!statusLabel.isNullOrBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (statusHighlighted) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                ) {
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (statusHighlighted) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.65f).dp.coerceAtLeast(360.dp)
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = maxListHeight),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(actions) { action ->
                                val tint = when {
                                    action.destructive -> MaterialTheme.colorScheme.error
                                    action.highlighted -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (action.highlighted) MaterialTheme.colorScheme.surfaceContainerHigh
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            dialog.dismiss()
                                            action.onClick()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = action.icon,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Text(
                                        text = action.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (action.highlighted) FontWeight.Medium else FontWeight.Normal,
                                        color = tint,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!action.trailingText.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = action.trailingText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        if (secondaryButton != null || primaryButton != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                secondaryButton?.let { btn ->
                                    TextButton(
                                        onClick = {
                                            dialog.dismiss()
                                            btn.onClick()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(btn.label)
                                    }
                                }
                                primaryButton?.let { btn ->
                                    FilledTonalButton(
                                        onClick = {
                                            dialog.dismiss()
                                            btn.onClick()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(btn.label)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    dialog.setContentView(composeView)
    dialog.show()
}

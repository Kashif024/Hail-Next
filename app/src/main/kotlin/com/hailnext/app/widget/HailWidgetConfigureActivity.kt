package com.hailnext.app.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hailnext.app.R
import com.hailnext.app.app.HailData
import com.hailnext.app.ui.theme.AppTheme
import com.hailnext.app.utils.HUI

/** Configuration screen shown when adding or editing a Hail home screen widget. */
class HailWidgetConfigureActivity : ComponentActivity() {
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HUI.applyOledTheme(this)
        setResult(RESULT_CANCELED)
        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContent {
            AppTheme {
                WidgetConfigureScreen()
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun WidgetConfigureScreen() {
        val options = remember {
            buildList {
                add(HailData.WIDGET_TAG_ALL to getString(R.string.widget_source_all))
                add(HailData.WIDGET_TAG_PINNED to getString(R.string.widget_source_pinned))
                addAll(
                    HailData.tags.map { (name, id) ->
                        val label = if (HailData.isTagHiddenFromHome(id)) {
                            "$name ${getString(R.string.label_hidden_suffix)}"
                        } else {
                            name
                        }
                        id to label
                    }
                )
            }
        }
        var selectedTagId by remember {
            mutableIntStateOf(
                HailData.getWidgetTagId(appWidgetId).takeIf { id -> options.any { it.first == id } }
                    ?: HailData.WIDGET_TAG_ALL
            )
        }
        var showHeader by remember { mutableStateOf(HailData.isWidgetShowHeader(appWidgetId)) }
        var opacity by remember { mutableFloatStateOf(HailData.getWidgetOpacity(appWidgetId).toFloat()) }

        Scaffold(
            topBar = {
                TopAppBar(title = { Text(stringResource(R.string.widget_configure_title)) })
            },
            bottomBar = {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = ::finish) {
                            Text(stringResource(android.R.string.cancel))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = { saveAndFinish(selectedTagId, showHeader, opacity.toInt()) }) {
                            Text(stringResource(android.R.string.ok))
                        }
                    }
                }
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.widget_show_header)) },
                        trailingContent = {
                            Switch(checked = showHeader, onCheckedChange = { showHeader = it })
                        },
                        modifier = Modifier.clickable { showHeader = !showHeader }
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.widget_opacity),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "${opacity.toInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Slider(
                            value = opacity,
                            onValueChange = { opacity = it },
                            valueRange = 35f..100f
                        )
                    }
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.widget_source_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
                items(options, key = { it.first }) { (id, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTagId = id }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedTagId == id, onClick = null)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(text = label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }

    private fun saveAndFinish(tagId: Int, showHeader: Boolean, opacity: Int) {
        HailData.setWidgetConfig(appWidgetId, tagId, showHeader, opacity)
        val manager = AppWidgetManager.getInstance(this)
        HailAppWidgetProvider.updateAppWidget(this, manager, appWidgetId)
        @Suppress("DEPRECATION")
        manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_grid)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }
}

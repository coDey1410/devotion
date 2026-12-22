package com.bibletounlock.app.ui.apps

import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.bibletounlock.app.R
import com.bibletounlock.app.ui.home.durationText
import com.bibletounlock.app.ui.settings.RowText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decorative: always shown next to the app's name. */
@Composable
fun AppIcon(packageName: String, modifier: Modifier = Modifier) {
    val packages = LocalContext.current.packageManager
    val icon by produceState<ImageBitmap?>(null, packageName) {
        value = withContext(Dispatchers.IO) {
            try {
                packages.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap()
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
    }
    Box(modifier.size(40.dp)) {
        icon?.let { Image(it, contentDescription = null, Modifier.size(40.dp)) }
    }
}

@Composable
fun AppSearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        label = { Text(stringResource(R.string.shell_apps_search)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Default.Close, stringResource(R.string.shell_apps_search_clear))
                }
            }
        },
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
    )
}

/** [apps] is null while loading. */
fun LazyListScope.appChoices(
    apps: List<RankedApp>?,
    query: String,
    selected: Collection<String>,
    onToggle: (RankedApp) -> Unit,
) {
    val matches = apps?.let { filterApps(it, query) }
    when {
        matches == null -> item { Text(stringResource(R.string.shell_loading), Modifier.padding(vertical = 16.dp)) }
        matches.isEmpty() -> item {
            val message = if (apps.isEmpty()) R.string.shell_apps_none else R.string.shell_apps_no_match
            Text(stringResource(message), Modifier.padding(vertical = 16.dp))
        }
        else -> items(matches, key = { it.packageName }) { app ->
            AppChoiceRow(app, app.packageName in selected) { onToggle(app) }
        }
    }
}

@Composable
private fun AppChoiceRow(app: RankedApp, checked: Boolean, onToggle: () -> Unit) {
    val usage = if (app.weekMillis > 0) {
        stringResource(R.string.shell_apps_usage, LocalResources.current.durationText(app.weekMillis / 1000))
    } else {
        null
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app.packageName)
        Spacer(Modifier.width(16.dp))
        RowText(app.label, usage, Modifier.weight(1f))
        Checkbox(checked = checked, onCheckedChange = null)
    }
}

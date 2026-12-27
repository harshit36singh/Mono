package com.mono.launcher.ui.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mono.launcher.data.AppEntry
import com.mono.launcher.ui.common.PrimaryButton
import com.mono.launcher.ui.common.RoundCheck
import com.mono.launcher.ui.common.TextAction

/** Shown the first time focus is started with no apps chosen, since it would otherwise hide nothing. */
@Composable
fun FocusSetupScreen(
    allApps: List<AppEntry>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    // One row per package: focus hides an app in every profile.
    val apps = remember(allApps) { allApps.distinctBy { it.packageName } }
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 24.dp),
    ) {
        Text("What pulls you away?", fontSize = 28.sp, fontWeight = FontWeight.Light)
        Text(
            "These apps and their notifications disappear from Mono while focus is on. You can change them later in Settings.",
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = c.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(apps, key = { it.packageName }) { app ->
                val on = app.packageName in selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .toggleable(on, role = Role.Checkbox) { onToggle(app.packageName) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundCheck(on)
                    Spacer(Modifier.width(16.dp))
                    Text(app.displayLabel, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        PrimaryButton("Start focus", onStart, Modifier.fillMaxWidth().padding(top = 16.dp), enabled = selected.isNotEmpty())
        TextAction("Not now", onCancel, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

package com.example.sonic.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.sonic.core.AppSpecificOverride
import com.example.sonic.core.AutomationProfile
import com.example.sonic.core.DetectionMode
import com.example.sonic.core.InstalledAppInfo
import com.example.sonic.core.OptimizationMode
import com.example.sonic.ui.components.JsonTransferDialog
import com.example.sonic.ui.components.SonicCard
import com.example.sonic.ui.components.SonicOutlinedButton
import com.example.sonic.ui.components.SonicPrimaryButton
import com.example.sonic.ui.components.SonicSectionHeader
import com.example.ui.theme.LocalStudioThemeConfig
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfilesAndAppsScreen(
  profiles: List<AutomationProfile>,
  activeProfile: AutomationProfile?,
  installedApps: List<InstalledAppInfo>,
  onSelectProfile: (String) -> Unit,
  onCreateProfile: (String, String) -> Unit,
  onUpdateProfile: (AutomationProfile) -> Unit,
  onDuplicateProfile: (AutomationProfile) -> Unit,
  onDeleteProfile: (AutomationProfile) -> Unit,
  onToggleTargetApp: (String) -> Unit,
  onUpsertAppOverride: (AppSpecificOverride) -> Unit,
  onExportJson: suspend () -> String,
  onImportJson: (String) -> Unit,
  onRefreshApps: () -> Unit
) {
  val studio = LocalStudioThemeConfig.current
  val scope = rememberCoroutineScope()

  var searchQuery by remember { mutableStateOf("") }
  var selectedFolder by remember { mutableStateOf("All") }
  var showCreateDialog by remember { mutableStateOf(false) }
  var renameTarget by remember { mutableStateOf<AutomationProfile?>(null) }
  var jsonDialogPayload by remember { mutableStateOf<String?>(null) }
  var appSearchQuery by remember { mutableStateOf("") }
  var overrideTargetApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

  val folders = remember(profiles) { listOf("All") + profiles.map { it.folder }.distinct().sorted() }
  val filteredProfiles = remember(profiles, searchQuery, selectedFolder) {
    profiles.filter { p ->
      (selectedFolder == "All" || p.folder == selectedFolder) &&
        (searchQuery.isBlank() || p.name.contains(searchQuery, true) || p.description.contains(searchQuery, true))
    }
  }
  val filteredApps = remember(installedApps, appSearchQuery) {
    installedApps.filter {
      appSearchQuery.isBlank() || it.appName.contains(appSearchQuery, true) || it.packageName.contains(appSearchQuery, true)
    }.take(40)
  }

  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(studio.screenPaddingDp.dp),
      verticalArrangement = Arrangement.spacedBy(studio.cardSpacingDp.dp)
    ) {
      item {
        SonicCard {
          SonicSectionHeader("Automation Profiles", "Unlimited profiles, folders, templates & backup", Icons.Default.Folder)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SonicPrimaryButton("New Profile", { showCreateDialog = true }, modifier = Modifier.weight(1f), icon = Icons.Default.Add, testTag = "new_profile_btn")
            SonicOutlinedButton("Backup / Restore", {
              scope.launch { jsonDialogPayload = onExportJson() }
            }, modifier = Modifier.weight(1f), icon = Icons.Default.Upload, testTag = "backup_profiles_btn")
          }
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Search profiles & templates") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            folders.forEach { folder ->
              FilterChip(
                selected = selectedFolder == folder,
                onClick = { selectedFolder = folder },
                label = { Text(folder) }
              )
            }
          }
        }
      }

      items(filteredProfiles, key = { it.id }) { profile ->
        val isSelected = profile.id == activeProfile?.id
        SonicCard(onClick = { onSelectProfile(profile.id) }) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(profile.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (isSelected) {
                  Text("ACTIVE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                }
                if (profile.isTemplate) {
                  Text("TEMPLATE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
              }
              Text(
                "${profile.folder} • ${profile.detectionMode.displayName} • ${profile.ocrIntervalMs}ms • Apps: ${profile.targetPackages.size}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              if (profile.description.isNotBlank()) {
                Text(profile.description, style = MaterialTheme.typography.bodyMedium)
              }
            }
            Switch(
              checked = profile.enabled,
              onCheckedChange = { onUpdateProfile(profile.copy(enabled = it)) }
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { renameTarget = profile }) {
              Icon(Icons.Default.Edit, contentDescription = "Rename profile")
            }
            IconButton(onClick = { onDuplicateProfile(profile) }) {
              Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate profile")
            }
            IconButton(onClick = { onDeleteProfile(profile) }) {
              Icon(Icons.Default.Delete, contentDescription = "Delete profile")
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { onSelectProfile(profile.id) }) {
              Text(if (isSelected) "Selected" else "Activate")
            }
          }
        }
      }

      // Module 8: Application Selector for Active Profile
      item {
        SonicCard {
          SonicSectionHeader(
            title = "Application Selector",
            subtitle = activeProfile?.let { "Target apps for '${it.name}' (${it.targetPackages.size} selected)" } ?: "Select a profile above",
            icon = Icons.Default.Apps,
            trailing = {
              TextButton(onClick = onRefreshApps) { Text("Refresh") }
            }
          )
          Text(
            "Automation runs ONLY when an explicitly selected app is in the foreground, and stops immediately when you leave it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          OutlinedTextField(
            value = appSearchQuery,
            onValueChange = { appSearchQuery = it },
            label = { Text("Filter installed apps by name or package") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          if (filteredApps.isEmpty()) {
            Text("No matching launchable apps found.", style = MaterialTheme.typography.bodyMedium)
          } else {
            filteredApps.forEach { appInfo ->
              val checked = activeProfile?.targetPackages?.contains(appInfo.packageName) == true
              val hasOverride = activeProfile?.appOverrides?.any { it.packageName == appInfo.packageName } == true
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Checkbox(checked = checked, onCheckedChange = { onToggleTargetApp(appInfo.packageName) })
                Column(modifier = Modifier.weight(1f)) {
                  Text(appInfo.appName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                  Text(
                    appInfo.packageName + if (hasOverride) " (Custom Override)" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
                if (checked) {
                  TextButton(onClick = { overrideTargetApp = appInfo }) {
                    Text("Tune")
                  }
                }
              }
            }
          }
        }
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }

  if (showCreateDialog) {
    var name by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("Custom") }
    AlertDialog(
      onDismissRequest = { showCreateDialog = false },
      title = { Text("Create Automation Profile") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Profile Name") }, singleLine = true)
          OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text("Folder") }, singleLine = true)
        }
      },
      confirmButton = {
        Button(onClick = {
          onCreateProfile(name, folder)
          showCreateDialog = false
        }) { Text("Create") }
      },
      dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
    )
  }

  renameTarget?.let { target ->
    var newName by remember(target.id) { mutableStateOf(target.name) }
    var newFolder by remember(target.id) { mutableStateOf(target.folder) }
    AlertDialog(
      onDismissRequest = { renameTarget = null },
      title = { Text("Edit Profile Info") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Name") }, singleLine = true)
          OutlinedTextField(value = newFolder, onValueChange = { newFolder = it }, label = { Text("Folder") }, singleLine = true)
        }
      },
      confirmButton = {
        Button(onClick = {
          onUpdateProfile(target.copy(name = newName.ifBlank { target.name }, folder = newFolder.ifBlank { target.folder }))
          renameTarget = null
        }) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
    )
  }

  overrideTargetApp?.let { appInfo ->
    val existing = activeProfile?.appOverrides?.firstOrNull { it.packageName == appInfo.packageName }
    var customMs by remember { mutableStateOf((existing?.customOcrIntervalMs ?: activeProfile?.ocrIntervalMs ?: 250L).toString()) }
    var mode by remember { mutableStateOf(existing?.customDetectionMode ?: activeProfile?.detectionMode ?: DetectionMode.HYBRID) }
    var opt by remember { mutableStateOf(existing?.customOptimizationMode ?: activeProfile?.optimizationMode ?: OptimizationMode.SMART_AUTO) }
    AlertDialog(
      onDismissRequest = { overrideTargetApp = null },
      title = { Text("Per-App Settings: ${appInfo.appName}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = customMs,
            onValueChange = { customMs = it.filter { ch -> ch.isDigit() } },
            label = { Text("App OCR Interval (10-2000ms)") },
            singleLine = true
          )
          Text("Detection Mode", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DetectionMode.entries.forEach { m ->
              FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.shortName) })
            }
          }
          Text("Resource Mode", style = MaterialTheme.typography.labelMedium)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OptimizationMode.entries.forEach { o ->
              FilterChip(selected = opt == o, onClick = { opt = o }, label = { Text(o.displayName) })
            }
          }
        }
      },
      confirmButton = {
        Button(onClick = {
          onUpsertAppOverride(
            AppSpecificOverride(
              packageName = appInfo.packageName,
              enabled = true,
              customOcrIntervalMs = (customMs.toLongOrNull() ?: 250L).coerceIn(10L, 2000L),
              customDetectionMode = mode,
              customOptimizationMode = opt
            )
          )
          overrideTargetApp = null
        }) { Text("Apply Override") }
      },
      dismissButton = { TextButton(onClick = { overrideTargetApp = null }) { Text("Cancel") } }
    )
  }

  jsonDialogPayload?.let { payload ->
    JsonTransferDialog(
      title = "Profiles Backup & Import",
      initialJson = payload,
      onDismiss = { jsonDialogPayload = null },
      onImport = onImportJson
    )
  }
}

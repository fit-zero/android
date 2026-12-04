package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.signOut
import com.example.data.model.DeviceFileItem
import com.example.data.model.FileFilterCategory
import com.example.data.model.FileSortOption
import com.example.ui.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DeviceHubScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    var selectedSubTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            SegmentedButton(
                selected = selectedSubTab == 0,
                onClick = { selectedSubTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 3),
                icon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                modifier = Modifier.testTag("subtab_files")
            ) {
                Text("จัดการไฟล์")
            }
            SegmentedButton(
                selected = selectedSubTab == 1,
                onClick = { selectedSubTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 3),
                icon = { Icon(Icons.Default.Apps, contentDescription = null) },
                modifier = Modifier.testTag("subtab_apps")
            ) {
                Text("เปิดแอป")
            }
            SegmentedButton(
                selected = selectedSubTab == 2,
                onClick = { selectedSubTab = 2 },
                shape = SegmentedButtonDefaults.itemShape(2, 3),
                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                modifier = Modifier.testTag("subtab_settings")
            ) {
                Text("ตั้งค่า")
            }
        }

        when (selectedSubTab) {
            0 -> FileManagerSection(viewModel)
            1 -> AppLauncherSection(viewModel)
            else -> SettingsAndAlertsSection(viewModel)
        }
    }
}

@Composable
private fun FileManagerSection(viewModel: MainViewModel) {
    val context = LocalContext.current
    val files by viewModel.sortedFiles.collectAsStateWithLifecycle()
    val sortOption by viewModel.fileSortOption.collectAsStateWithLifecycle()
    val filterCategory by viewModel.fileFilterCategory.collectAsStateWithLifecycle()
    val searchQuery by viewModel.fileSearchQuery.collectAsStateWithLifecycle()
    val filePreview by viewModel.filePreviewContent.collectAsStateWithLifecycle()

    var sortMenuExpanded by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            viewModel.onFolderSelected(treeUri)
        }
    }

    val anyFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            viewModel.addPickedFile(uri)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { folderPickerLauncher.launch(null) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("pick_folder_button")
            ) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("เลือกโฟลเดอร์")
            }
            OutlinedButton(
                onClick = { anyFilePickerLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("pick_any_file_button")
            ) {
                Icon(Icons.Default.InsertDriveFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("เปิดไฟล์ทุกชนิด")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.setFileSearchQuery(it) },
                placeholder = { Text("ค้นหาชื่อไฟล์...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Box {
                OutlinedButton(
                    onClick = { sortMenuExpanded = true },
                    modifier = Modifier.testTag("sort_files_button")
                ) {
                    Icon(Icons.Default.Sort, contentDescription = "เรียงลำดับไฟล์")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("เรียง")
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    FileSortOption.entries.forEach { opt ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (opt == sortOption) "✓ ${opt.labelTh}" else opt.labelTh,
                                    color = if (opt == sortOption) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                viewModel.setFileSortOption(opt)
                                sortMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FileFilterCategory.entries.forEach { cat ->
                FilterChip(
                    selected = filterCategory == cat,
                    onClick = { viewModel.setFileFilterCategory(cat) },
                    label = { Text(cat.labelTh) }
                )
            }
        }

        Text(
            text = "เรียงตาม: ${sortOption.labelTh} • พบ ${files.size} รายการ",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        if (files.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text("ยังไม่ได้เลือกโฟลเดอร์หรือไฟล์", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "กด \"เลือกโฟลเดอร์\" (เช่น โฟลเดอร์ดาวน์โหลด หรือเอกสาร) เพื่อจัดการและเรียงลำดับตามขนาดหรือวันที่แก้ไข หรือกด \"เปิดไฟล์ทุกชนิด\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(files, key = { it.uriString }) { file ->
                    DeviceFileRow(
                        file = file,
                        onOpen = { viewModel.openDeviceFile(file) },
                        onSummarize = { viewModel.summarizeLocalFileWithAi(file) }
                    )
                }
            }
        }
    }

    if (filePreview != null) {
        val (name, summary) = filePreview!!
        AlertDialog(
            onDismissRequest = { viewModel.dismissFilePreview() },
            title = { Text("สรุปไฟล์: $name") },
            text = { Text(summary, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissFilePreview() }) {
                    Text("ปิด")
                }
            }
        )
    }
}

@Composable
private fun DeviceFileRow(
    file: DeviceFileItem,
    onOpen: () -> Unit,
    onSummarize: () -> Unit
) {
    val icon = when (file.category) {
        FileFilterCategory.IMAGES -> Icons.Default.Image
        FileFilterCategory.AUDIO -> Icons.Default.AudioFile
        FileFilterCategory.VIDEO -> Icons.Default.VideoFile
        FileFilterCategory.DOCS -> Icons.Default.Description
        else -> if (file.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatFileSize(file.sizeBytes)} • แก้ไข ${formatFileDate(file.lastModifiedMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (file.category == FileFilterCategory.DOCS && !file.isDirectory) {
                IconButton(onClick = onSummarize) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "สรุปเนื้อหาไฟล์ด้วยเอไอ",
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }
            IconButton(onClick = onOpen) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "เปิดไฟล์",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun AppLauncherSection(viewModel: MainViewModel) {
    val apps by viewModel.installedApps.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }

    val filtered = remember(apps, query) {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) apps
        else apps.filter {
            it.label.lowercase(Locale.ROOT).contains(q) ||
                it.packageName.lowercase(Locale.ROOT).contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("ค้นหาแอปบนโทรศัพท์ (${apps.size} แอป)...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
                .testTag("app_launcher_search")
        )

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 92.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(filtered, key = { it.packageName }) { app ->
                val iconBitmap = remember(app.packageName) {
                    try {
                        app.icon?.toBitmap(width = 96, height = 96)?.asImageBitmap()
                    } catch (_: Exception) {
                        null
                    }
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.launchInstalledApp(app) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = app.label,
                                modifier = Modifier.size(44.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Apps,
                                contentDescription = app.label,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsAndAlertsSection(viewModel: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val backupStatus by viewModel.backupStatusMessage.collectAsStateWithLifecycle()

    var notifyTasks by remember(prefs) { mutableStateOf(prefs.notifyTasks) }
    var notifyNews by remember(prefs) { mutableStateOf(prefs.notifyNews) }
    var notifyComms by remember(prefs) { mutableStateOf(prefs.notifyComms) }
    var notifyBackup by remember(prefs) { mutableStateOf(prefs.notifyBackup) }
    var quietStart by remember(prefs) { mutableStateOf(prefs.quietStartHour.toString()) }
    var quietEnd by remember(prefs) { mutableStateOf(prefs.quietEndHour.toString()) }

    var lineToken by remember(prefs) { mutableStateOf(prefs.lineChannelToken) }
    var lineUserId by remember(prefs) { mutableStateOf(prefs.lineTargetUserId) }
    var fbToken by remember(prefs) { mutableStateOf(prefs.fbPageToken) }
    var fbRecipient by remember(prefs) { mutableStateOf(prefs.fbRecipientId) }
    var emailWebhook by remember(prefs) { mutableStateOf(prefs.emailWebhookUrl) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.sendTestNotification()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("โหมดการทำงาน & คลาวด์สำรองอัตโนมัติ", style = MaterialTheme.typography.titleMedium)

                    SettingSwitchRow(
                        label = "สำรองข้อมูลอัตโนมัติบนคลาวด์",
                        checked = prefs.cloudAutoBackup,
                        onCheckedChange = { viewModel.toggleCloudAutoBackup(it) }
                    )
                    Text(
                        text = backupStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Button(
                        onClick = { viewModel.triggerManualCloudBackup() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ซิงค์สำรองข้อมูลทันที")
                    }

                    SettingSwitchRow(
                        label = "โหมดออฟไลน์ (ใช้คำสั่งพื้นฐานในเครื่อง)",
                        checked = prefs.offlineModeManual,
                        onCheckedChange = { viewModel.toggleOfflineMode(it) }
                    )
                    SettingSwitchRow(
                        label = "ธีมสีเข้ม",
                        checked = prefs.darkTheme,
                        onCheckedChange = { viewModel.toggleDarkTheme(it) }
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("การแจ้งเตือนแบบเรียลไทม์", style = MaterialTheme.typography.titleMedium)
                    SettingSwitchRow("แจ้งเตือนงานรายวัน", notifyTasks) { notifyTasks = it }
                    SettingSwitchRow("แจ้งเตือนข่าวล่าสุด", notifyNews) { notifyNews = it }
                    SettingSwitchRow("แจ้งเตือนสรุปแชท & อีเมล", notifyComms) { notifyComms = it }
                    SettingSwitchRow("แจ้งเตือนสถานะสำรองคลาวด์", notifyBackup) { notifyBackup = it }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = quietStart,
                            onValueChange = { quietStart = it.filter { c -> c.isDigit() }.take(2) },
                            label = { Text("งดแจ้งเตือน (เริ่ม ชม.)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = quietEnd,
                            onValueChange = { quietEnd = it.filter { c -> c.isDigit() }.take(2) },
                            label = { Text("ถึง (ชม.)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.saveNotificationSettings(
                                    notifyTasks,
                                    notifyNews,
                                    notifyComms,
                                    notifyBackup,
                                    quietStart.toIntOrNull() ?: 22,
                                    quietEnd.toIntOrNull() ?: 7
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("บันทึกแจ้งเตือน")
                        }
                        OutlinedButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.sendTestNotification()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("ทดสอบแจ้งเตือน")
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("เชื่อมต่อเอพีไอแชทและอีเมล", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = lineToken,
                        onValueChange = { lineToken = it },
                        label = { Text("โทเค็นช่องทางไลน์") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lineUserId,
                        onValueChange = { lineUserId = it },
                        label = { Text("รหัสผู้ใช้หรือกลุ่มไลน์") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fbToken,
                        onValueChange = { fbToken = it },
                        label = { Text("โทเค็นเพจเฟซบุ๊ก / เมสเซนเจอร์") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fbRecipient,
                        onValueChange = { fbRecipient = it },
                        label = { Text("รหัสผู้รับเมสเซนเจอร์") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = emailWebhook,
                        onValueChange = { emailWebhook = it },
                        label = { Text("ลิงก์เว็บฮุกอีเมล (ไม่บังคับ)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.saveCommsApiConfig(
                                lineToken = lineToken,
                                lineTargetUserId = lineUserId,
                                fbPageToken = fbToken,
                                fbRecipientId = fbRecipient,
                                emailFrom = "",
                                emailWebhookUrl = emailWebhook
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("บันทึกการเชื่อมต่อเอพีไอ")
                    }
                }
            }
        }

        item {
            val user = Firebase.auth.currentUser
            OutlinedButton(
                onClick = {
                    signOut(credentialManager, scope)
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("ออกจากระบบ (${user?.email ?: "บัญชีกูเกิล"})")
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 ไบต์"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f กิกะไบต์", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f เมกะไบต์", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f กิโลไบต์", kb)
        else -> "$bytes ไบต์"
    }
}

private fun formatFileDate(epochMs: Long): String {
    if (epochMs <= 0L) return "-"
    return SimpleDateFormat("dd/MM/yy HH:mm", Locale("th", "TH")).format(Date(epochMs))
}

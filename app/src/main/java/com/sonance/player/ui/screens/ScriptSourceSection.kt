package com.sonance.player.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sonance.player.SonanceViewModel
import com.sonance.player.data.LibraryTab
import com.sonance.player.data.SidecarAssetResolver
import com.sonance.player.data.script.ScriptTier
import com.sonance.player.ui.components.PillButton
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.LocalSkin
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 隐藏的「脚本音源」设置区块（仅 10 连击署名解锁后可见）。
 *
 * 流程：打开开关 → 导入作者提供的 `.jsx` 加密容器 → 进入专属脚本在线音乐页。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScriptSourceSection(vm: SonanceViewModel) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val enabled = vm.scriptSourceEnabled
    val record = vm.scriptRecord
    var fileAccessGranted by remember { mutableStateOf(hasScriptFileAccess(context)) }

    val picking = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importScriptFromUri(uri)
    }
    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        fileAccessGranted = hasScriptFileAccess(context)
        if (granted) {
            vm.refreshScriptLocalFiles()
        } else {
            Toast.makeText(context, "未授予文件读取权限，无法读取本机 .jsx 脚本", Toast.LENGTH_SHORT).show()
        }
    }
    val allFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        fileAccessGranted = hasScriptFileAccess(context)
        if (fileAccessGranted) vm.refreshScriptLocalFiles()
    }

    fun launchSystemPicker() {
        runCatching { picking.launch(arrayOf("*/*")) }.onFailure {
            Toast.makeText(context, "找不到系统文件选择器", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestFileAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                allFilesLauncher.launch(SidecarAssetResolver.createAllFilesAccessIntent(context))
            }.onFailure {
                Toast.makeText(context, "找不到系统权限设置页，请在系统设置中授予「所有文件访问权限」", Toast.LENGTH_LONG).show()
            }
        } else {
            runCatching {
                legacyPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }.onFailure {
                Toast.makeText(context, "无法申请文件读取权限", Toast.LENGTH_SHORT).show()
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                fileAccessGranted = hasScriptFileAccess(context)
                if (enabled && fileAccessGranted) vm.refreshScriptLocalFiles()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(enabled, fileAccessGranted) {
        if (enabled && fileAccessGranted) vm.refreshScriptLocalFiles()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(skin.surface)
            .border(1.dp, skin.accent.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(skin.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = SonanceIcons.Layers,
                    contentDescription = null,
                    tint = skin.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "脚本音源",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.text
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "隐藏",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(skin.accent.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "导入加密音源容器（.jsx），解锁独立脚本在线乐库",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            Switch(
                checked = enabled,
                onCheckedChange = { vm.changeScriptSourceEnabled(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = skin.onAccent,
                    checkedTrackColor = skin.accent,
                    checkedBorderColor = skin.accent
                )
            )
        }

        if (!enabled) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "打开开关后才能导入脚本文件。",
                style = MaterialTheme.typography.bodySmall,
                color = skin.textMuted
            )
            return@Column
        }

        if (!fileAccessGranted) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(skin.accent.copy(alpha = 0.10f))
                    .clickable { requestFileAccess() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "需要文件访问权限",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.accent
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "授予后才能读取本机下载的 .jsx 脚本文件",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textMuted
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "去授权",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(skin.surface2)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (record == null) {
                Text(
                    text = if (vm.scriptImporting) "正在校验并导入脚本…" else "尚未导入脚本 · 请选择作者提供的 .jsx 文件",
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.textDim
                )
            } else {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = record.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = skin.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (record.isTicket) "按次授权" else "主文件",
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.accent
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    val metaParts = buildList {
                        add("处理器 ${record.actions.size} 项")
                        if (record.expMs > 0L) {
                            val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                                .format(Date(record.expMs))
                            add("有效期至 $date")
                        } else {
                            add("永不过期")
                        }
                        if (record.isTicket) add("剩余 ${record.uses} 次")
                    }
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textMuted
                    )
                }
            }
        }

        val errText = vm.scriptImportError ?: vm.scriptRestoreError
        if (!errText.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(skin.danger.copy(alpha = 0.10f))
                    .clickable {
                        if (vm.scriptImportError != null) vm.dismissScriptImportError() else vm.dismissScriptRestoreError()
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = errText,
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.danger,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "知道了",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = skin.danger
                )
            }
        }

        if (fileAccessGranted) {
            when {
                vm.scriptLocalFiles.isNotEmpty() -> {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "本机脚本文件（${vm.scriptLocalFiles.size}）",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = skin.textDim,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (vm.scriptLocalScanning) "扫描中…" else "重新扫描",
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = !vm.scriptLocalScanning) { vm.refreshScriptLocalFiles() }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        vm.scriptLocalFiles.take(6).forEach { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(skin.surface2)
                                    .clickable(enabled = !vm.scriptImporting) { vm.importScriptFromFile(file) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = skin.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    val meta = listOf(
                                        file.parentFile?.name ?: "本机",
                                        formatScriptFileSize(file.length()),
                                        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(file.lastModified()))
                                    ).joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = skin.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "导入",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = skin.accent
                                )
                            }
                        }
                    }
                }
                vm.scriptLocalScanning -> {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = skin.accent
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "正在扫描本机 .jsx 脚本文件…",
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.textMuted
                        )
                    }
                }
                vm.scriptLocalScanned -> {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "未在 Download / Documents 等目录找到 .jsx 脚本",
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.textMuted,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "重新扫描",
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { vm.refreshScriptLocalFiles() }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PillButton(
                label = if (vm.scriptImporting) "正在校验…" else if (record == null) "选择 .jsx 脚本" else "更换脚本文件",
                enabled = !vm.scriptImporting,
                filled = record == null,
                compact = true,
                onClick = {
                    if (fileAccessGranted) {
                        vm.refreshScriptLocalFiles()
                        launchSystemPicker()
                    } else {
                        requestFileAccess()
                    }
                }
            )
            if (record != null) {
                PillButton(
                    label = "进入专属乐库",
                    enabled = !vm.scriptImporting,
                    filled = true,
                    compact = true,
                    onClick = {
                        vm.enterScriptOnline()
                        vm.selectTab(LibraryTab.ONLINE)
                    }
                )
            }
            if (vm.scriptImporting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = skin.accent
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = if (fileAccessGranted) "也可直接从本机列表点选导入" else "或从系统文件选择器选择（无需授权）",
            style = MaterialTheme.typography.labelSmall,
            color = skin.accent,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable {
                    vm.refreshScriptLocalFiles()
                    launchSystemPicker()
                }
                .padding(horizontal = 4.dp, vertical = 4.dp)
        )

        if (record != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "移除当前脚本",
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { vm.removeScriptSource() }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "优先音质",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = skin.textDim
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ScriptTier.entries.forEach { tier ->
                val selected = vm.scriptQuality == tier.id
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) skin.accent.copy(alpha = 0.16f) else skin.surface2)
                        .border(
                            1.dp,
                            if (selected) skin.accent.copy(alpha = 0.7f) else skin.border,
                            CircleShape
                        )
                        .clickable { vm.changeScriptQuality(tier.id) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = tier.title,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) skin.accent else skin.textDim
                    )
                }
            }
        }
    }
}

private fun hasScriptFileAccess(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

private fun formatScriptFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / 1024f / 1024f)
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
    else -> "$bytes B"
}

// Copyright (c) 2026 Fancy (zyfzsi) <https://github.com/zyfzsi/NinebotDash>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

package com.zyfzsi.ninebotdash.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.zyfzsi.ninebotdash.ble.NinebotRootCredentialImporter
import com.zyfzsi.ninebotdash.ble.NinebotRootImportException
import com.zyfzsi.ninebotdash.core.ble.NinebotBLEConnectionState
import com.zyfzsi.ninebotdash.core.ble.NinebotBLECredentialParser
import com.zyfzsi.ninebotdash.core.ble.NinebotBLECredentials
import com.zyfzsi.ninebotdash.core.ble.NinebotBLEProtocolKind
import com.zyfzsi.ninebotdash.core.ble.NinebotPowerDecodingMode
import com.zyfzsi.ninebotdash.core.ble.NinebotRegisterSpec
import com.zyfzsi.ninebotdash.core.ble.NinebotTFTProjectionMode
import com.zyfzsi.ninebotdash.core.ble.NinebotVehicleProfile
import com.zyfzsi.ninebotdash.service.DashboardUiState
import java.util.Locale

private const val CREDENTIAL_GUIDE_URL = "https://github.com/liberty322/NinebotKey"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BleSettingsSheet(
    state: DashboardUiState,
    onDismiss: () -> Unit,
    onToggleBle: () -> Unit,
    onPreferBleChange: (Boolean) -> Unit,
    onBleProjectionTriggerChange: (Boolean) -> Unit,
    onBleProjectionModeChange: (NinebotTFTProjectionMode) -> Unit,
    onManualTftStart: () -> Unit,
    onManualTftStop: () -> Unit,
    onSaveCredentials: (NinebotBLECredentials) -> Unit,
    onClearCredentials: () -> Unit,
    onUpdateProfile: (NinebotVehicleProfile) -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var snInput by remember(state.bleCredentials) { mutableStateOf(state.bleCredentials?.sn ?: "") }
    var credInput by remember { mutableStateOf("") }
    var selectedMac by remember(state.bleCredentials) { mutableStateOf(state.bleCredentials?.preferredDeviceAddress) }
    var selectedDeviceName by remember(state.bleCredentials) { mutableStateOf(state.bleCredentials?.preferredDeviceName) }
    var rootImportedSn by remember { mutableStateOf<String?>(null) }
    var readingRootCredentials by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackError by remember { mutableStateOf(false) }

    fun forgetImportedKey() {
        if (rootImportedSn == null) return
        rootImportedSn = null
        credInput = ""
        feedback = null
    }

    var showScannerDialog by remember { mutableStateOf(false) }
    var showCredentialGuideDialog by remember { mutableStateOf(false) }
    var copiedGuideUrl by remember { mutableStateOf(false) }
    var showAdvancedBoards by remember { mutableStateOf(false) }
    var showUsageGuide by remember { mutableStateOf(false) }

    var bleHex by remember(state.vehicleProfile) { mutableStateOf(String.format(Locale.US, "%02X", state.vehicleProfile.bleBoard)) }
    var disHex by remember(state.vehicleProfile) { mutableStateOf(String.format(Locale.US, "%02X", state.vehicleProfile.disBoard)) }
    var vcuHex by remember(state.vehicleProfile) { mutableStateOf(String.format(Locale.US, "%02X", state.vehicleProfile.vcuBoard)) }
    var tftHex by remember(state.vehicleProfile) { mutableStateOf(String.format(Locale.US, "%02X", state.vehicleProfile.tftBoard)) }
    var voltBoardHex by remember(state.vehicleProfile) { mutableStateOf(String.format(Locale.US, "%02X", state.vehicleProfile.voltageReg.board)) }
    var voltRegHex by remember(state.vehicleProfile) { mutableStateOf(String.format(Locale.US, "%02X", state.vehicleProfile.voltageReg.register)) }
    var autoProbeVoltage by remember(state.vehicleProfile) { mutableStateOf(state.vehicleProfile.autoProbeVoltageRegister) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = DashColors.BgObsidian
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "九号蓝牙连接",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )

            // Status & priority card
            DashCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(state.bleState.statusText, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            if (state.hasEverConnectedBle && state.bleProjectionTriggerEnabled) {
                                "数据读取 + 自动开屏，绝不控车"
                            } else {
                                "仅读取车辆数据，绝不控车"
                            },
                            color = DashColors.TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Button(
                        onClick = onToggleBle,
                        enabled = state.hasValidBleCredentials || state.isBleActive,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isBleActive) DashColors.Red else DashColors.Cyan,
                            contentColor = if (state.isBleActive) Color.White else Color.Black
                        )
                    ) {
                        Text(if (state.isBleActive) "断开" else "连接车辆", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("优先使用车辆蓝牙数据（断连自动改用手机测速）", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Switch(checked = state.preferBleTelemetry, onCheckedChange = onPreferBleChange)
                }
                state.bleCredentials?.let { c ->
                    Spacer(Modifier.height(6.dp))
                    val keyInvalidMsg = (state.bleState as? NinebotBLEConnectionState.KeyInvalid)?.message
                    Text(
                        if (keyInvalidMsg != null) {
                            "SN：${c.normalizedSN} · $keyInvalidMsg"
                        } else {
                            "SN：${c.normalizedSN} · ${c.authorizationStatusSummary()} · 已加密保存在本机"
                        },
                        color = if (keyInvalidMsg != null) DashColors.Red else DashColors.Green,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Experimental whitelisted TFT projection trigger (0x23:0x71) — unlocked only after first successful BLE connection
            if (state.hasEverConnectedBle) {
            DashCard {
                Text("实验功能：自动唤醒仪表投屏", color = DashColors.Cyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("投屏时自动开启仪表画面", color = Color.White, fontSize = 13.5.sp)
                        Text(
                            "免开官方 App：开始投屏时自动唤醒仪表，仪表退出时自动停止投屏；停止投屏后保留蓝牙连接",
                            color = DashColors.TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Switch(checked = state.bleProjectionTriggerEnabled, onCheckedChange = onBleProjectionTriggerChange)
                }
                AnimatedVisibility(visible = state.bleProjectionTriggerEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            NinebotTFTProjectionMode.entries.forEach { mode ->
                                val selected = state.bleProjectionMode == mode
                                OutlinedButton(
                                    onClick = { onBleProjectionModeChange(mode) },
                                    modifier = Modifier.weight(1f),
                                    border = BorderStroke(1.dp, if (selected) DashColors.Cyan else DashColors.CardBorder)
                                ) {
                                    Text(
                                        mode.shortName,
                                        color = if (selected) DashColors.Cyan else Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                        Text(
                            "当前状态：${state.tftProjectionState.statusText}",
                            color = if (state.tftProjectionState.isActiveOrStarting) DashColors.Cyan else DashColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        if (state.bleState.isConnected) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = onManualTftStart,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = DashColors.Cyan, contentColor = Color.Black)
                                ) {
                                    Text("手动测试开屏", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = onManualTftStop,
                                    modifier = Modifier.weight(1f),
                                    border = BorderStroke(1.dp, DashColors.Amber.copy(alpha = 0.7f))
                                ) {
                                    Text("手动退出投屏", color = DashColors.Amber, fontSize = 12.sp)
                                }
                            }
                        }
                        Text(
                            "仅用于自动开启或退出仪表投屏界面，绝不触碰任何车辆控制设置。",
                            color = DashColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
            }

            // Credentials input card
            DashCard {
                Text("车辆 SN 与离线凭证（仅加密存于本机）", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = snInput,
                    onValueChange = {
                        val nextSn = it.uppercase(Locale.US)
                        if (nextSn.trim() != snInput.trim()) {
                            selectedMac = null
                            selectedDeviceName = null
                            forgetImportedKey()
                        }
                        snInput = nextSn
                    },
                    enabled = !readingRootCredentials,
                    label = { Text("车辆 SN（14 位车架号 / 蓝牙名）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        onStartScan()
                        showScannerDialog = true
                    },
                    enabled = !readingRootCredentials,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("扫描附近九号车辆自动填入 SN", color = DashColors.Cyan)
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        readingRootCredentials = true
                        feedback = null
                        coroutineScope.launch {
                            try {
                                val credentials = NinebotRootCredentialImporter.read(context.applicationContext, snInput)
                                snInput = credentials.sn
                                credInput = credentials.bleKeyHex
                                selectedMac = credentials.preferredDeviceAddress
                                selectedDeviceName = credentials.preferredDeviceName
                                rootImportedSn = credentials.sn
                                feedback = "已读取车辆 SN 和离线凭证。保存后可连接车辆验证"
                                feedbackError = false
                            } catch (e: NinebotRootImportException) {
                                feedback = e.message
                                feedbackError = true
                            } finally {
                                readingRootCredentials = false
                            }
                        }
                    },
                    enabled = !readingRootCredentials,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (readingRootCredentials) "正在读取九号出行的记录…" else "从九号出行一键读取（Root）")
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        copiedGuideUrl = false
                        showCredentialGuideDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, DashColors.Amber.copy(alpha = 0.65f))
                ) {
                    Text("如何获取蓝牙凭证？（免费开源指路）", color = DashColors.Amber, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = credInput,
                    onValueChange = { credInput = it },
                    label = { Text("离线蓝牙凭证（粘贴 32 位或 64 位十六进制离线凭证）") },
                    enabled = !readingRootCredentials,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (feedback != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(feedback!!, color = if (feedbackError) DashColors.Red else DashColors.Green, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            try {
                                val parsed = NinebotBLECredentialParser.parseKeyInput(credInput)
                                val validSn = NinebotBLECredentialParser.validateSN(snInput)
                                val inheritedMac = if (state.bleCredentials?.normalizedSN == validSn) {
                                    state.bleCredentials.preferredDeviceAddress
                                } else {
                                    null
                                }
                                val inheritedDeviceName = if (state.bleCredentials?.normalizedSN == validSn) {
                                    state.bleCredentials.preferredDeviceName
                                } else {
                                    null
                                }
                                val matchedSelectedName = selectedDeviceName?.takeIf {
                                    rootImportedSn == validSn || it.uppercase(Locale.US) == validSn
                                }
                                val creds = NinebotBLECredentials(
                                    sn = validSn,
                                    bleKeyHex = parsed.bleKeyHex,
                                    protocolKind = NinebotBLEProtocolKind.V2_AUTH,
                                    preferredDeviceAddress = selectedMac ?: inheritedMac,
                                    preferredDeviceName = matchedSelectedName ?: inheritedDeviceName
                                )
                                onSaveCredentials(creds)
                                snInput = creds.normalizedSN
                                credInput = ""
                                rootImportedSn = null
                                feedback = "已加密保存离线蓝牙凭证（SN：${creds.normalizedSN}）"
                                feedbackError = false
                            } catch (e: Exception) {
                                feedback = e.message ?: "输入格式无效"
                                feedbackError = true
                            }
                        },
                        enabled = !readingRootCredentials,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = DashColors.Cyan, contentColor = Color.Black)
                    ) {
                        Text("保存到本机", fontWeight = FontWeight.Bold)
                    }
                    if (state.bleCredentials != null) {
                        OutlinedButton(enabled = !readingRootCredentials, onClick = {
                            onClearCredentials()
                            snInput = ""
                            credInput = ""
                            selectedMac = null
                            selectedDeviceName = null
                            rootImportedSn = null
                            feedback = "已清除本机离线凭证"
                            feedbackError = false
                        }) {
                            Text("清除", color = DashColors.Red)
                        }
                    }
                }
            }

            // Vehicle board profile card
            DashCard {
                Text("车型配置", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    val is2w = state.vehicleProfile.preset == NinebotVehicleProfile.Preset.MAINSTREAM_TWO_WHEELER
                    val isGt3 = state.vehicleProfile.preset == NinebotVehicleProfile.Preset.SCOOTER_GT3_SERIES
                    OutlinedButton(
                        onClick = {
                            onUpdateProfile(
                                NinebotVehicleProfile.DEFAULT_TWO_WHEELER.copy(
                                    powerDecodingMode = state.vehicleProfile.powerDecodingMode
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, if (is2w) DashColors.Cyan else DashColors.CardBorder)
                    ) {
                        Text("二轮默认", color = if (is2w) DashColors.Cyan else Color.White, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            onUpdateProfile(
                                NinebotVehicleProfile.SCOOTER_GT3.copy(
                                    powerDecodingMode = state.vehicleProfile.powerDecodingMode
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, if (isGt3) DashColors.Cyan else DashColors.CardBorder)
                    ) {
                        Text("滑板车系列", color = if (isGt3) DashColors.Cyan else Color.White, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("第三方控制器功率兼容（SPD 等）", color = Color.White, fontSize = 13.5.sp)
                        Text(
                            "原厂车辆请保持关闭；改装 SPD 等控制器后若功率偏大或加速显示负数再开启",
                            color = DashColors.TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Switch(
                        checked = state.vehicleProfile.powerDecodingMode == NinebotPowerDecodingMode.UNSIGNED_TENTH_WATT,
                        onCheckedChange = { enabled ->
                            onUpdateProfile(
                                state.vehicleProfile.copy(
                                    powerDecodingMode = if (enabled) {
                                        NinebotPowerDecodingMode.UNSIGNED_TENTH_WATT
                                    } else {
                                        NinebotPowerDecodingMode.STANDARD
                                    }
                                )
                            )
                        }
                    )
                }
                TextButton(onClick = { showAdvancedBoards = !showAdvancedBoards }) {
                    Text(if (showAdvancedBoards) "收起高级车型参数" else "展开高级车型参数（特殊车型调试用）", color = DashColors.Cyan, fontSize = 12.5.sp)
                }
                AnimatedVisibility(visible = showAdvancedBoards) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = bleHex, onValueChange = { bleHex = it.uppercase() }, label = { Text("蓝牙参数 (04)") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = disHex, onValueChange = { disHex = it.uppercase() }, label = { Text("仪表参数 (01)") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = vcuHex, onValueChange = { vcuHex = it.uppercase() }, label = { Text("控制器 (09/16)") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = tftHex, onValueChange = { tftHex = it.uppercase() }, label = { Text("屏幕参数 (23)") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = voltBoardHex, onValueChange = { voltBoardHex = it.uppercase() }, label = { Text("电压模块 (01)") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = voltRegHex, onValueChange = { voltRegHex = it.uppercase() }, label = { Text("电压项 (33/B1)") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("自动匹配车辆电压读取方式", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Switch(checked = autoProbeVoltage, onCheckedChange = { autoProbeVoltage = it })
                        }
                        if (state.bleTelemetry.activeVoltageSourceDesc != null) {
                            Text("已自动匹配车辆实时电压来源", color = DashColors.Cyan, fontSize = 11.5.sp)
                        }
                        Button(onClick = {
                            val b = bleHex.trim().toIntOrNull(16)
                            val d = disHex.trim().toIntOrNull(16)
                            val v = vcuHex.trim().toIntOrNull(16)
                            val t = tftHex.trim().toIntOrNull(16)
                            val vb = voltBoardHex.trim().toIntOrNull(16)
                            val vr = voltRegHex.trim().toIntOrNull(16)
                            if (b != null && d != null && v != null && t != null && vb != null && vr != null) {
                                val nextProfile = state.vehicleProfile
                                    .withBoardOverrides(b, d, v, t)
                                    .copy(
                                        voltageReg = NinebotRegisterSpec(vb and 0xFF, vr and 0xFF, 2),
                                        autoProbeVoltageRegister = autoProbeVoltage
                                    )
                                onUpdateProfile(nextProfile)
                                feedback = "自定义车型参数已保存"
                                feedbackError = false
                            } else {
                                feedback = "请输入 2 位有效参数（如 01、33、B1）"
                                feedbackError = true
                            }
                        }) {
                            Text("应用自定义参数")
                        }
                    }
                }
            }

            // Safety guide
            DashCard {
                Text(
                    if (showUsageGuide) "收起蓝牙连接使用说明与安全提示" else "展开蓝牙连接使用说明与安全提示",
                    color = DashColors.Cyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { showUsageGuide = !showUsageGuide }
                )
                AnimatedVisibility(visible = showUsageGuide) {
                    Text(
                        "\n1. 不配置蓝牙凭证也可直接使用：App 会自动通过手机定位显示车速。\n" +
                            "2. 离线凭证可从九号出行读取（需要 Root），也可手动输入。保存后会加密存于本机，凭证不上传或写入日志。\n" +
                            "3. 蓝牙连接仅读取数据，不会修改任何车辆参数；使用前请关闭官方「九号出行」后台避免抢连。",
                        color = DashColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showScannerDialog) {
        AlertDialog(
            onDismissRequest = {
                onStopScan()
                showScannerDialog = false
            },
            title = { Text("扫描附近九号车辆 SN", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.discoveredBleDevices.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("正在扫描附近蓝牙设备…（请确保车辆已通电）", fontSize = 12.5.sp)
                        }
                    } else {
                        state.discoveredBleDevices.take(10).forEach { dev ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val rawName = dev.name.trim()
                                        val candidate = rawName.uppercase(Locale.US)
                                        val useScannedSn = dev.looksLikeNinebotSN || snInput.isBlank()
                                        if (!dev.id.equals(selectedMac, ignoreCase = true) ||
                                            (useScannedSn && candidate != snInput.trim())
                                        ) {
                                            forgetImportedKey()
                                        }
                                        if (useScannedSn) {
                                            snInput = candidate
                                        }
                                        selectedDeviceName = rawName.takeIf { it.isNotEmpty() }
                                        selectedMac = dev.id
                                        onStopScan()
                                        showScannerDialog = false
                                    },
                                color = Color(0x14FFFFFF),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dev.name, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                                    }
                                    Text(
                                        when {
                                            dev.rssi == 0 -> "系统已连"
                                            dev.rssi >= -65 -> "信号强"
                                            dev.rssi >= -80 -> "信号中"
                                            else -> "信号弱"
                                        },
                                        fontSize = 11.5.sp,
                                        color = DashColors.Cyan
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onStopScan()
                    showScannerDialog = false
                }) { Text("关闭") }
            }
        )
    }

    if (showCredentialGuideDialog) {
        AlertDialog(
            onDismissRequest = { showCredentialGuideDialog = false },
            title = { Text("蓝牙凭证获取提示", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "如果无法使用 Root 读取或九号出行没有保存可读取的离线凭证，可参考以下第三方开源项目获取本车的凭证，再手动导入。",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                    Surface(
                        color = Color(0x1600E5FF),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, DashColors.Cyan.copy(alpha = 0.4f))
                    ) {
                        Text(
                            CREDENTIAL_GUIDE_URL,
                            color = DashColors.Cyan,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.fillMaxWidth().padding(10.dp)
                        )
                    }
                    Surface(
                        color = Color(0x14FFB74D),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, DashColors.Amber.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "免费与风险自负声明",
                                color = DashColors.Amber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            )
                            Text(
                                "• 完全免费：该开源获取方式完全免费，切勿向任何个人或机构付费购买，也不要向陌生人提供账号、密码或验证码。\n" +
                                    "• 风险自负：本应用与该第三方开源项目无任何隶属或合作关系，仅作指路参考。获取及使用蓝牙凭证所产生的全部风险均由您自行承担，请妥善保管凭证切勿外泄。",
                                fontSize = 11.5.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("NinebotKey", CREDENTIAL_GUIDE_URL))
                                copiedGuideUrl = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (copiedGuideUrl) "已复制链接" else "复制链接",
                                color = if (copiedGuideUrl) DashColors.Green else DashColors.Cyan,
                                fontSize = 12.sp
                            )
                        }
                        Button(
                            onClick = {
                                runCatching {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(CREDENTIAL_GUIDE_URL)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(intent)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = DashColors.Cyan, contentColor = Color.Black)
                        ) {
                            Text("打开 GitHub", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCredentialGuideDialog = false }) {
                    Text("关闭")
                }
            }
        )
    }
}

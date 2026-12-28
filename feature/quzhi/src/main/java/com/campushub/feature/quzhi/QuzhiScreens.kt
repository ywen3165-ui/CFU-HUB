package com.campushub.feature.quzhi

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusTopBar
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LabelValueRow
import com.campushub.core.designsystem.Pill
import com.campushub.core.designsystem.SectionHeader
import com.campushub.service.quzhi.protocol.QzxyClient
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun QuzhiFlow(client: QzxyClient, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val controller = remember { QuzhiController(client, scope) }
    when (controller.stage) {
        QuzhiStage.BOOT -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        QuzhiStage.LOGIN -> QuzhiLoginScreen(controller = controller, onBack = onBack)
        QuzhiStage.HOME -> {
            BackHandler { onBack() }
            QuzhiHomeScreen(controller = controller, onBack = onBack)
        }
    }
}

@Composable
private fun QuzhiLoginScreen(controller: QuzhiController, onBack: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var smsCode by remember { mutableStateOf("") }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item {
            CampusTopBar(title = "趣智校园", subtitle = "手机号登录 · 仅本机使用", onBack = onBack)
        }
        item {
            CampusCard(modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    text = "登录信息只保存在这台手机",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "客户端直接走趣智校园官方云端接口，登录态与设备信息加密保存在本机；不经过第三方服务器，不保存你的密码。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { SectionHeader(title = "登录方式") }
        item {
            CampusCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeButton(
                        text = "密码登录",
                        selected = controller.loginMode == LoginMode.PASSWORD,
                        onClick = { controller.switchLoginMode(LoginMode.PASSWORD) },
                    )
                    ModeButton(
                        text = "验证码登录",
                        selected = controller.loginMode == LoginMode.SMS,
                        onClick = { controller.switchLoginMode(LoginMode.SMS) },
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.filter { ch -> ch.isDigit() }.take(11) },
                    label = { Text("手机号") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (controller.loginMode == LoginMode.PASSWORD) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = smsCode,
                            onValueChange = { smsCode = it.filter { ch -> ch.isDigit() }.take(6) },
                            label = { Text("短信验证码") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { controller.sendSmsCode(phone) },
                            enabled = phone.length == 11 && !controller.loginBusy,
                        ) {
                            Text("获取验证码")
                        }
                    }
                }
                controller.loginNotice?.let { notice ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                controller.loginError?.let { error ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                val canSubmit = phone.length == 11 && !controller.loginBusy &&
                    if (controller.loginMode == LoginMode.PASSWORD) password.isNotBlank() else smsCode.length >= 4
                Button(
                    onClick = {
                        if (controller.loginMode == LoginMode.PASSWORD) {
                            controller.loginWithPassword(phone, password)
                        } else {
                            controller.loginWithSms(phone, smsCode)
                        }
                    },
                    enabled = canSubmit,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text(
                        when {
                            controller.loginBusy -> "处理中…"
                            controller.loginMode == LoginMode.PASSWORD -> "登录"
                            else -> "验证码登录"
                        },
                    )
                }
            }
        }
        item {
            Text(
                text = "首次使用短信登录会自动注册趣智账号；验证码签名按官方规则本地生成。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp, start = 4.dp, end = 4.dp),
            )
        }
    }
}

@Composable
private fun ModeButton(text: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(
            text = text,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun QuzhiHomeScreen(controller: QuzhiController, onBack: () -> Unit) {
    val session = controller.session
    val device = controller.device
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item {
            CampusTopBar(
                title = "趣智校园",
                subtitle = session?.let { listOf(it.name, it.telephone).filter { s -> s.isNotBlank() }.joinToString(" · ") }
                    ?: "已登录",
                onBack = onBack,
            )
        }
        item {
            CampusCard(modifier = Modifier.padding(top = 6.dp)) {
                val info = controller.useCode
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "洗澡使用码",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { controller.loadUseCode() },
                        enabled = !controller.useCodeLoading,
                    ) { Text(if (controller.useCodeLoading) "加载中…" else "刷新") }
                }
                when {
                    controller.useCodeError != null -> {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = controller.useCodeError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    info == null -> {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "正在加载使用码…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        Spacer(modifier = Modifier.height(4.dp))
                        val code = info.code
                        if (code.isNullOrEmpty()) {
                            Text(
                                text = "尚未领取使用码",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) {
                                        append(code.dropLast(3))
                                    }
                                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) {
                                        append(code.takeLast(3))
                                    }
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (code.isNullOrEmpty()) {
                                "在热水器物理键盘上输入使用码即可开阀"
                            } else {
                                "在热水器物理键盘上输入此码（后三位固定为手机号后三位）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (info.enabled) "使用码已开启" else "使用码已关闭",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (info.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (info.startTime.isNotBlank()) {
                                    Text(
                                        text = "生效时间 ${info.startTime}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = info.enabled,
                                onCheckedChange = { controller.setUseCodeEnabled(it) },
                                enabled = !controller.useCodeBusy,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { controller.openRedeemUseCode() },
                            enabled = !controller.useCodeBusy && info.canResetToday,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (code.isNullOrEmpty()) "领取使用码" else "更换使用码（重新领取）")
                        }
                        if (!info.canResetToday) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = info.resetUnavailableMark.ifBlank { "每天只能领取一次使用码" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        controller.useCodeNotice?.let { notice ->
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (controller.useCodeNoticeIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
        item {
            CampusCard(modifier = Modifier.padding(top = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "钱包余额",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "¥${controller.wallet?.money ?: "--"}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        controller.wallet?.let { wallet ->
                            Spacer(modifier = Modifier.height(2.dp))
                            val realYuan = wallet.realMoney.toDoubleOrNull()?.div(1000.0)?.let { "%.2f".format(Locale.CHINA, it) } ?: wallet.realMoney
                            val givenYuan = wallet.givenMoney.toDoubleOrNull()?.div(1000.0)?.let { "%.2f".format(Locale.CHINA, it) } ?: wallet.givenMoney
                            Text(
                                text = "充值 ¥$realYuan · 赠送 ¥$givenYuan",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TextButton(onClick = { controller.refreshWallet() }, enabled = !controller.walletLoading) {
                        Text(if (controller.walletLoading) "刷新中…" else "刷新")
                    }
                    TextButton(onClick = { controller.logout() }) { Text("退出") }
                }
            }
        }
        item { SectionHeader(title = "水控设备") }
        item {
            CampusCard {
                OutlinedTextField(
                    value = controller.deviceInput,
                    onValueChange = { controller.deviceInput = it },
                    label = { Text("设备 MAC 或序列号") },
                    placeholder = { Text("如 AA:BB:CC:DD:EE:FF 或 QZXY…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { controller.lookupDevice() },
                    enabled = controller.deviceInput.isNotBlank() && !controller.deviceBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (controller.deviceBusy) "查询中…" else "查询 / 绑定设备")
                }
                controller.deviceError?.let { error ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (device != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Hairline()
                    Spacer(modifier = Modifier.height(4.dp))
                    LabelValueRow(label = "设备名称", value = device.deviceName.ifBlank { "--" })
                    Hairline()
                    LabelValueRow(label = "序列号", value = device.snCode.ifBlank { "--" })
                    if (device.macAddress.isNotBlank()) {
                        Hairline()
                        LabelValueRow(label = "MAC", value = device.macAddress)
                    }
                    if (device.isDryer) {
                        Hairline()
                        LabelValueRow(label = "类型", value = "联网吹风机")
                    } else if (device.bigTypeId != 0) {
                        Hairline()
                        LabelValueRow(label = "类型", value = "联网热水器（bigTypeId ${device.bigTypeId}）")
                    }
                }
            }
        }
        if (device != null) {
            if (device.isDryer) {
                item { SectionHeader(title = "吹风套餐") }
                item {
                    CampusCard {
                        when {
                            controller.modeError != null -> Text(
                                text = controller.modeError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            controller.modes.isEmpty() -> Text(
                                text = "未获取到套餐列表。确认设备是联网吹风机后，重新查询设备即可加载套餐。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            else -> Column {
                                controller.modes.forEachIndexed { index, mode ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mode.modeName.ifBlank { "套餐 ${mode.modeId}" },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = "¥%.2f · %d 秒".format(Locale.CHINA, mode.modeMoneyYuan, mode.modeTimeQuantity),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        val selected = controller.selectedModeId == mode.modeId
                                        if (selected) {
                                            Pill(
                                                text = "已选",
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        TextButton(onClick = { controller.selectedModeId = mode.modeId }) {
                                            Text(if (selected) "已选择" else "选择")
                                        }
                                    }
                                    if (index != controller.modes.lastIndex) Hairline()
                                }
                            }
                        }
                    }
                }
            }
            item { SectionHeader(title = "使用控制") }
            item {
                CampusCard {
                    val activeOrder = controller.order
                    val activeOrderNo = activeOrder?.orderNo
                    if (activeOrderNo != null) {
                        LabelValueRow(label = "当前订单", value = activeOrderNo)
                        Hairline()
                    }
                    controller.opMessage?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    if (controller.operating) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "处理中，请稍候…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    if (activeOrderNo != null) {
                        OutlinedButton(
                            onClick = { controller.stopOrder() },
                            enabled = !controller.operating,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("停止使用并结算")
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { controller.refreshActiveOrder() },
                            enabled = !controller.operating,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("刷新订单状态")
                        }
                    } else if (device.isDryer) {
                        Button(
                            onClick = { controller.startDryer() },
                            enabled = !controller.operating && controller.selectedModeId != null,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text("启动吹风机")
                        }
                    } else {
                        Button(
                            onClick = { controller.startShower() },
                            enabled = !controller.operating && device.snCode.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text("开始洗澡（开阀）")
                        }
                    }
                    controller.settlement?.let { settlement ->
                        Spacer(modifier = Modifier.height(10.dp))
                        Hairline()
                        Spacer(modifier = Modifier.height(4.dp))
                        LabelValueRow(
                            label = "本次消费",
                            value = "¥%.2f".format(Locale.CHINA, settlement.consumeYuan),
                        )
                        if (settlement.consumeTime.isNotBlank()) {
                            LabelValueRow(label = "结算时间", value = settlement.consumeTime)
                        }
                    }
                }
            }
        }
        item {
            SectionHeader(
                title = "本月账单",
                actionText = if (controller.billsLoading) "加载中…" else "刷新",
                onAction = { controller.loadBills() },
            )
        }
        when {
            controller.billsError != null -> {
                item {
                    CampusCard {
                        Text(
                            text = controller.billsError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            controller.bills == null -> {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.width(22.dp).height(22.dp))
                    }
                }
            }
            controller.bills.isNullOrEmpty() -> {
                item {
                    CampusCard {
                        Text(
                            text = "本月暂无消费账单。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            else -> {
                items(controller.bills.orEmpty(), key = { it.orderId + "_" + it.consumeDate }) { bill ->
                    CampusCard(modifier = Modifier.padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bill.description.ifBlank { "用水消费" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = bill.consumeDate,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "¥${bill.consumeMoney}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
        item {
            Text(
                text = "洗澡使用码在热水器物理键盘上输入；开启/关闭、修改领取与开阀/启动均需要你手动确认，金额以服务端结算为准。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 14.dp, start = 4.dp, end = 4.dp),
            )
        }
    }
    if (controller.redeemVisible) {
        RedeemUseCodeDialog(controller)
    }
}

@Composable
private fun RedeemUseCodeDialog(controller: QuzhiController) {
    val candidate = controller.redeemCandidate
    val expireAt = controller.redeemExpireAt
    var leftSec by remember(expireAt) {
        mutableStateOf(
            if (expireAt > 0) ((expireAt - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0) else 0,
        )
    }
    if (expireAt > 0) {
        LaunchedEffect(expireAt) {
            while (true) {
                val remain = ((expireAt - System.currentTimeMillis()) / 1000L).toInt()
                leftSec = remain.coerceAtLeast(0)
                if (remain <= 0) break
                delay(500)
            }
        }
    }
    val expired = candidate != null && expireAt > 0 && leftSec <= 0
    val remainTimes = controller.redeemRemainTimes
    val currentCode = controller.useCode?.code
    AlertDialog(
        onDismissRequest = { if (!controller.redeemBusy) controller.closeRedeemUseCode() },
        title = { Text(if (currentCode.isNullOrEmpty()) "领取使用码" else "更换使用码") },
        text = {
            Column {
                if (!currentCode.isNullOrEmpty()) {
                    Text(
                        text = "当前使用码：$currentCode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Text(
                    text = "新使用码",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = candidate ?: "－－－－－－－－",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (expired) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        candidate == null && controller.redeemBusy -> "正在获取候选码…"
                        candidate == null -> "还没有候选码，点下方「换一个」获取"
                        expired -> "候选码已过期，请重新换一个"
                        else -> "请在 %d:%02d 内领取".format(Locale.CHINA, leftSec / 60, leftSec % 60)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                remainTimes?.let {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "今日还能换 $it 次",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                controller.redeemError?.let {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = { controller.generateUseCodeCandidate() },
                    enabled = !controller.redeemBusy && (remainTimes == null || remainTimes > 0),
                ) { Text(if (controller.redeemBusy) "处理中…" else "换一个") }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { controller.claimRedeemUseCode() },
                enabled = candidate != null && !expired && !controller.redeemBusy,
            ) { Text(if (controller.redeemBusy) "处理中…" else "确定领取") }
        },
        dismissButton = {
            TextButton(
                onClick = { controller.closeRedeemUseCode() },
                enabled = !controller.redeemBusy,
            ) { Text("取消") }
        },
    )
}

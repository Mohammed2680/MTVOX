package com.example.feature.plans

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.ByteFormatter
import com.example.core.common.CycleCalculator
import com.example.core.common.tr
import com.example.core.database.entity.DataPlanEntity
import com.example.domain.model.NetworkType
import com.example.domain.model.PlanCycle
import com.example.domain.model.PlanProgress
import com.example.ui.MtvoxViewModel
import com.example.ui.components.MtvoxCard
import com.example.ui.components.TelemetryNumber
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DataPlansScreen(viewModel: MtvoxViewModel) {
    val plans by viewModel.dataPlans.collectAsStateWithLifecycle()
    var showEditor by remember { mutableStateOf(false) }
    var editingPlan by remember { mutableStateOf<PlanProgress?>(null) }
    var confirmingDeletePlan by remember { mutableStateOf<PlanProgress?>(null) }
    var confirmingResetPlan by remember { mutableStateOf<PlanProgress?>(null) }
    val haptics = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val msgSaved = tr("تم حفظ الباقة", "Plan saved")
    val msgReset = tr("تمت إعادة تعيين عداد الباقة", "Plan usage reset")
    val msgDeleted = tr("تم حذف الباقة", "Plan deleted")

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingPlan = null
                    showEditor = true
                },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text(tr("باقة جديدة", "New Plan")) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_plan_fab")
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Text(tr("إدارة الباقات", "Data Plans"), style = MaterialTheme.typography.headlineLarge)
            Text(
                tr("أنشئ باقات مستقلة لـ Wi-Fi وبيانات الهاتف مع تنبيهات ذكية.", "Create independent Wi-Fi and mobile plans with smart quota alerts."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))

            if (plans.isEmpty()) {
                MtvoxCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Rounded.AccountBalanceWallet,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(tr("لا توجد باقات حالياً", "No data plans yet"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("مثال: باقة بيانات 10 GB شهرياً، وباقة Wi-Fi 50 GB شهرياً.", "Example: 10 GB monthly Mobile Data plan, 50 GB Wi-Fi plan."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(plans, key = { it.id }) { plan ->
                        PlanCard(
                            plan = plan,
                            onEdit = {
                                editingPlan = plan
                                showEditor = true
                            },
                            onPauseToggle = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.togglePlanPause(plan.id, !plan.isPaused)
                            },
                            onReset = {
                                confirmingResetPlan = plan
                            },
                            onDelete = {
                                confirmingDeletePlan = plan
                            }
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        PlanEditorDialog(
            existing = editingPlan,
            onDismiss = { showEditor = false },
            onSave = { entity ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.savePlan(entity)
                showEditor = false
                scope.launch { snackbarHostState.showSnackbar(msgSaved, duration = SnackbarDuration.Short) }
            }
        )
    }

    confirmingResetPlan?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmingResetPlan = null },
            title = { Text(tr("إعادة تعيين عداد الباقة؟", "Reset Plan Usage?")) },
            text = { Text(tr("سيتم تصفير عداد «${target.name}» للدورة الحالية فقط، ويعود تلقائياً عند بداية الدورة الجديدة.", "This resets '${target.name}' for the current cycle only and automatically resumes next cycle.")) },
            confirmButton = {
                Button(onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.resetPlanUsage(target)
                    confirmingResetPlan = null
                    scope.launch { snackbarHostState.showSnackbar(msgReset, duration = SnackbarDuration.Short) }
                }) { Text(tr("إعادة تعيين", "Reset")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingResetPlan = null }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    confirmingDeletePlan?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmingDeletePlan = null },
            title = { Text(tr("حذف الباقة؟", "Delete Data Plan?")) },
            text = { Text(tr("هل تريد حذف باقة «${target.name}» نهائياً؟", "Delete '${target.name}' permanently?")) },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.deletePlan(target.id)
                        confirmingDeletePlan = null
                        scope.launch { snackbarHostState.showSnackbar(msgDeleted, duration = SnackbarDuration.Short) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) { Text(tr("حذف", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDeletePlan = null }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }
}

@Composable
private fun PlanCard(
    plan: PlanProgress,
    onEdit: () -> Unit,
    onPauseToggle: () -> Unit,
    onReset: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }
    val ext = MtvoxThemeTokens.colors
    val statusColor = when {
        plan.isPaused -> MaterialTheme.colorScheme.outline
        plan.percentInt >= 100 -> ext.danger
        plan.percentInt >= 80 -> ext.warning
        else -> ext.mobile
    }
    MtvoxCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(plan.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${plan.networkType.key} • ${plan.cycle.key} • ${dateFmt.format(Date(plan.cycleStartMs))} → ${dateFmt.format(Date(plan.cycleEndMs))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                color = statusColor.copy(alpha = 0.14f),
                shape = RoundedCornerShape(99.dp)
            ) {
                Text(
                    text = if (plan.isPaused) tr("متوقفة", "Paused") else "${plan.percentInt}%",
                    color = statusColor,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { plan.ratio.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(6.dp)),
            color = statusColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(tr("المستهلك", "Used"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TelemetryNumber(ByteFormatter.format(plan.effectiveUsedBytes, 2), fontSize = 15)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(tr("المتبقي من ${ByteFormatter.format(plan.quotaBytes, 1)}", "Left of ${ByteFormatter.format(plan.quotaBytes, 1)}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TelemetryNumber(ByteFormatter.format(plan.remainingBytes, 2), fontSize = 15, color = statusColor)
            }
        }
        val nowMs = remember { System.currentTimeMillis() }
        val totalMs = (plan.cycleEndMs - plan.cycleStartMs).coerceAtLeast(1L)
        val remainingMs = (plan.cycleEndMs - nowMs).coerceAtLeast(0L)
        val elapsedFraction = ((nowMs - plan.cycleStartMs).toFloat() / totalMs.toFloat()).coerceIn(0.01f, 1f)
        val remainingDays = remainingMs / 86_400_000L
        val remainingHours = (remainingMs / 3_600_000L) % 24L
        val timeLeftText = if (remainingDays > 0L) {
            tr("متبقي $remainingDays يوم", "$remainingDays d left")
        } else {
            tr("متبقي $remainingHours ساعة", "$remainingHours h left")
        }
        val showPace = !plan.isPaused && plan.effectiveUsedBytes > 0L
        val fastPace = plan.ratio > elapsedFraction + 0.15f
        val paceColor = when {
            plan.isExceeded -> ext.danger
            fastPace -> ext.warning
            else -> ext.mobile
        }
        val paceText = when {
            plan.isExceeded -> tr("تجاوزت الحد", "Over limit")
            fastPace -> tr("استهلاك سريع", "Fast pace")
            else -> tr("على المسار الصحيح", "On pace")
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                shape = RoundedCornerShape(99.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Schedule, null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(timeLeftText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (showPace) {
                Surface(
                    color = paceColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(99.dp)
                ) {
                    Text(
                        text = paceText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = paceColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, tr("تعديل", "Edit")) }
                IconButton(onClick = onPauseToggle) {
                    Icon(if (plan.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, tr("إيقاف مؤقت", "Pause"))
                }
                IconButton(onClick = onReset) { Icon(Icons.Rounded.RestartAlt, tr("إعادة تعيين", "Reset")) }
            }
            IconButton(onClick = onDelete) { Icon(Icons.Rounded.DeleteOutline, tr("حذف", "Delete"), tint = MtvoxThemeTokens.colors.danger) }
        }
    }
}

@Composable
private fun PlanEditorDialog(
    existing: PlanProgress?,
    onDismiss: () -> Unit,
    onSave: (DataPlanEntity) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var quotaGb by remember {
        mutableStateOf(
            if (existing != null) String.format(Locale.US, "%.1f", ByteFormatter.bytesToGb(existing.quotaBytes))
            else "10"
        )
    }
    var network by remember { mutableStateOf(existing?.networkType ?: NetworkType.MOBILE) }
    var cycle by remember { mutableStateOf(existing?.cycle ?: PlanCycle.MONTHLY) }
    var resetDay by remember { mutableStateOf((existing?.resetDayOfMonth ?: 1).toString()) }
    var customDays by remember {
        mutableStateOf(
            if (existing != null && existing.cycle == PlanCycle.CUSTOM) {
                ((existing.cycleEndMs - existing.cycleStartMs) / 86_400_000L).coerceAtLeast(1L).toString()
            } else "14"
        )
    }
    var a50 by remember { mutableStateOf(existing?.alert50 ?: true) }
    var a80 by remember { mutableStateOf(existing?.alert80 ?: true) }
    var a90 by remember { mutableStateOf(existing?.alert90 ?: true) }
    var a100 by remember { mutableStateOf(existing?.alert100 ?: true) }
    var customCsv by remember { mutableStateOf(existing?.customThresholdsCsv ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) tr("إنشاء باقة جديدة", "New Data Plan") else tr("تعديل الباقة", "Edit Data Plan")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("اسم الباقة", "Plan Name")) },
                    placeholder = { Text(tr("مثال: باقة الهاتف الشهرية", "e.g. Monthly Mobile Plan")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("plan_name_input")
                )
                OutlinedTextField(
                    value = quotaGb,
                    onValueChange = { quotaGb = it },
                    label = { Text(tr("حجم الباقة (GB)", "Quota Size (GB)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("plan_quota_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(NetworkType.MOBILE to tr("بيانات", "Mobile"), NetworkType.WIFI to "Wi-Fi", NetworkType.ALL to tr("الكل", "All")).forEach { (n, lbl) ->
                        FilterChip(selected = network == n, onClick = { network = n }, label = { Text(lbl) })
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        PlanCycle.DAILY to tr("يومي", "Daily"),
                        PlanCycle.WEEKLY to tr("أسبوعي", "Weekly"),
                        PlanCycle.MONTHLY to tr("شهري", "Monthly"),
                        PlanCycle.CUSTOM to tr("مخصص", "Custom")
                    ).forEach { (c, lbl) ->
                        FilterChip(selected = cycle == c, onClick = { cycle = c }, label = { Text(lbl, style = MaterialTheme.typography.labelSmall) })
                    }
                }
                if (cycle == PlanCycle.MONTHLY) {
                    OutlinedTextField(
                        value = resetDay,
                        onValueChange = { resetDay = normalizeDigits(it).filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text(tr("يوم التجديد (1-31)", "Renewal Day (1-31)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (cycle == PlanCycle.CUSTOM) {
                    OutlinedTextField(
                        value = customDays,
                        onValueChange = { customDays = normalizeDigits(it).filter { ch -> ch.isDigit() }.take(3) },
                        label = { Text(tr("مدة الباقة (عدد الأيام)", "Custom Duration (Days)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("plan_custom_days_input")
                    )
                }
                Text(tr("نسب التنبيه الذكية", "Alert Thresholds"), style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = a50, onClick = { a50 = !a50 }, label = { Text("50%") })
                    FilterChip(selected = a80, onClick = { a80 = !a80 }, label = { Text("80%") })
                    FilterChip(selected = a90, onClick = { a90 = !a90 }, label = { Text("90%") })
                    FilterChip(selected = a100, onClick = { a100 = !a100 }, label = { Text("100%") })
                }
                OutlinedTextField(
                    value = customCsv,
                    onValueChange = { customCsv = normalizeDigits(it).filter { ch -> ch.isDigit() || ch == ',' || ch == ' ' } },
                    label = { Text(tr("نسب مخصصة إضافية (مثال: 60,75)", "Custom % Thresholds (e.g. 60,75)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("plan_custom_thresholds_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalizedQuota = normalizeDigits(quotaGb).replace('٫', '.').replace(',', '.').trim()
                    val gb = normalizedQuota.toDoubleOrNull()?.coerceAtLeast(0.1) ?: 10.0
                    val now = System.currentTimeMillis()
                    val startMs = if (existing != null && existing.cycle == PlanCycle.CUSTOM && cycle == PlanCycle.CUSTOM) {
                        existing.cycleStartMs
                    } else {
                        CycleCalculator.startOfTodayMs(now)
                    }
                    val endMs = startMs +
                        (if (cycle == PlanCycle.CUSTOM) (normalizeDigits(customDays).toLongOrNull() ?: 14L).coerceIn(1L, 365L) else 30L) * 86_400_000L
                    onSave(
                        DataPlanEntity(
                            id = existing?.id ?: 0L,
                            name = name.ifBlank { "${network.key} ${cycle.key}" },
                            networkType = network.key,
                            cycle = cycle.key,
                            quotaBytes = ByteFormatter.gbToBytes(gb),
                            startDateMs = startMs,
                            endDateMs = endMs,
                            resetDayOfMonth = (normalizeDigits(resetDay).toIntOrNull() ?: 1).coerceIn(1, 31),
                            isPaused = existing?.isPaused ?: false,
                            manualOffsetBytes = existing?.manualOffsetBytes ?: 0L,
                            alert50Enabled = a50,
                            alert80Enabled = a80,
                            alert90Enabled = a90,
                            alert100Enabled = a100,
                            customThresholdsCsv = customCsv.trim()
                        )
                    )
                },
                modifier = Modifier.testTag("plan_save_button")
            ) { Text(tr("حفظ", "Save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("إلغاء", "Cancel")) }
        }
    )
}

private fun normalizeDigits(input: String): String {
    val sb = StringBuilder(input.length)
    for (ch in input) {
        when (ch) {
            in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
            in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
            '،' -> sb.append(',')
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

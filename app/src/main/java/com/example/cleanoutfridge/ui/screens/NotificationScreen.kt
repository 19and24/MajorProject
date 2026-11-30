package com.example.cleanoutfridge.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cleanoutfridge.data.NotificationUiState
import com.example.cleanoutfridge.data.NotificationViewModel
import com.example.cleanoutfridge.data.remote.dto.NotificationDto
import com.example.cleanoutfridge.model.FoodItem
import com.example.cleanoutfridge.notifications.ExpiryNotificationScheduler
import com.example.cleanoutfridge.notifications.NotificationSettings
import com.example.cleanoutfridge.ui.theme.AppFonts
import com.example.cleanoutfridge.ui.theme.FoodColors
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private enum class NotificationTab { RECEIVED, SCHEDULED }

@Composable
fun NotificationScreen(
    fridgeItems: List<FoodItem>,
    onBack: () -> Unit,
    onNotifyHourChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: NotificationViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = viewModel.uiState

    var hasPermission by remember { mutableStateOf(ExpiryNotificationScheduler.hasNotificationPermission(context)) }
    var permissionRequestedOnce by remember { mutableStateOf(false) }
    var notifyHour by remember { mutableIntStateOf(NotificationSettings.getNotifyHour(context)) }
    var activeTab by remember { mutableStateOf(NotificationTab.RECEIVED) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted || ExpiryNotificationScheduler.hasNotificationPermission(context)
        if (hasPermission) {
            ExpiryNotificationScheduler.syncForItems(context, fridgeItems)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = ExpiryNotificationScheduler.hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun applyHourChange(newHour: Int) {
        val clamped = newHour.coerceIn(0, 23)
        notifyHour = clamped
        NotificationSettings.setNotifyHour(context, clamped)
        onNotifyHourChanged(clamped)
        ExpiryNotificationScheduler.syncForItems(context, fridgeItems)
        viewModel.rescheduleUpcomingHour(clamped)
    }

    Column(modifier = modifier.fillMaxSize().background(FoodColors.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로", tint = FoodColors.foreground)
            }
            Text(
                "알림",
                color = FoodColors.foreground,
                fontFamily = AppFonts.fraunces,
                fontSize = 20.sp,
                fontWeight = FontWeight(700),
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(FoodColors.primarySoft)
                    .clickable {
                        val title = "유통기한 알림 테스트"
                        val content = "매일 ${NotificationSettings.formatNotifyHour(notifyHour)}에 유통기한 알림을 보내드려요."
                        activeTab = NotificationTab.RECEIVED
                        viewModel.createTestNotification(title = title, content = content) { created ->
                            if (hasPermission) {
                                ExpiryNotificationScheduler.showNotificationNow(
                                    context = context,
                                    notificationId = created.id,
                                    title = title,
                                    content = content,
                                )
                            }
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = FoodColors.primary,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    "테스트",
                    fontFamily = AppFonts.inter,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = FoodColors.primary,
                )
            }
        }

        NotificationSettingsCard(
            hasPermission = hasPermission,
            notifyHour = notifyHour,
            onRequestPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (!permissionRequestedOnce) {
                        permissionRequestedOnce = true
                        NotificationSettings.markPermissionPromptShown(context)
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        context.startActivity(intent)
                    }
                }
            },
            onHourChange = ::applyHourChange,
            modifier = Modifier.padding(horizontal = 20.dp),
        )

        Spacer(Modifier.height(14.dp))

        when (state) {
            is NotificationUiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = FoodColors.primary)
                }
            }
            is NotificationUiState.Error -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(state.message, color = FoodColors.mutedForeground, fontFamily = AppFonts.inter)
                }
            }
            is NotificationUiState.Success -> {
                val now = LocalDateTime.now()
                val (received, scheduled) = remember(state.notifications) {
                    val pastOrNow = mutableListOf<NotificationDto>()
                    val future = mutableListOf<NotificationDto>()
                    state.notifications.forEach { n ->
                        val parsed = runCatching { LocalDateTime.parse(n.notifyTime.take(19)) }.getOrNull()
                        if (parsed == null || !parsed.isAfter(now)) {
                            pastOrNow.add(n)
                        } else {
                            future.add(n)
                        }
                    }
                    pastOrNow.sortedByDescending { it.notifyTime } to future.sortedBy { it.notifyTime }
                }

                NotificationTabRow(
                    activeTab = activeTab,
                    receivedCount = received.size,
                    scheduledCount = scheduled.size,
                    onSelect = { activeTab = it },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )

                val unreadReceivedCount = remember(received) { received.count { !it.read } }
                if (activeTab == NotificationTab.RECEIVED && received.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            if (unreadReceivedCount > 0) "읽지 않은 알림 ${unreadReceivedCount}개 · 왼쪽으로 밀어 삭제" else "왼쪽으로 밀어서 삭제",
                            color = FoodColors.mutedForeground,
                            fontFamily = AppFonts.inter,
                            fontSize = 11.sp,
                        )
                        if (unreadReceivedCount > 0) {
                            Text(
                                "모두 읽음",
                                color = FoodColors.primary,
                                fontFamily = AppFonts.inter,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { viewModel.markAllReceivedRead() },
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(12.dp))
                }

                val displayed = if (activeTab == NotificationTab.RECEIVED) received else scheduled
                if (displayed.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (activeTab == NotificationTab.RECEIVED) {
                                "아직 받은 알림이 없어요"
                            } else {
                                "예정된 유통기한 알림이 없어요"
                            },
                            color = FoodColors.mutedForeground,
                            fontFamily = AppFonts.inter,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(displayed, key = { it.id }) { notification ->
                            val highlightUnread = activeTab == NotificationTab.RECEIVED && !notification.read
                            SwipeableNotificationCard(
                                notification = notification,
                                highlightUnread = highlightUnread,
                                onClick = {
                                    if (highlightUnread) {
                                        viewModel.markRead(notification.id)
                                    }
                                },
                                onDelete = { viewModel.delete(notification.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationSettingsCard(
    hasPermission: Boolean,
    notifyHour: Int,
    onRequestPermission: () -> Unit,
    onHourChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(FoodColors.card, RoundedCornerShape(16.dp))
            .border(1.dp, FoodColors.border, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!hasPermission) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(FoodColors.urgentSoft)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "기기 알림 권한이 꺼져 있어요",
                    color = FoodColors.urgent,
                    fontFamily = AppFonts.inter,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(FoodColors.urgent)
                        .clickable { onRequestPermission() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        "권한 허용",
                        color = Color.White,
                        fontFamily = AppFonts.inter,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        NotificationHourSelector(
            notifyHour = notifyHour,
            onHourChange = onHourChange,
        )
    }
}

@Composable
fun NotificationHourSelector(
    notifyHour: Int,
    onHourChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    "알림 받을 시간",
                    color = FoodColors.foreground,
                    fontFamily = AppFonts.inter,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "유통기한 D-3 · D-1 · 당일 알림 시각",
                    color = FoodColors.mutedForeground,
                    fontFamily = AppFonts.inter,
                    fontSize = 11.sp,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(FoodColors.muted)
                        .clickable { onHourChange((notifyHour + 23) % 24) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Remove, contentDescription = "1시간 전", tint = FoodColors.foreground, modifier = Modifier.size(14.dp))
                }
                Text(
                    NotificationSettings.formatNotifyHour(notifyHour),
                    color = FoodColors.primary,
                    fontFamily = AppFonts.mono,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(FoodColors.muted)
                        .clickable { onHourChange((notifyHour + 1) % 24) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "1시간 후", tint = FoodColors.foreground, modifier = Modifier.size(14.dp))
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(NotificationSettings.NOTIFY_HOUR_PRESETS) { preset ->
                val selected = notifyHour == preset
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) FoodColors.primarySoft else FoodColors.muted)
                        .border(1.dp, if (selected) FoodColors.primary else FoodColors.border, CircleShape)
                        .clickable { onHourChange(preset) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        NotificationSettings.formatNotifyHour(preset),
                        color = if (selected) FoodColors.primary else FoodColors.mutedForeground,
                        fontFamily = AppFonts.inter,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationTabRow(
    activeTab: NotificationTab,
    receivedCount: Int,
    scheduledCount: Int,
    onSelect: (NotificationTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(FoodColors.muted)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        NotificationTabButton(
            label = "받은 알림 ($receivedCount)",
            selected = activeTab == NotificationTab.RECEIVED,
            onClick = { onSelect(NotificationTab.RECEIVED) },
            modifier = Modifier.weight(1f),
        )
        NotificationTabButton(
            label = "예정된 알림 ($scheduledCount)",
            selected = activeTab == NotificationTab.SCHEDULED,
            onClick = { onSelect(NotificationTab.SCHEDULED) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun NotificationTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) FoodColors.card else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) FoodColors.foreground else FoodColors.mutedForeground,
            fontFamily = AppFonts.inter,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableNotificationCard(
    notification: NotificationDto,
    highlightUnread: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(FoodColors.expired)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "삭제",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        "삭제",
                        color = Color.White,
                        fontFamily = AppFonts.inter,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
    ) {
        NotificationCard(
            notification = notification,
            highlightUnread = highlightUnread,
            onClick = onClick,
        )
    }
}

@Composable
private fun NotificationCard(
    notification: NotificationDto,
    highlightUnread: Boolean,
    onClick: () -> Unit,
) {
    val containerBg = if (highlightUnread) FoodColors.primarySoft else FoodColors.card
    val borderColor = if (highlightUnread) FoodColors.primary.copy(alpha = 0.65f) else FoodColors.border
    val borderWidth = if (highlightUnread) 1.5.dp else 1.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(containerBg)
            .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    if (highlightUnread) FoodColors.primary.copy(alpha = 0.2f) else FoodColors.primary.copy(alpha = .1f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) { Text("🔔", fontSize = 18.sp) }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (highlightUnread) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(FoodColors.urgent, CircleShape),
                    )
                }
                Text(
                    notification.title ?: "알림",
                    color = if (highlightUnread) FoodColors.primaryDark else FoodColors.foreground,
                    fontFamily = AppFonts.fraunces,
                    fontSize = 14.sp,
                    fontWeight = FontWeight(700),
                )
            }
            notification.content?.let {
                Text(
                    it,
                    color = if (highlightUnread) FoodColors.foreground else FoodColors.mutedForeground,
                    fontFamily = AppFonts.inter,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Text(
                notifyTimeLabel(notification.notifyTime),
                color = FoodColors.primary,
                fontFamily = AppFonts.mono,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

private fun notifyTimeLabel(notifyTimeIso: String): String {
    val notifyTime = runCatching { LocalDateTime.parse(notifyTimeIso.take(19)) }.getOrNull()
        ?: return notifyTimeIso
    val now = LocalDateTime.now()
    val days = Duration.between(now.toLocalDate().atStartOfDay(), notifyTime.toLocalDate().atStartOfDay()).toDays()
    val dateLabel = notifyTime.format(DateTimeFormatter.ofPattern("M월 d일 HH:mm"))
    val relative = when {
        days < 0 -> "${-days}일 지남"
        days == 0L -> "오늘"
        days == 1L -> "내일"
        else -> "${days}일 후"
    }
    return "$dateLabel · $relative"
}

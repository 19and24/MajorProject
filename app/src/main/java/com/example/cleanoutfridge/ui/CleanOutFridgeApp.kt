package com.example.cleanoutfridge.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cleanoutfridge.data.FoodUiState
import com.example.cleanoutfridge.data.FoodViewModel
import com.example.cleanoutfridge.model.FoodItem
import com.example.cleanoutfridge.model.Tab
import com.example.cleanoutfridge.notifications.ExpiryNotificationScheduler
import com.example.cleanoutfridge.notifications.NotificationSettings
import com.example.cleanoutfridge.ui.components.BottomNav
import com.example.cleanoutfridge.ui.screens.AddScreen
import com.example.cleanoutfridge.ui.screens.CleanOutScreen
import com.example.cleanoutfridge.ui.screens.FridgeScreen
import com.example.cleanoutfridge.ui.screens.HomeScreen
import com.example.cleanoutfridge.ui.screens.NotificationHourSelector
import com.example.cleanoutfridge.ui.screens.NotificationScreen
import com.example.cleanoutfridge.ui.screens.RecipeDetailScreen
import com.example.cleanoutfridge.ui.screens.RecipeSearchScreen
import com.example.cleanoutfridge.ui.screens.StatsScreen
import com.example.cleanoutfridge.ui.theme.AppFonts
import com.example.cleanoutfridge.ui.theme.FoodColors

/** Full-screen overlays that sit above the tabbed content, pushed/popped like a tiny back stack. */
private sealed interface Overlay {
    data object Notifications : Overlay
    data object RecipeSearch : Overlay
    data class RecipeDetail(val recipeId: Int) : Overlay
}

@Composable
fun CleanOutFridgeApp(
    openNotificationsSignal: Int = 0,
    viewModel: FoodViewModel = viewModel(),
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(Tab.HOME) }
    var addFullScreen by remember { mutableStateOf(false) }
    var overlayStack by remember { mutableStateOf(listOf<Overlay>()) }
    var notifyHour by remember { mutableIntStateOf(NotificationSettings.getNotifyHour(context)) }
    var showPermissionDialog by remember { mutableStateOf(false) }
    var notificationRefreshTrigger by remember { mutableIntStateOf(0) }
    var cleanOutPickerOpen by remember { mutableStateOf(false) }

    LaunchedEffect(openNotificationsSignal) {
        if (openNotificationsSignal > 0 && overlayStack.lastOrNull() != Overlay.Notifications) {
            overlayStack = listOf(Overlay.Notifications)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            val items = (viewModel.uiState as? FoodUiState.Success)?.items.orEmpty()
            ExpiryNotificationScheduler.syncForItems(context, items)
        }
    }

    LaunchedEffect(Unit) {
        ExpiryNotificationScheduler.ensureChannel(context)
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ExpiryNotificationScheduler.hasNotificationPermission(context) &&
            !NotificationSettings.wasPermissionPromptShown(context)
        ) {
            showPermissionDialog = true
        }
    }

    val currentSuccessItems = (viewModel.uiState as? FoodUiState.Success)?.items
    LaunchedEffect(currentSuccessItems, notifyHour) {
        if (currentSuccessItems != null) {
            ExpiryNotificationScheduler.syncForItems(context, currentSuccessItems)
        }
    }

    fun push(overlay: Overlay) {
        overlayStack = overlayStack + overlay
    }
    fun pop() {
        val popped = overlayStack.lastOrNull()
        overlayStack = overlayStack.dropLast(1)
        if (popped is Overlay.Notifications) {
            notificationRefreshTrigger++
        }
    }

    val showBottomNav = overlayStack.isEmpty() &&
        (tab != Tab.ADD || !addFullScreen) &&
        (tab != Tab.CLEANOUT || !cleanOutPickerOpen)

    Surface(color = FoodColors.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(
                Modifier
                    .weight(1f)
                    .then(if (!showBottomNav) Modifier.navigationBarsPadding() else Modifier),
            ) {
                when (val state = viewModel.uiState) {
                    is FoodUiState.Loading -> LoadingState()
                    is FoodUiState.Error -> ErrorState(message = state.message, onRetry = viewModel::refresh)
                    is FoodUiState.Success -> FoodContent(
                        items = state.items,
                        tab = tab,
                        overlay = overlayStack.lastOrNull(),
                        notificationRefreshTrigger = notificationRefreshTrigger,
                        onNotificationsClick = { push(Overlay.Notifications) },
                        onRecipeSearchClick = { push(Overlay.RecipeSearch) },
                        onRecipeClick = { recipeId -> push(Overlay.RecipeDetail(recipeId)) },
                        onOverlayBack = { pop() },
                        onNotifyHourChanged = { newHour -> notifyHour = newHour },
                        onAdd = { item ->
                            viewModel.addItem(item, notifyHour = NotificationSettings.getNotifyHour(context))
                        },
                        onUpdate = viewModel::updateItem,
                        onToggleStar = viewModel::setStarred,
                        onDelete = viewModel::deleteItem,
                        onAddDone = { addFullScreen = false; tab = Tab.HOME },
                        onAddFullScreenChange = { addFullScreen = it },
                        onCleanOutPickerOpenChange = { cleanOutPickerOpen = it },
                    )
                }
            }
            if (showBottomNav) {
                BottomNav(active = tab, onNav = { tab = it })
            }
        }
    }

    if (showPermissionDialog) {
        NotificationPermissionSetupDialog(
            initialHour = notifyHour,
            onConfirm = { chosenHour ->
                notifyHour = chosenHour
                NotificationSettings.setNotifyHour(context, chosenHour)
                NotificationSettings.markPermissionPromptShown(context)
                showPermissionDialog = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDismiss = { chosenHour ->
                notifyHour = chosenHour
                NotificationSettings.setNotifyHour(context, chosenHour)
                NotificationSettings.markPermissionPromptShown(context)
                showPermissionDialog = false
            },
        )
    }
}

@Composable
private fun NotificationPermissionSetupDialog(
    initialHour: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: (Int) -> Unit,
) {
    var selectedHour by remember { mutableIntStateOf(initialHour) }
    AlertDialog(
        onDismissRequest = { onDismiss(selectedHour) },
        containerColor = FoodColors.card,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                "유통기한 알림 설정",
                fontFamily = AppFonts.fraunces,
                fontWeight = FontWeight(700),
                fontSize = 18.sp,
                color = FoodColors.foreground,
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "유통기한 D-3, D-1, 당일에 놓치지 않도록 기기 알림을 보내드려요. 원하시는 알림 시간도 지금 정할 수 있어요.",
                    fontFamily = AppFonts.inter,
                    fontSize = 13.sp,
                    color = FoodColors.mutedForeground,
                )
                Spacer(Modifier.height(16.dp))
                NotificationHourSelector(
                    notifyHour = selectedHour,
                    onHourChange = { selectedHour = it },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedHour) },
                colors = ButtonDefaults.buttonColors(containerColor = FoodColors.primary),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("알림 허용하기", color = Color.White, fontFamily = AppFonts.inter, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss(selectedHour) }) {
                Text("나중에", color = FoodColors.mutedForeground, fontFamily = AppFonts.inter)
            }
        },
    )
}

@Composable
private fun FoodContent(
    items: List<FoodItem>,
    tab: Tab,
    overlay: Overlay?,
    notificationRefreshTrigger: Int,
    onNotificationsClick: () -> Unit,
    onRecipeSearchClick: () -> Unit,
    onRecipeClick: (Int) -> Unit,
    onOverlayBack: () -> Unit,
    onNotifyHourChanged: (Int) -> Unit,
    onAdd: (FoodItem) -> Unit,
    onUpdate: (FoodItem, Boolean) -> Unit,
    onToggleStar: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onAddDone: () -> Unit,
    onAddFullScreenChange: (Boolean) -> Unit,
    onCleanOutPickerOpenChange: (Boolean) -> Unit,
) {
    when (overlay) {
        is Overlay.Notifications -> NotificationScreen(
            fridgeItems = items,
            onBack = onOverlayBack,
            onNotifyHourChanged = onNotifyHourChanged,
        )
        is Overlay.RecipeSearch -> RecipeSearchScreen(onBack = onOverlayBack, onRecipeClick = onRecipeClick)
        is Overlay.RecipeDetail -> RecipeDetailScreen(recipeId = overlay.recipeId, onBack = onOverlayBack)
        null -> when (tab) {
            Tab.HOME -> HomeScreen(
                items = items,
                notificationRefreshTrigger = notificationRefreshTrigger,
                onNotificationsClick = onNotificationsClick,
                onRecipesClick = onRecipeSearchClick,
                onRecipeClick = onRecipeClick,
            )
            Tab.FRIDGE -> FridgeScreen(
                items = items,
                onUpdate = onUpdate,
                onToggleStar = onToggleStar,
                onDelete = onDelete,
            )
            Tab.ADD -> AddScreen(
                onAdd = onAdd,
                onDone = onAddDone,
                onFullScreenChange = onAddFullScreenChange,
            )
            Tab.STATS -> StatsScreen(items = items)
            Tab.CLEANOUT -> CleanOutScreen(
                fridgeItems = items,
                onPickerOpenChange = onCleanOutPickerOpenChange,
                onRecipeClick = onRecipeClick,
            )
        }
    }
}

@Composable
private fun LoadingState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = FoodColors.primary)
    }
}

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("문제가 발생했어요", color = FoodColors.foreground)
            Text(message, color = FoodColors.mutedForeground)
            Button(onClick = onRetry) { Text("다시 시도") }
        }
    }
}

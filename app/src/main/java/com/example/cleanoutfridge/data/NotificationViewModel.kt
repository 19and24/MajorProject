package com.example.cleanoutfridge.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleanoutfridge.data.remote.ApiException
import com.example.cleanoutfridge.data.remote.NetworkUnavailableException
import com.example.cleanoutfridge.data.remote.dto.NotificationDto
import com.example.cleanoutfridge.data.repository.NotificationRepository
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

sealed interface NotificationUiState {
    data object Loading : NotificationUiState
    data class Success(val notifications: List<NotificationDto>) : NotificationUiState
    data class Error(val message: String) : NotificationUiState
}

/** §6 알림 화면 상태. */
class NotificationViewModel(
    private val notificationRepository: NotificationRepository = NotificationRepository(),
) : ViewModel() {

    var uiState: NotificationUiState by mutableStateOf(NotificationUiState.Loading)
        private set

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            uiState = NotificationUiState.Loading
            uiState = try {
                val page = notificationRepository.getNotifications(size = 100)
                NotificationUiState.Success(page.items.sortedBy { it.notifyTime })
            } catch (e: Exception) {
                NotificationUiState.Error(e.toUserMessage())
            }
        }
    }

    fun delete(notificationId: Int) {
        viewModelScope.launch {
            try {
                notificationRepository.deleteNotification(notificationId)
                refresh()
            } catch (e: Exception) {
                uiState = NotificationUiState.Error(e.toUserMessage())
            }
        }
    }

    fun rescheduleUpcomingHour(newHour: Int) {
        val current = (uiState as? NotificationUiState.Success)?.notifications ?: return
        val now = LocalDateTime.now()
        val hour = newHour.coerceIn(0, 23)
        viewModelScope.launch {
            current.forEach { notification ->
                val parsed = runCatching { LocalDateTime.parse(notification.notifyTime.take(19)) }.getOrNull()
                    ?: return@forEach
                if (!parsed.isAfter(now)) return@forEach
                val target = parsed.withHour(hour).withMinute(0).withSecond(0).withNano(0)
                if (target.isAfter(now)) {
                    runCatching {
                        notificationRepository.updateNotification(
                            notificationId = notification.id,
                            notifyTime = target.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                        )
                    }
                }
            }
            refresh()
        }
    }
}

private fun Exception.toUserMessage(): String = when (this) {
    is NetworkUnavailableException -> message ?: "네트워크 연결을 확인해주세요."
    is ApiException -> message
    else -> message ?: "알 수 없는 오류가 발생했어요."
}

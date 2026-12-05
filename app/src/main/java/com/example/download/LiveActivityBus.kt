package com.example.download

import com.example.extractor.LogLevel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LogEntry(
  val id: Long,
  val timestamp: String,
  val level: LogLevel,
  val message: String,
)

enum class LiveActivityMode {
  IDLE,
  SCANNING,
  DOWNLOADING,
  WAITING_NETWORK,
  CAPTCHA_REQUIRED,
  ERROR,
}

data class LiveActivityBannerState(
  val mode: LiveActivityMode = LiveActivityMode.IDLE,
  val title: String = "",
  val subtitle: String = "",
  val progressFraction: Float? = null,
  val canStop: Boolean = false,
  val canRetry: Boolean = false,
)

class LiveActivityBus {
  private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
  private val nextId = AtomicLong(1L)

  private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
  val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

  private val _banner = MutableStateFlow(LiveActivityBannerState())
  val banner: StateFlow<LiveActivityBannerState> = _banner.asStateFlow()

  fun log(level: LogLevel, message: String) {
    val formattedTime = synchronized(timeFormat) { timeFormat.format(Date()) }
    val entry =
      LogEntry(
        id = nextId.getAndIncrement(),
        timestamp = formattedTime,
        level = level,
        message = message,
      )
    _logs.update { current -> (listOf(entry) + current).take(250) }
  }

  fun updateBanner(state: LiveActivityBannerState) {
    _banner.value = state
  }

  fun clearBanner() {
    _banner.value = LiveActivityBannerState()
  }

  fun exportLogsText(): String =
    _logs.value.asReversed().joinToString("\n") { "[${it.timestamp}] [${it.level.name}] ${it.message}" }

  fun clearLogs() {
    _logs.value = emptyList()
  }
}

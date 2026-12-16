package com.example.automation

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

object MultiBotCoordinator {

  private const val PREFS_NAME = "prbot_multibot_prefs"
  private const val KEY_ENABLED = "multi_bot_enabled"
  private const val KEY_BOT_COUNT = "multi_bot_count"
  private const val KEY_ZONES_JSON = "multi_bot_zones_json"
  private const val KEY_ZONES_CONFIRMED = "multi_bot_zones_confirmed"

  interface ZoneConfigBridge {
    fun onShowZoneConfigurator(botIndex: Int, totalBots: Int, currentZone: BotZoneFraction)
    fun onHideZoneConfigurator()
  }

  private val _state = MutableStateFlow(MultiBotConfigState())
  val state: StateFlow<MultiBotConfigState> = _state.asStateFlow()

  private var prefs: SharedPreferences? = null
  private var zoneBridge: ZoneConfigBridge? = null
  private var initialized = false

  fun init(context: Context) {
    if (initialized) return
    initialized = true
    val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs = sp
    val enabled = sp.getBoolean(KEY_ENABLED, false)
    val count = sp.getInt(KEY_BOT_COUNT, MultiBotConfigState.DEFAULT_BOTS)
      .coerceIn(MultiBotConfigState.MIN_BOTS, MultiBotConfigState.MAX_BOTS)
    val confirmed = sp.getBoolean(KEY_ZONES_CONFIRMED, false)
    val zones = parseZones(sp.getString(KEY_ZONES_JSON, null), count)
    _state.value =
      MultiBotConfigState(
        isMultiBotEnabled = enabled,
        botCount = count,
        zones = zones,
        isConfiguringZones = false,
        configuringBotIndex = 0,
        zonesConfirmed = confirmed,
        botStates = MultiBotConfigState.buildDefaultRuntimeStates(count),
      )
  }

  fun attachZoneBridge(bridge: ZoneConfigBridge) {
    zoneBridge = bridge
  }

  fun detachZoneBridge() {
    zoneBridge = null
  }

  fun setMultiBotEnabled(enabled: Boolean) {
    _state.update { it.copy(isMultiBotEnabled = enabled) }
    persist()
    AutomationCoordinator.log(
      LogLevel.INFO,
      if (enabled) "Mode Multi-Bot Web (Expérimental) activé."
      else "Mode Normal PR BOT restauré.",
    )
  }

  fun setBotCount(count: Int) {
    val safe = count.coerceIn(MultiBotConfigState.MIN_BOTS, MultiBotConfigState.MAX_BOTS)
    _state.update { current ->
      if (current.botCount == safe) return@update current
      val nextZones = MultiBotConfigState.buildDefaultZones(safe)
      val nextStates = MultiBotConfigState.buildDefaultRuntimeStates(safe)
      current.copy(
        botCount = safe,
        zones = nextZones,
        zonesConfirmed = false,
        isConfiguringZones = false,
        configuringBotIndex = 0,
        botStates = nextStates,
      )
    }
    zoneBridge?.onHideZoneConfigurator()
    persist()
  }

  fun startZoneConfiguration(startIndex: Int = 0) {
    val current = _state.value
    val count = current.botCount.coerceIn(MultiBotConfigState.MIN_BOTS, MultiBotConfigState.MAX_BOTS)
    val zones =
      if (current.zones.size == count) current.zones
      else MultiBotConfigState.buildDefaultZones(count)
    val idx = startIndex.coerceIn(0, count - 1)
    _state.update {
      it.copy(
        zones = zones,
        isConfiguringZones = true,
        configuringBotIndex = idx,
      )
    }
    val bridge = zoneBridge
    if (bridge != null) {
      bridge.onShowZoneConfigurator(idx, count, zones[idx])
      AutomationCoordinator.log(
        LogLevel.INFO,
        "Configuration zone Bot ${idx + 1}/$count — déplacez/redimensionnez puis confirmez.",
      )
    } else {
      AutomationCoordinator.log(
        LogLevel.WARNING,
        "Activez le service d'accessibilité pour afficher l'éditeur de zones à l'écran.",
      )
    }
  }

  fun confirmCurrentZone(botIndex: Int, updatedZone: BotZoneFraction) {
    val current = _state.value
    val count = current.botCount
    val updatedZones =
      (0 until count).map { i ->
        when {
          i == botIndex -> updatedZone.copy(botIndex = i)
          i < current.zones.size -> current.zones[i]
          else -> BotZoneFraction.defaultForSlot(i, count)
        }
      }
    val nextIdx = botIndex + 1
    if (nextIdx < count) {
      _state.update {
        it.copy(
          zones = updatedZones,
          isConfiguringZones = true,
          configuringBotIndex = nextIdx,
        )
      }
      persist()
      zoneBridge?.onShowZoneConfigurator(nextIdx, count, updatedZones[nextIdx])
      AutomationCoordinator.log(
        LogLevel.SUCCESS,
        "Zone Bot ${botIndex + 1}/$count confirmée — configurez Bot ${nextIdx + 1}/$count.",
      )
    } else {
      _state.update {
        it.copy(
          zones = updatedZones,
          isConfiguringZones = false,
          configuringBotIndex = 0,
          zonesConfirmed = true,
        )
      }
      persist()
      zoneBridge?.onHideZoneConfigurator()
      AutomationCoordinator.log(
        LogLevel.SUCCESS,
        "Toutes les zones Multi-Bot ($count/$count) confirmées ✓",
      )
    }
  }

  fun resetAllZones() {
    val count = _state.value.botCount
    val defaults = MultiBotConfigState.buildDefaultZones(count)
    _state.update {
      it.copy(
        zones = defaults,
        zonesConfirmed = false,
        isConfiguringZones = false,
        configuringBotIndex = 0,
      )
    }
    zoneBridge?.onHideZoneConfigurator()
    persist()
    AutomationCoordinator.log(LogLevel.INFO, "Zones Multi-Bot réinitialisées.")
  }

  fun resetSingleZoneToDefault(botIndex: Int): BotZoneFraction {
    val current = _state.value
    val count = current.botCount
    val def = BotZoneFraction.defaultForSlot(botIndex, count)
    val updatedZones =
      (0 until count).map { i ->
        when {
          i == botIndex -> def
          i < current.zones.size -> current.zones[i]
          else -> BotZoneFraction.defaultForSlot(i, count)
        }
      }
    _state.update { it.copy(zones = updatedZones) }
    persist()
    return def
  }

  fun cancelZoneConfiguration() {
    _state.update {
      it.copy(
        isConfiguringZones = false,
        configuringBotIndex = 0,
      )
    }
    zoneBridge?.onHideZoneConfigurator()
    AutomationCoordinator.log(LogLevel.INFO, "Configuration de zones annulée.")
  }

  fun resetRuntimeStates() {
    _state.update { current ->
      current.copy(
        botStates = MultiBotConfigState.buildDefaultRuntimeStates(current.botCount),
        activeTurnBotIndex = 0,
      )
    }
  }

  fun updateBotState(
    botIndex: Int,
    transform: (BotRuntimeState) -> BotRuntimeState,
  ) {
    _state.update { current ->
      val list = current.botStates.toMutableList()
      while (list.size < current.botCount) {
        list.add(BotRuntimeState(list.size))
      }
      if (botIndex in list.indices) {
        list[botIndex] = transform(list[botIndex])
      }
      current.copy(botStates = list)
    }
  }

  fun setActiveTurnBotIndex(botIndex: Int) {
    _state.update { it.copy(activeTurnBotIndex = botIndex) }
  }

  fun recordBotVerified(botIndex: Int, rewardUsd: Double?) {
    val sanitized = if (rewardUsd != null && rewardUsd in 0.0001..1.0) rewardUsd else 0.0
    updateBotState(botIndex) { st ->
      st.copy(
        verifiedCount = st.verifiedCount + 1,
        earnedUsd = st.earnedUsd + sanitized,
      )
    }
    if (sanitized > 0.0) {
      AutomationCoordinator.setPendingRewardUsd(sanitized, resetPrevious = true)
    } else {
      AutomationCoordinator.clearPendingReward()
    }
    AutomationCoordinator.recordVerifiedTask()
  }

  fun recordBotSkipped(botIndex: Int) {
    updateBotState(botIndex) { st ->
      st.copy(skippedCount = st.skippedCount + 1)
    }
    AutomationCoordinator.recordSkippedFullTask()
  }

  private fun persist() {
    val sp = prefs ?: return
    val current = _state.value
    val array = JSONArray()
    current.zones.forEach { z ->
      array.put(
        JSONObject().apply {
          put("botIndex", z.botIndex)
          put("left", z.leftRatio.toDouble())
          put("top", z.topRatio.toDouble())
          put("right", z.rightRatio.toDouble())
          put("bottom", z.bottomRatio.toDouble())
        },
      )
    }
    sp.edit()
      .putBoolean(KEY_ENABLED, current.isMultiBotEnabled)
      .putInt(KEY_BOT_COUNT, current.botCount)
      .putBoolean(KEY_ZONES_CONFIRMED, current.zonesConfirmed)
      .putString(KEY_ZONES_JSON, array.toString())
      .apply()
  }

  private fun parseZones(rawJson: String?, count: Int): List<BotZoneFraction> {
    if (rawJson.isNullOrBlank()) return MultiBotConfigState.buildDefaultZones(count)
    return runCatching {
      val array = JSONArray(rawJson)
      val parsed = mutableMapOf<Int, BotZoneFraction>()
      for (i in 0 until array.length()) {
        val obj = array.getJSONObject(i)
        val idx = obj.optInt("botIndex", i)
        val l = obj.optDouble("left", 0.0).toFloat()
        val t = obj.optDouble("top", 0.0).toFloat()
        val r = obj.optDouble("right", 0.5).toFloat()
        val b = obj.optDouble("bottom", 0.5).toFloat()
        parsed[idx] =
          BotZoneFraction(
            botIndex = idx,
            leftRatio = l.coerceIn(0f, 1f - BotZoneFraction.MIN_WIDTH_RATIO),
            topRatio = t.coerceIn(0f, 1f - BotZoneFraction.MIN_HEIGHT_RATIO),
            rightRatio = r.coerceIn(l + BotZoneFraction.MIN_WIDTH_RATIO, 1f),
            bottomRatio = b.coerceIn(t + BotZoneFraction.MIN_HEIGHT_RATIO, 1f),
          )
      }
      (0 until count).map { idx ->
        parsed[idx] ?: BotZoneFraction.defaultForSlot(idx, count)
      }
    }.getOrElse {
      MultiBotConfigState.buildDefaultZones(count)
    }
  }
}

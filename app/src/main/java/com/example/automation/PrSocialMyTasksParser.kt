package com.example.automation

import com.example.multiaccount.MyTasksSnapshot
import org.json.JSONObject
import java.util.Locale

/**
 * Pure Kotlin + JavaScript parsers for PR.SOCIAL:
 * 1. Dynamic wait/cooldown duration extraction (fixes the screenshot case where
 *    `"Une pause pour protéger vos comptes"` is 200+ chars away from `"20 min"` and
 *    `"Limite horaire atteinte: 50."` sits in between).
 * 2. `"Mes tâches"` (`/my-tasks`) stats extraction including `AUJOURD'HUI`,
 *    `30 DERNIERS JOURS`, **`DEPUIS LE DÉBUT`** (feeds the earnings leaderboard),
 *    `En cours`, `En vérification`, `Rejetée`, `Payée`, and total listed tasks.
 */
object PrSocialMyTasksParser {

  const val PR_MY_TASKS_URL = "https://pr.social/my-tasks"

  private val COOLDOWN_CONTEXT_TOKENS = listOf(
    "pause pour protéger",
    "pause pour proteger",
    "protéger vos comptes",
    "proteger vos comptes",
    "limite horaire atteinte",
    "aucune tâche en ce moment",
    "aucune tache en ce moment",
    "fin du minuteur",
    "take a break",
    "protect your accounts",
    "hourly limit reached",
    "no tasks right now",
    "new tasks will open",
    "reviens dans",
    "revenir dans",
    "come back in",
    "prochain lot",
    "next batch",
    "cooldown",
  )

  private val HOURS_MINUTES_REGEX = Regex("""\b(\d{1,2})\s*(?:h|hr|hrs|heure|heures)\s*(?:(\d{1,2})\s*(?:m|min|mn|minute|minutes))?\b""", RegexOption.IGNORE_CASE)
  private val MINUTES_ONLY_REGEX = Regex("""\b(\d{1,3})\s*(?:min|mins|mn|minute|minutes)\b""", RegexOption.IGNORE_CASE)
  private val HH_MM_SS_REGEX = Regex("""\b(\d{1,2}):(\d{2}):(\d{2})\b""")
  private val MM_SS_REGEX = Regex("""\b(\d{1,2}):(\d{2})\b""")
  private val SECONDS_ONLY_REGEX = Regex("""\b(\d{2,4})\s*(?:s|sec|secs|seconde|secondes)\b""", RegexOption.IGNORE_CASE)

  /**
   * Parses variable cooldown wait duration in whole minutes from raw PR.SOCIAL page text.
   * Returns `0` when no cooldown screen is present.
   * Handles separated headings + timer pills (e.g. `"20 min"` far from `"Une pause pour protéger"`),
   * and ignores count limits such as `"Limite horaire atteinte: 50."`.
   */
  fun parsePrCooldownMinutes(rawText: String): Int {
    val text = rawText.replace('\u00A0', ' ').replace('’', '\'')
    val lower = text.lowercase(Locale.ROOT)
    val hasCooldownContext = COOLDOWN_CONTEXT_TOKENS.any { lower.contains(it) }
    if (!hasCooldownContext) return 0

    // Remove phrases containing limit counts like "Limite horaire atteinte: 50." or "50/heure"
    val cleaned = lower
      .replace(Regex("""limite\s+horaire\s+atteinte\s*[:\-]?\s*\d+\.?"""), " ")
      .replace(Regex("""hourly\s+limit\s+reached\s*[:\-]?\s*\d+\.?"""), " ")
      .replace(Regex("""il\s+y\s+a\s+\d+\s*(?:min|h|sec|s)\b"""), " ")
      .replace(Regex("""\b\d+\s*(?:min|h)\s+ago\b"""), " ")

    // 1. Check explicit "1 h 20 min" / "2 h" / "1h30"
    HOURS_MINUTES_REGEX.findAll(cleaned).forEach { match ->
      val hrs = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
      val mins = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
      val total = hrs * 60 + mins
      if (total in 1..720) return total
    }

    // 2. Check explicit "20 min" / "45 minutes" timer pills
    MINUTES_ONLY_REGEX.findAll(cleaned).forEach { match ->
      val mins = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
      if (mins in 1..720) return mins
    }

    // 3. Check HH:MM:SS countdown timer
    HH_MM_SS_REGEX.findAll(cleaned).forEach { match ->
      val hrs = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
      val mins = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
      val secs = match.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
      val total = hrs * 60 + mins + if (secs > 0) 1 else 0
      if (total in 1..720) return total
    }

    // 4. Check MM:SS countdown timer
    MM_SS_REGEX.findAll(cleaned).forEach { match ->
      val mins = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
      val secs = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
      val total = mins + if (secs > 0) 1 else 0
      if (total in 1..180) return total
    }

    // 5. Fallback seconds-only timer
    SECONDS_ONLY_REGEX.findAll(cleaned).forEach { match ->
      val secs = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
      if (secs in 30..7200) return ((secs + 59) / 60).coerceAtLeast(1)
    }

    return 0
  }

  /**
   * Parses compact numbers used on PR.SOCIAL (`4.2K` -> 4200, `4,227` -> 4227, `1.5M` -> 1500000).
   */
  fun parseCompactCount(raw: String): Int {
    val cleaned = raw.trim().replace("\u00A0", "").replace(" ", "").uppercase(Locale.ROOT)
    if (cleaned.isBlank()) return 0
    val multiplier = when {
      cleaned.endsWith("K") -> 1_000.0
      cleaned.endsWith("M") -> 1_000_000.0
      else -> 1.0
    }
    val numPart = cleaned.removeSuffix("K").removeSuffix("M")
    val normalized = if (multiplier > 1.0) {
      numPart.replace(',', '.')
    } else {
      // Treat comma/dot as thousands separator when followed by 3 digits (e.g., 4,227 or 4.334)
      if (numPart.matches(Regex("""^\d{1,3}(?:[.,]\d{3})+$"""))) {
        numPart.replace(",", "").replace(".", "")
      } else {
        numPart.replace(',', '.')
      }
    }
    return ((normalized.toDoubleOrNull() ?: 0.0) * multiplier).toInt().coerceAtLeast(0)
  }

  /**
   * Parses USD amounts like `$8.44`, `$0.35`, `$1,234.56`, `8,44 $`.
   */
  fun parseUsdAmount(raw: String): Double {
    val cleaned = raw.trim().replace("\u00A0", "").replace(" ", "").replace("$", "")
    if (cleaned.isBlank()) return 0.0
    val normalized = when {
      cleaned.contains(',') && cleaned.contains('.') -> cleaned.replace(",", "")
      cleaned.contains(',') && cleaned.substringAfterLast(',').length == 2 -> cleaned.replace(',', '.')
      cleaned.contains(',') -> cleaned.replace(",", "")
      else -> cleaned
    }
    return (normalized.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
  }

  fun formatUsd(amount: Double): String =
    String.format(Locale.US, "$%.2f", amount.coerceAtLeast(0.0))

  /**
   * Parses raw `document.body.innerText` from `https://pr.social/my-tasks` matching the real layout:
   * `AUJOURD’HUI $0.35 ✓ 178`, `30 DERNIERS JOURS $8.44 ✓ 4,227`, `DEPUIS LE DÉBUT $8.44 ✓ 4,227`,
   * `0 En cours`, `48 En vérification`, `43 Rejetée`, `4.2K Payée`, `4,334 tâches`.
   */
  fun parseFromText(rawText: String, checkedAtMs: Long = System.currentTimeMillis()): MyTasksSnapshot {
    val text = rawText
      .replace('\u00A0', ' ')
      .replace('’', '\'')
      .replace('‘', '\'')
      .replace("\r\n", "\n")

    fun extractCardStats(labelPattern: String): Triple<String, Double, Int> {
      val regex = Regex(
        """(?:$labelPattern)[\s\S]{0,60}?(\$[0-9][0-9.,]*|[0-9][0-9.,]*\s*\$)(?:[\s\S]{0,35}?[✓✔]?\s*(\d{1,3}(?:[.,]\d{3})+|\d+(?:[.,]\d+)?[KkMm]?))?""",
        RegexOption.IGNORE_CASE,
      )
      val m = regex.find(text) ?: return Triple("", 0.0, 0)
      val usdRaw = m.groupValues.getOrNull(1).orEmpty().trim()
      val countRaw = m.groupValues.getOrNull(2).orEmpty().trim()
      val usd = parseUsdAmount(usdRaw)
      val formattedUsd = if (usdRaw.isNotBlank()) formatUsd(usd) else ""
      return Triple(formattedUsd, usd, parseCompactCount(countRaw))
    }

    fun extractCounterBeforeLabel(labelPattern: String): Int {
      val regex = Regex(
        """(\d{1,3}(?:[.,]\d{3})+|\d+(?:[.,]\d+)?[KkMm]?)\s+(?:$labelPattern)\b""",
        RegexOption.IGNORE_CASE,
      )
      val m = regex.find(text)
      if (m != null) return parseCompactCount(m.groupValues[1])

      val afterRegex = Regex(
        """\b(?:$labelPattern)\s*[:\-]?\s*(\d{1,3}(?:[.,]\d{3})+|\d+(?:[.,]\d+)?[KkMm]?)""",
        RegexOption.IGNORE_CASE,
      )
      val m2 = afterRegex.find(text)
      return if (m2 != null) parseCompactCount(m2.groupValues[1]) else 0
    }

    val (todayTxt, todayUsd, todayCnt) = extractCardStats("""AUJOURD'HUI|TODAY""")
    val (last30Txt, last30Usd, last30Cnt) = extractCardStats("""30\s+DERNIERS\s+JOURS|LAST\s+30\s+DAYS""")
    val (lifeTxt, lifeUsd, lifeCnt) = extractCardStats("""DEPUIS\s+LE\s+D[ÉE]BUT|ALL\s+TIME|SINCE\s+START""")

    val inProgress = extractCounterBeforeLabel("""En\s+cours|In\s+progress""")
    val verifying = extractCounterBeforeLabel("""En\s+v[ée]rification|Verifying|Pending""")
    val rejected = extractCounterBeforeLabel("""Rejet[ée]e?s?|Rejected""")
    val paid = extractCounterBeforeLabel("""Pay[ée]e?s?|Paid""")
    val totalListed = Regex("""(\d{1,3}(?:[.,]\d{3})+|\d+)\s+t[âa]ches?\b""", RegexOption.IGNORE_CASE)
      .find(text)?.groupValues?.getOrNull(1)?.let(::parseCompactCount) ?: 0

    return MyTasksSnapshot(
      inProgressCount = inProgress,
      verifyingCount = verifying,
      rejectedCount = rejected,
      paidCount = paid,
      totalListedTasks = totalListed,
      todayEarningsText = todayTxt,
      todayEarningsUsd = todayUsd,
      todayVerifiedTasks = todayCnt,
      last30DaysEarningsText = last30Txt,
      last30DaysEarningsUsd = last30Usd,
      last30DaysVerifiedTasks = last30Cnt,
      lifetimeEarningsText = lifeTxt,
      lifetimeEarningsUsd = lifeUsd,
      lifetimeVerifiedTasks = lifeCnt,
      lastCheckedAtMs = checkedAtMs,
    )
  }

  /**
   * Parses JSON returned by [buildScrapeScript] (handles Chromium `evaluateJavascript` double-quoted strings).
   */
  fun parseSnapshotJson(rawResult: String?, checkedAtMs: Long = System.currentTimeMillis()): MyTasksSnapshot? {
    if (rawResult.isNullOrBlank() || rawResult == "null") return null
    val unwrapped = runCatching {
      val trimmed = rawResult.trim()
      if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
        JSONObject("{\"v\":$trimmed}").getString("v")
      } else {
        trimmed
      }
    }.getOrDefault(rawResult.trim())

    return runCatching {
      val o = JSONObject(unwrapped)
      val body = o.optString("text", "")
      if (body.isNotBlank()) {
        val parsed = parseFromText(body, checkedAtMs)
        if (parsed.lifetimeEarningsUsd > 0.0 || parsed.verifyingCount > 0 || parsed.paidCount > 0 || parsed.rejectedCount > 0 || parsed.todayEarningsUsd > 0.0) {
          return@runCatching parsed
        }
      }
      MyTasksSnapshot(
        inProgressCount = o.optInt("inProgress", 0),
        verifyingCount = o.optInt("verifying", 0),
        rejectedCount = o.optInt("rejected", 0),
        paidCount = o.optInt("paid", 0),
        totalListedTasks = o.optInt("totalListed", 0),
        todayEarningsText = o.optString("todayText", ""),
        todayEarningsUsd = parseUsdAmount(o.optString("todayText", "")),
        last30DaysEarningsText = o.optString("last30Text", ""),
        last30DaysEarningsUsd = parseUsdAmount(o.optString("last30Text", "")),
        lifetimeEarningsText = o.optString("lifetimeText", ""),
        lifetimeEarningsUsd = parseUsdAmount(o.optString("lifetimeText", "")),
        lastCheckedAtMs = checkedAtMs,
      )
    }.getOrNull()
  }

  /**
   * Builds a lightweight DOM scraper for `https://pr.social/my-tasks` returning JSON text
   * suitable for [parseSnapshotJson].
   */
  fun buildScrapeScript(): String = """
    (function() {
      try {
        var text = (document.body ? (document.body.innerText || document.body.textContent || '') : '').replace(/\u00a0/g, ' ');
        return JSON.stringify({ text: text.slice(0, 6000) });
      } catch (e) {
        return JSON.stringify({ text: '' });
      }
    })();
  """.trimIndent()
}

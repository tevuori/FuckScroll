package cz.tevuori.fuckscroll

import java.text.Normalizer

data class NegotiationRequest(
    val reason: String,
    val requestedMinutes: Int,
    val attemptsToday: Int,
    val grantsToday: Int,
    val extraMinutesToday: Int,
    val previousReasonsToday: Set<String>,
)

sealed interface NegotiationResult {
    val message: String

    data class Rejected(override val message: String) : NegotiationResult

    data class Offer(
        val minutes: Int,
        val waitSeconds: Int,
        override val message: String,
    ) : NegotiationResult
}

/** Offline, rule-based gatekeeper that trades extra minutes for a concrete reason. */
object Negotiator {
    const val MIN_REQUEST_MINUTES = 1
    const val MAX_REQUEST_MINUTES = 60
    const val DAILY_EXTRA_CAP_MINUTES = 60

    private const val MIN_REASON_CHARS = 10
    private const val MIN_REASON_WORDS = 2
    private const val FIRST_CEILING_MINUTES = 20
    private const val MIN_CEILING_MINUTES = 3
    private const val BASE_WAIT_SECONDS = 15
    private const val WAIT_PER_ATTEMPT_SECONDS = 3
    private const val WAIT_PER_MINUTE_SECONDS = 1
    private const val WAIT_PER_GRANT_SECONDS = 20
    private const val MAX_WAIT_SECONDS = 120

    private val purposeStems = listOf(
        "zprav", "odpov", "psat", "odeps", "napis", "chat", "messag", "poslat", "odeslat", "skol", "prace", "praci", "ukol",
        "domluv", "koupit", "nakup", "objedn", "zaplat", "platb", "najit", "vyhledat", "zavolat",
        "kontakt", "rodin", "mamk", "tatk", "kamarad", "termin", "schuz", "sraz", "udalost", "skupin",
        "info", "potrebuj", "musim", "fotk", "adres", "lekc", "zkousk", "rozvrh",
    )
    private val vagueStems = listOf(
        "nuda", "nudim", "jen tak", "chvilk", "chvili", "scroll", "nevim", "proste", "relax", "odpocin",
        "zabit cas", "pokoukat", "koukat", "kouknout", "reels", "shorts", "videa", "memes", "zabavit",
        "jenom", "mrknout",
    )

    fun normalize(reason: String): String =
        Normalizer.normalize(reason.trim().lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("\\s+"), " ")

    fun evaluate(request: NegotiationRequest): NegotiationResult {
        val normalized = normalize(request.reason)
        val words = normalized.split(Regex("[^\\p{L}\\p{N}]+")).count { it.length >= 2 }
        if (normalized.length < MIN_REASON_CHARS || words < MIN_REASON_WORDS) {
            return NegotiationResult.Rejected(
                "Tohle mi nestačí. Napiš konkrétně, co v aplikaci potřebuješ udělat.",
            )
        }
        if (normalized in request.previousReasonsToday) {
            return NegotiationResult.Rejected("Tenhle důvod už dnes zazněl. Co se od té doby změnilo?")
        }
        val remaining = DAILY_EXTRA_CAP_MINUTES - request.extraMinutesToday
        if (remaining <= 0) {
            return NegotiationResult.Rejected(
                "Dnes sis už vyjednal ${request.extraMinutesToday} min navíc. Na dnešek konec, zítra je nový den.",
            )
        }

        val hasPurpose = purposeStems.any { it in normalized }
        val isVague = vagueStems.any { it in normalized }
        if (isVague && !hasPurpose) {
            return NegotiationResult.Rejected(
                "Zní to spíš jako nuda než důvod. Zkus se vrátit k učení, nebo napiš, co konkrétně potřebuješ.",
            )
        }
        var score = 0.5
        if (hasPurpose) score += 0.3
        if (isVague) score -= 0.35
        if (words >= 8) score += 0.1
        score = score.coerceIn(0.1, 1.0)

        val requested = request.requestedMinutes.coerceIn(MIN_REQUEST_MINUTES, MAX_REQUEST_MINUTES)
        val ceiling = (FIRST_CEILING_MINUTES shr request.grantsToday.coerceAtMost(8))
            .coerceAtLeast(MIN_CEILING_MINUTES)
        val offered = minOf(Math.round(requested * score).toInt(), ceiling, remaining)
            .coerceAtLeast(MIN_REQUEST_MINUTES)
        val waitSeconds = (
            BASE_WAIT_SECONDS +
                WAIT_PER_GRANT_SECONDS * request.grantsToday +
                WAIT_PER_ATTEMPT_SECONDS * request.attemptsToday +
                WAIT_PER_MINUTE_SECONDS * offered
            ).coerceAtMost(MAX_WAIT_SECONDS)

        val message = when {
            offered >= requested -> "Beru. Dostaneš $offered min."
            offered == ceiling && request.grantsToday > 0 ->
                "Chceš $requested min, ale dnes už sis přidával. Nabízím $offered min."
            !hasPurpose -> "Chceš $requested min. Důvod je dost obecný, nabízím $offered min."
            else -> "Chceš $requested min, nabízím $offered min."
        }
        return NegotiationResult.Offer(offered, waitSeconds, message)
    }
}

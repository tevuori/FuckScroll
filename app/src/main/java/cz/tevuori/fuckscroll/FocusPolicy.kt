package cz.tevuori.fuckscroll

object FocusPolicy {
    fun shouldBlock(
        usedMillis: Long,
        limitMillis: Long,
        passUntilMillis: Long,
        nowMillis: Long,
    ): Boolean {
        if (limitMillis <= 0L || usedMillis < limitMillis) return false
        return passUntilMillis <= nowMillis
    }
}

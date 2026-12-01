package com.bido.basecamp.budget

import com.bido.basecamp.theme.PhoneTheme
import java.time.LocalDate
import java.time.YearMonth

// The Budget phone app's own data structures, as its version 2 snapshot carries them (BudgetSync/docs/sync-contract-v2.md).
// BaseCamp mirrors them instead of squeezing them into the old workbook shape: entries keep their kind, account,
// toAccount, place and source; accounts keep their balance and look; categories keep their plan, order and colour.
// The phone is the only source of truth: every figure it sends (balances, left to spend, safe per day, statuses,
// forecast) is quoted as given, never recomputed here.

/** EXPENSE, INCOME or TRANSFER. A transfer moves money between your own accounts: never spending, never income. */
enum class EntryKind { EXPENSE, INCOME, TRANSFER;
    companion object {
        /** Unknown or missing kinds are read from the category, the way the phone itself tells them apart. */
        fun of(kind: String?, category: String): EntryKind = values().firstOrNull { it.name.equals(kind?.trim(), true) } ?: when {
            category.equals(com.bido.basecamp.budget.INCOME, true) -> INCOME
            category.equals(com.bido.basecamp.budget.TRANSFER, true) -> TRANSFER
            else -> EXPENSE
        }
    }
}

const val INCOME = "Income"
const val TRANSFER = "Transfer"
/** Catches entries whose category no longer exists, as on the phone. */
const val OTHER = "Other"

data class PhoneEntry(
    val id: String,
    val day: LocalDate?,
    val kind: EntryKind,
    val category: String,
    val description: String,
    /** Where the money was spent or who it came from; "" when unknown. */
    val place: String,
    val amount: Double,
    /** Paid from (expense), arrived in (income), left (transfer); null for entries older than accounts. */
    val account: String?,
    /** Where a transfer arrived; null unless [kind] is TRANSFER. */
    val toAccount: String?,
    /** MANUAL, SMS, TELDA, QUICK_ADD, ASSISTANT or LEGACY. */
    val source: String,
    val createdAt: Long,
) {
    val isIncome get() = kind == EntryKind.INCOME
    val isTransfer get() = kind == EntryKind.TRANSFER
    val isSpending get() = kind == EntryKind.EXPENSE

    /** What the row shows: the merchant name tidied for display (never stored), else the place, else the category. */
    val title: String
        get() = MerchantName.clean(description).ifBlank { MerchantName.clean(place) }.ifBlank { category }
}

/** A raw image (PNG from the phone), compared by content so state holding it stays stable across re-reads. */
class LookImage(val bytes: ByteArray) {
    override fun equals(other: Any?) = other is LookImage && other.bytes.contentEquals(bytes)
    override fun hashCode() = bytes.contentHashCode()
    override fun toString() = "LookImage(${bytes.size} bytes)"
}

/**
 * How an account is drawn, as chosen on the phone: [kind] is icon, emoji, app or photo. [icon] and [color] are the
 * phone's stable ids and are always valid (the fallback when another kind cannot be drawn). [image] is the app icon or
 * photo exactly as the phone drew it, for app and photo.
 */
data class AccountLook(
    val icon: String,
    val color: String,
    val kind: String = AccountLooks.KIND_ICON,
    val emoji: String = "",
    val image: LookImage? = null,
)

data class PhoneAccount(
    val name: String,
    val hub: Boolean,
    val openingBalance: Double,
    val openingDay: LocalDate?,
    /** The phone's own figure; shown as given. */
    val balance: Double,
    val look: AccountLook,
)

data class PhoneCategory(
    val name: String,
    val planned: Double,
    /** The category's emoji, or "". */
    val emoji: String,
    /** The user's drag order on the phone, or null from phones that do not send it. */
    val order: Int?,
    /** Slot in the shared category palette (0..7): the phone's, or worked out from the name the way the phone does. */
    val colorIndex: Int,
)

/** One category's line for the month, exactly as the phone's summary has it. */
data class CategoryLine(val name: String, val planned: Double, val actual: Double, val status: String) {
    val percent: Double get() = if (planned == 0.0) 0.0 else actual / planned
}

data class AtRisk(val name: String, val projected: Double, val planned: Double)

/** The phone's own month figures (summary in the contract). */
data class PhoneSummary(
    val month: YearMonth,
    val monthStart: LocalDate,
    val monthEnd: LocalDate,
    /** The total of the four account balances (from app 1.19); can be negative. */
    val leftToSpend: Double,
    val received: Double,
    val spent: Double,
    val planned: Double,
    val spentToday: Double,
    val safePerDay: Double,
    val daysLeft: Int,
    /** Null during the first days of a month: "not available yet", never 0. */
    val projectedSpend: Double?,
    /** In the phone's category order. */
    val categories: List<CategoryLine>,
    val atRisk: List<AtRisk>,
) {
    /** The status of the month as a whole, by the phone's own rule applied to its totals. */
    val status: String get() = BudgetRules.status(planned, spent)
}

data class Closing(val month: String, val reset: Boolean, val invested: Double, val splurged: Double)

/** Everything the phone sent, in its own shape. */
data class PhoneBudget(
    val appVersion: String,
    val generatedAt: Long,
    val today: LocalDate?,
    /** QNB, HSBC, Telda, Cash, in the phone's order. */
    val accounts: List<PhoneAccount>,
    /** Oldest first, as sent. */
    val entries: List<PhoneEntry>,
    /** In the phone's order (by [PhoneCategory.order] when sent, else as listed). */
    val categories: List<PhoneCategory>,
    /** History only since 1.19: no figure depends on them. */
    val closings: List<Closing>,
    val summary: PhoneSummary?,
    /** The phone's theme, or null from phones that do not send one. */
    val theme: PhoneTheme?,
) {
    fun category(name: String): PhoneCategory? = categories.firstOrNull { it.name.equals(name, ignoreCase = true) }
    fun account(name: String?): PhoneAccount? = name?.let { n -> accounts.firstOrNull { it.name.equals(n.trim(), ignoreCase = true) } }

    /** "From your 4 accounts" only makes sense once a starting balance has been set (as on the phone). */
    val hasOpeningBalances: Boolean get() = accounts.any { it.openingBalance != 0.0 }
}

/** The phone's fixed rules, so derived months (history) agree with the months it reports. */
object BudgetRules {
    const val WATCH_AT = 0.8
    const val OVER_AT = 1.0

    fun status(planned: Double, actual: Double): String = when {
        planned == 0.0 -> if (actual > 0) "UNPLANNED" else "OK"
        actual / planned >= OVER_AT -> "OVER"
        actual / planned >= WATCH_AT -> "WATCH"
        else -> "OK"
    }
}

/** The account looks the phone can choose from (its data/AccountLooks.kt): stable ids, never resource numbers. */
object AccountLooks {
    val ICONS = listOf(
        "account_balance", "credit_card", "account_balance_wallet", "payments", "savings", "smartphone",
        "store", "lock", "currency_exchange", "attach_money", "card_membership", "monetization_on",
        "euro", "currency_pound", "home", "work", "school", "flight",
        "shopping_bag", "local_atm", "contactless", "qr_code", "receipt", "star",
    )
    val COLORS = listOf("purple", "indigo", "blue", "cyan", "amber", "orange", "brown", "crimson", "magenta", "graphite")

    const val KIND_ICON = "icon"
    const val KIND_EMOJI = "emoji"
    const val KIND_APP = "app"
    const val KIND_PHOTO = "photo"

    /** The phone's defaults: banks get a bank, Telda a card, Cash a wallet. */
    fun default(account: String): AccountLook = when (account.trim().lowercase()) {
        "qnb" -> AccountLook("account_balance", "purple")
        "hsbc" -> AccountLook("account_balance", "crimson")
        "telda" -> AccountLook("credit_card", "cyan")
        "cash" -> AccountLook("account_balance_wallet", "amber")
        else -> AccountLook("account_balance", "graphite")
    }

    /**
     * The look to draw from what the snapshot sent, falling back the way the phone does: unknown icon or colour ids get
     * the account's default, and a kind whose data is missing or unusable (no emoji, no decodable image) becomes icon.
     */
    fun resolve(account: String, kind: String?, icon: String?, color: String?, emoji: String?, image: String?): AccountLook {
        val d = default(account)
        val e = emoji?.trim()?.let { CategoryEmoji.clean(it) }.orEmpty()
        val img = decodeImage(image)
        val k = when (kind?.trim()?.lowercase()) {
            KIND_EMOJI -> if (e.isNotEmpty()) KIND_EMOJI else KIND_ICON
            KIND_APP -> if (img != null) KIND_APP else KIND_ICON
            KIND_PHOTO -> if (img != null) KIND_PHOTO else KIND_ICON
            else -> KIND_ICON
        }
        return AccountLook(
            icon = icon?.takeIf { it in ICONS } ?: d.icon,
            color = color?.takeIf { it in COLORS } ?: d.color,
            kind = k,
            emoji = if (k == KIND_EMOJI) e else "",
            image = if (k == KIND_APP || k == KIND_PHOTO) img else null,
        )
    }

    /** Bytes of a base64 image (PNG, JPEG, GIF or WebP; a data: URL prefix is allowed), or null for anything else. */
    fun decodeImage(base64: String?): LookImage? {
        val text = base64?.trim()?.substringAfter("base64,")?.filterNot { it.isWhitespace() }
        if (text.isNullOrEmpty()) return null
        val bytes = runCatching { java.util.Base64.getDecoder().decode(text) }
            .recoverCatching { java.util.Base64.getUrlDecoder().decode(text) }
            .getOrNull() ?: return null
        return if (isImage(bytes)) LookImage(bytes) else null
    }

    private fun isImage(b: ByteArray): Boolean {
        fun at(i: Int, vararg v: Int) = b.size >= i + v.size && v.indices.all { (b[i + it].toInt() and 0xFF) == v[it] }
        return at(0, 0x89, 0x50, 0x4E, 0x47) ||               // PNG
            at(0, 0xFF, 0xD8, 0xFF) ||                        // JPEG
            at(0, 0x47, 0x49, 0x46, 0x38) ||                  // GIF
            (at(0, 0x52, 0x49, 0x46, 0x46) && at(8, 0x57, 0x45, 0x42, 0x50))   // WebP
    }
}

/** The category palette slot, as the phone picks it. */
object CategoryColors {
    const val SIZE = 8

    /** The phone's slot when it sent one, otherwise the same pick from the name the phone made before 1.20. */
    fun index(name: String, sent: Int?): Int =
        if (sent != null && sent >= 0) sent % SIZE else Math.floorMod(name.trim().lowercase().hashCode(), SIZE)
}

package com.bido.basecamp

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BreakfastDining
import androidx.compose.material.icons.rounded.CardMembership
import androidx.compose.material.icons.rounded.Contactless
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.CurrencyPound
import androidx.compose.material.icons.rounded.Euro
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalAtm
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bido.basecamp.budget.AccountLook
import com.bido.basecamp.budget.AccountLooks
import com.bido.basecamp.budget.CategoryColors
import com.bido.basecamp.budget.INCOME
import com.bido.basecamp.budget.LookImage
import com.bido.basecamp.budget.PhoneBudget
import com.bido.basecamp.budget.PhoneEntry
import com.bido.basecamp.budget.TRANSFER
import androidx.compose.runtime.staticCompositionLocalOf
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// The Budget phone app's building blocks (ui/Common.kt and HomeScreen.kt): money as the phone writes it, account
// badges with the look chosen on the phone, category colours and icons, and the entry row.

/** The phone's data, for the badges and colours below. Provided by the Budget page. */
val LocalPhoneBudget = staticCompositionLocalOf<PhoneBudget?> { null }

// ---- money, as the phone writes it: the figure, with " EGP" added by the caller where it fits ----

fun egp(v: Double): String = String.format(Locale.US, "%,.0f", if (Math.rint(v) == 0.0) 0.0 else v)
fun egpPrecise(v: Double): String =
    if (v % 1.0 == 0.0) egp(v) else String.format(Locale.US, "%,.2f", if (Math.abs(v) < 0.005) 0.0 else v)

/** A short figure for narrow tiles: "9,999", "12.3k", "123k", "1.2M". */
fun egpShort(v: Double): String {
    val a = kotlin.math.abs(v)
    val sign = if (v < 0 && a >= 0.5) "-" else ""
    fun trim(x: Double, digits: Int) = String.format(Locale.US, "%.${digits}f", x).removeSuffix(".0")
    return when {
        a < 10_000 -> egp(v)
        a < 99_950 -> sign + trim(a / 1_000, 1) + "k"
        a < 999_500 -> sign + trim(a / 1_000, 0) + "k"
        else -> sign + trim(a / 1_000_000, 1) + "M"
    }
}

fun monthLabel(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
fun fullMonth(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH))
fun shortMonth(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH))

/** "Today", "Yesterday", otherwise "Mon 28 Sep". */
fun dateLabel(d: LocalDate?, today: LocalDate = LocalDate.now()): String = when (d) {
    null -> "No date"
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))
}

// ---- accounts ------------------------------------------------------------------------------------------------

/** The phone's account icon ids (data/AccountLooks.kt) as the matching Material Rounded icons. */
val AccountIcons: Map<String, ImageVector> = mapOf(
    "account_balance" to Icons.Rounded.AccountBalance,
    "credit_card" to Icons.Rounded.CreditCard,
    "account_balance_wallet" to Icons.Rounded.AccountBalanceWallet,
    "payments" to Icons.Rounded.Payments,
    "savings" to Icons.Rounded.Savings,
    "smartphone" to Icons.Rounded.Smartphone,
    "store" to Icons.Rounded.Store,
    "lock" to Icons.Rounded.Lock,
    "currency_exchange" to Icons.Rounded.CurrencyExchange,
    "attach_money" to Icons.Rounded.AttachMoney,
    "card_membership" to Icons.Rounded.CardMembership,
    "monetization_on" to Icons.Rounded.MonetizationOn,
    "euro" to Icons.Rounded.Euro,
    "currency_pound" to Icons.Rounded.CurrencyPound,
    "home" to Icons.Rounded.Home,
    "work" to Icons.Rounded.Work,
    "school" to Icons.Rounded.School,
    "flight" to Icons.Rounded.Flight,
    "shopping_bag" to Icons.Rounded.ShoppingBag,
    "local_atm" to Icons.Rounded.LocalAtm,
    "contactless" to Icons.Rounded.Contactless,
    "qr_code" to Icons.Rounded.QrCode,
    "receipt" to Icons.Rounded.Receipt,
    "star" to Icons.Rounded.Star,
)

/** The phone's account colours: a deeper shade for light, a lighter one for dark (distinct from income green and coral). */
private val AccountColors: Map<String, Pair<Color, Color>> = mapOf(
    "purple" to (Color(0xFF6B3FB8) to Color(0xFFC9AEF7)),
    "indigo" to (Color(0xFF3C4BB8) to Color(0xFFAEB8FA)),
    "blue" to (Color(0xFF1565C0) to Color(0xFF90C2F7)),
    "cyan" to (Color(0xFF00727D) to Color(0xFF74D3DD)),
    "amber" to (Color(0xFF9A6200) to Color(0xFFF2C266)),
    "orange" to (Color(0xFFB5531C) to Color(0xFFFFB68A)),
    "brown" to (Color(0xFF8A5A3B) to Color(0xFFDDB79C)),
    "crimson" to (Color(0xFFB0274B) to Color(0xFFF59AB2)),
    "magenta" to (Color(0xFFA02B8C) to Color(0xFFEFA2DF)),
    "graphite" to (Color(0xFF4E5A66) to Color(0xFFC3CDD6)),
)

fun accountIcon(id: String): ImageVector = AccountIcons[id] ?: Icons.Rounded.AccountBalance

fun lookColor(look: AccountLook, dark: Boolean): Color =
    (AccountColors[look.color] ?: AccountColors.getValue("graphite")).let { if (dark) it.second else it.first }

/** The look the phone chose for [account], or the phone's default for it. */
@Composable @ReadOnlyComposable
fun accountLook(account: String): AccountLook = LocalPhoneBudget.current?.account(account)?.look ?: AccountLooks.default(account)

@Composable @ReadOnlyComposable
fun accountColor(account: String): Color = lookColor(accountLook(account), LocalDark.current)

/** The phone's picture (app icon or photo) as a bitmap, or null when it does not decode. */
@Composable
private fun lookBitmap(image: LookImage?): ImageBitmap? = remember(image) { image?.let(::decodedLook) }

/** Decoded pictures by content, so every row showing the same account shares one decode instead of making its own. */
private val DecodedLooks = java.util.Collections.synchronizedMap(
    object : java.util.LinkedHashMap<LookImage, ImageBitmap?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LookImage, ImageBitmap?>?) = size > 16
    },
)

private fun decodedLook(image: LookImage): ImageBitmap? = DecodedLooks.getOrPut(image) {
    runCatching { org.jetbrains.skia.Image.makeFromEncoded(image.bytes).toComposeImageBitmap() }.getOrNull()
}

@Composable
private fun EmojiGlyph(emoji: String, size: Dp, scale: Float) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Text(emoji, fontSize = with(LocalDensity.current) { (size * scale).toSp() }, maxLines = 1, softWrap = false)
    }
}

/**
 * The account's look in a circle: its icon in its colour, an emoji on its colour, or the app icon / photo the phone
 * sent filling the circle. Anything that cannot be drawn falls back to the icon and colour. [onBanner] puts it on a
 * near-white disc so it stands out on the gradient.
 */
@Composable
fun AccountBadge(account: String, modifier: Modifier = Modifier, size: Dp = 32.dp, onBanner: Boolean = false) {
    val look = accountLook(account)
    val dark = LocalDark.current
    val tint = lookColor(look, dark && !onBanner)
    val bg = if (onBanner) Color.White.copy(alpha = 0.94f) else tint.copy(alpha = if (dark) 0.22f else 0.14f)
    val bitmap = if (look.kind == AccountLooks.KIND_APP || look.kind == AccountLooks.KIND_PHOTO) lookBitmap(look.image) else null
    when {
        bitmap != null -> Image(
            bitmap, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(CircleShape).background(if (onBanner) Color.White else MaterialTheme.colorScheme.surfaceVariant),
        )
        look.kind == AccountLooks.KIND_EMOJI && look.emoji.isNotEmpty() ->
            Box(modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) { EmojiGlyph(look.emoji, size, 0.56f) }
        else -> Box(modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
            Icon(accountIcon(look.icon), contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.56f))
        }
    }
}

/** The account's look, bare, in its colour: for chips and inline labels. */
@Composable
fun AccountGlyph(account: String, size: Dp = 14.dp) {
    val look = accountLook(account)
    val bitmap = if (look.kind == AccountLooks.KIND_APP || look.kind == AccountLooks.KIND_PHOTO) lookBitmap(look.image) else null
    when {
        bitmap != null -> Image(bitmap, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
        look.kind == AccountLooks.KIND_EMOJI && look.emoji.isNotEmpty() -> EmojiGlyph(look.emoji, size, 0.8f)
        else -> Icon(accountIcon(look.icon), null, tint = accountColor(account), modifier = Modifier.size(size))
    }
}

/** "[icon] QNB", e.g. in an entry row. */
@Composable
fun AccountLabel(account: String, style: TextStyle = MaterialTheme.typography.labelMedium, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AccountGlyph(account, 14.dp)
        Spacer(Modifier.width(3.dp))
        Text(account, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "QNB → HSBC" with each account's small icon, in the transfer grey. */
@Composable
fun TransferLabel(from: String?, to: String?) {
    val style = MaterialTheme.typography.labelMedium
    val color = transferColor()
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (from != null) { AccountGlyph(from, 14.dp); Spacer(Modifier.width(3.dp)) }
        Text("${from ?: "?"} → ", style = style, color = color, maxLines = 1)
        if (to != null) { AccountGlyph(to, 14.dp); Spacer(Modifier.width(3.dp)) }
        Text(to ?: "?", style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---- categories ----------------------------------------------------------------------------------------------

/** The phone's category palette (ui/Theme.kt): a category's colorIndex picks its slot, so both screens match. */
private val CategoryPalette = listOf(
    Color(0xFF00897B), Color(0xFFF4511E), Color(0xFF3949AB), Color(0xFFFFA000),
    Color(0xFF8E24AA), Color(0xFF039BE5), Color(0xFFD81B60), Color(0xFF6D8B3A),
)

/** Income is always green and a transfer grey; any other category keeps its palette colour on every page. */
@Composable @ReadOnlyComposable
fun categoryColor(category: String): Color = when {
    category.equals(INCOME, true) -> incomeColor()
    category.equals(TRANSFER, true) -> transferColor()
    else -> CategoryPalette[CategoryColors.index(category, LocalPhoneBudget.current?.category(category)?.colorIndex)]
}

/** The phone's standard category icons. */
fun categoryIcon(category: String): ImageVector = when (category) {
    INCOME -> Icons.Rounded.Payments
    TRANSFER -> Icons.Rounded.SwapHoriz
    "Claude subscription" -> Icons.Rounded.AutoAwesome
    "Breakfast" -> Icons.Rounded.BreakfastDining
    "Going out" -> Icons.Rounded.Restaurant
    "Other" -> Icons.Rounded.MoreHoriz
    else -> Icons.Rounded.ShoppingBag
}

/** The category's emoji if it has one, otherwise its standard icon in [tint]. */
@Composable
fun CategoryGlyph(category: String, size: Dp = 18.dp, tint: Color = categoryColor(category)) {
    val emoji = LocalPhoneBudget.current?.category(category)?.emoji.orEmpty()
    if (emoji.isEmpty()) Icon(categoryIcon(category), null, Modifier.size(size), tint = tint)
    else EmojiGlyph(emoji, size, 0.8f)
}

/** A category's icon (or emoji) in a soft circle of its colour. */
@Composable
fun IconBadge(category: String, size: Dp = 40.dp) {
    val color = categoryColor(category)
    Box(Modifier.size(size).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        CategoryGlyph(category, size * 0.55f, color)
    }
}

/** A category name with its colour dot. */
@Composable
fun CategoryTag(name: String, modifier: Modifier = Modifier) {
    val color = categoryColor(name)
    Row(
        modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = Spacing.sm, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.size(7.dp).background(color, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
    }
}

// ---- entries -------------------------------------------------------------------------------------------------

/** "Today", "Yesterday", "Mon 28 Sep" above a day's entries. */
@Composable
fun DayHeader(day: LocalDate?, modifier: Modifier = Modifier) {
    Text(
        dateLabel(day), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = Spacing.xs),
    )
}

/**
 * One line per entry: what it was (merchant names tidied for display), its category and account, and the amount.
 * A transfer shows "QNB → HSBC" in grey, as neither income nor spending. Read-only: entries are changed on the phone.
 */
@Composable
fun EntryRow(e: PhoneEntry, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    AppCard(modifier, onClick = onClick) {
        Row(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(e.category)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    if (e.isTransfer) {
                        TransferLabel(e.account, e.toAccount)
                    } else {
                        CategoryTag(e.category, Modifier.weight(1f, fill = false))
                        e.account?.let { Spacer(Modifier.width(Spacing.sm)); AccountLabel(it) }
                    }
                }
            }
            Text(
                (if (e.isIncome) "+" else "") + egpPrecise(e.amount),
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    e.isIncome -> incomeColor()
                    e.isTransfer -> transferColor()
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1, modifier = Modifier.padding(start = Spacing.sm),
            )
        }
    }
}

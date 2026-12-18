package com.jebkhata.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Fastfood
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoneyOff
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.Work
import androidx.compose.ui.graphics.vector.ImageVector

/** Category icons the user can pick from. Material icons (Apache 2.0), not copied from any other app. */
object CatIcons {
    val all: Map<String, ImageVector> = linkedMapOf(
        "food" to Icons.Outlined.Restaurant,
        "rides" to Icons.Outlined.DirectionsBus,
        "uni" to Icons.AutoMirrored.Outlined.MenuBook,
        "shopping" to Icons.Outlined.ShoppingBag,
        "bills" to Icons.Outlined.Receipt,
        "health" to Icons.Outlined.FavoriteBorder,
        "other" to Icons.Outlined.MoreHoriz,
        "snacks" to Icons.Outlined.Fastfood,
        "tea" to Icons.Outlined.LocalCafe,
        "fuel" to Icons.Outlined.LocalGasStation,
        "bike" to Icons.Outlined.TwoWheeler,
        "mobile" to Icons.Outlined.Phone,
        "internet" to Icons.Outlined.Wifi,
        "clothes" to Icons.Outlined.Checkroom,
        "fun" to Icons.Outlined.Movie,
        "games" to Icons.Outlined.SportsEsports,
        "gym" to Icons.Outlined.FitnessCenter,
        "school" to Icons.Outlined.School,
        "home" to Icons.Outlined.Home,
        "wallet" to Icons.Outlined.AccountBalanceWallet,
        "work" to Icons.Outlined.Work,
        "laptop" to Icons.Outlined.LaptopMac,
        "gift" to Icons.Outlined.CardGiftcard,
        "cash" to Icons.Outlined.Payments,
        "lost" to Icons.Outlined.MoneyOff,
    )

    fun of(key: String): ImageVector = all[key] ?: Icons.Outlined.MoreHoriz

    val udhaar: ImageVector get() = Icons.Outlined.SwapHoriz
}

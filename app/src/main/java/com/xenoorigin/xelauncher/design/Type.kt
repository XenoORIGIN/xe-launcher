package com.xenoorigin.xelauncher.design

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.xenoorigin.xelauncher.R

/** Anuphan (Thai + Latin, OFL): the website's body type. Bold falls back to SemiBold, the heaviest cut kept. */
val XeFont = FontFamily(
    Font(R.font.anuphan_regular, FontWeight.Normal),
    Font(R.font.anuphan_medium, FontWeight.Medium),
    Font(R.font.anuphan_semibold, FontWeight.SemiBold),
    Font(R.font.anuphan_semibold, FontWeight.Bold),
)

/** Trirong (Thai + Latin serif, OFL): the website's headings. */
val XeSerif = FontFamily(
    Font(R.font.trirong_medium, FontWeight.Medium),
    Font(R.font.trirong_semibold, FontWeight.SemiBold),
    Font(R.font.trirong_semibold, FontWeight.Bold),
)

object XeType {
    val LargeTitle = TextStyle(fontFamily = XeSerif, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, letterSpacing = (-0.4).sp, lineHeight = 42.sp)
    val Title = TextStyle(fontFamily = XeSerif, fontWeight = FontWeight.Medium, fontSize = 22.sp, letterSpacing = (-0.2).sp)
    val Headline = TextStyle(fontFamily = XeFont, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
    val Body = TextStyle(fontFamily = XeFont, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp)
    val Caption = TextStyle(fontFamily = XeFont, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val Label = TextStyle(fontFamily = XeFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = (-0.1).sp)
}

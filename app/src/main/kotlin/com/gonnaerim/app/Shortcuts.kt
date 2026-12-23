package com.gonnaerim.app

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.gonnaerim.app.ui.HomeRoutes
import com.gonnaerim.app.ui.RouteCard

/** 앱 아이콘을 길게 누르면 나오는 바로가기와 홈 화면 바로가기. 누르면 그 길로 바로 출발한다. */
object Shortcuts {
    private const val MAX = 3

    fun update(context: Context, home: HomeRoutes) {
        val cards = (listOfNotNull(home.best) + home.others).filterNot { it.reversed }.sortedByDescending { it.route.pinned }.take(MAX)
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, cards.map { build(context, it) }) }
    }

    fun pin(context: Context, card: RouteCard) {
        if (ShortcutManagerCompat.isRequestPinShortcutSupported(context)) ShortcutManagerCompat.requestPinShortcut(context, build(context, card), null)
    }

    /** 이름이 없으면 어디서 어디로 가는 길인지 드러나게(같은 목적지가 여럿일 수 있다) */
    private fun label(c: RouteCard) = if (c.route.name != null || !c.subtitle.contains(" → ")) c.title else c.subtitle.substringBefore(" · ")

    private fun build(context: Context, c: RouteCard) = ShortcutInfoCompat.Builder(context, c.route.id)
        .setShortLabel(label(c))
        .setLongLabel("${label(c)} 출발")
        .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
        .setIntent(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(MainActivity.EXTRA_ROUTE, c.route.id))
        .build()
}

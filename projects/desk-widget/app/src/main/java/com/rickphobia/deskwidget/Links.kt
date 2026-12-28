package com.rickphobia.deskwidget

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

fun DeskApp.jumpNeed(needId: String): Boolean {
    val state = store.state
    val need =
        state.needs.answer
            ?.rows
            ?.firstOrNull { it.id == needId }
    val target =
        need?.let {
            jump(
                it,
                state.tasks.answer
                    ?.cards
                    .orEmpty(),
            )
        }
    return target != null && target !is Jump.Card && openJump(target)
}

fun Context.openPage(): Boolean = openUrl(Config.page.toString())

fun Context.openJump(target: Jump): Boolean =
    when (target) {
        is Jump.Web -> openUrl(target.url)
        is Jump.App -> openApp(target.pkg) || openUrl(target.fallbackUrl)
        is Jump.Card -> false
    }

private fun Context.openApp(pkg: String): Boolean =
    try {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

private fun Context.openUrl(url: String): Boolean =
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

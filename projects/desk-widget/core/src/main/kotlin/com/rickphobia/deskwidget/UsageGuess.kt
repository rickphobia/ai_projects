package com.rickphobia.deskwidget

private const val ALL = "all"

/** The usage part of a guess: the presets, what is kept, and who may use an account. */
internal fun Answer.usageGuess(change: Change): Answer =
    when (change) {
        is Change.Preset -> {
            val ended = usage.accounts.map { it.copy(up = false) }
            copy(usage = usage.preset(change.preset).copy(accounts = ended))
        }

        is Change.UseAll -> {
            val up = usage.accounts.map { it.copy(up = it.plan in change.plans) }
            copy(usage = usage.preset(ALL).copy(accounts = up))
        }

        is Change.Keep -> {
            kept(change)
        }

        is Change.Used -> {
            val touched = { account: Account -> usage.of(account)?.plan == change.plan }
            copy(
                accounts = accounts.map { if (touched(it)) it.copy(use = it.use.copy(on = change.used)) else it },
                usage =
                    usage.copy(
                        accounts =
                            usage.accounts.map {
                                if (it.plan == change.plan) it.copy(used = change.used) else it
                            },
                    ),
            )
        }

        else -> {
            this
        }
    }

private fun Usage.preset(value: String) = copy(presets = presets.map { it.copy(on = it.value == value) })

private fun Answer.kept(change: Change.Keep): Answer {
    val plans =
        usage.keep.map { plan ->
            if (plan.plan != change.plan) return@map plan
            plan.copy(
                numbers = plan.numbers.map { if (it.window == change.window) it.copy(value = change.keep) else it },
            )
        }
    val lines =
        accounts.map { account ->
            if (usage.keepPlan(account) != change.plan) return@map account
            val kept = account.kept
            account.copy(
                kept = if (change.window == WEEK) kept.copy(week = change.keep) else kept.copy(five = change.keep),
            )
        }
    return copy(accounts = lines, usage = usage.copy(keep = plans))
}

/**
 * The account's name at the door, as in "Use it all". Two plans can each have an account of the same name, so a Codex
 * account always has its plan in front.
 */
internal val Account.key: String?
    get() =
        when {
            plan == "claude" -> plan
            id == null || ':' in id -> id
            plan == "codex" -> "codex:$id"
            else -> id
        }

/** The switches of [account]. A helper account has none of its own: it shares those of all helpers. */
internal fun Usage.of(account: Account): PlanUse? {
    val key = account.key ?: return null
    return accounts.firstOrNull { it.plan == key }
        ?: accounts.firstOrNull { it.plan == HELPERS }?.takeIf { sharedWith(account.use.shared) != null }
}

/** The plan whose kept numbers count for [account]. */
internal fun Usage.keepPlan(account: Account): String? =
    of(account)?.keepPlan ?: keep.firstOrNull { it.plan != null && it.plan == account.plan }?.plan

/** With whom a setting is shared, or null when it isn't. */
internal fun sharedWith(shared: String?): String? =
    when (shared) {
        null, "", "false" -> null
        "true" -> "other accounts"
        else -> shared
    }

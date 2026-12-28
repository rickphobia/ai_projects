package com.rickphobia.deskwidget

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How much of each plan is kept, and what may be used up. */
@Serializable
data class Usage(
    val words: String? = null,
    val note: String? = null,
    val most: Int? = null,
    val step: Int? = null,
    val presets: List<Option> = emptyList(),
    val ticks: List<Tick> = emptyList(),
    val ends: List<Option> = emptyList(),
    val keep: List<PlanKeep> = emptyList(),
    val accounts: List<PlanUse> = emptyList(),
)

/** A plan that "Use it all" may use up. */
@Serializable
data class Tick(
    val plan: String? = null,
    val name: String? = null,
    val text: String? = null,
    val refills: Double? = null,
    val on: Boolean? = null,
    val who: String? = null,
    val stops: String? = null,
)

@Serializable
data class PlanKeep(
    val plan: String? = null,
    val name: String? = null,
    val numbers: List<KeepNumber> = emptyList(),
)

@Serializable
data class KeepNumber(
    val window: String? = null,
    val value: Int? = null,
)

/** One account's switches. [plan] is the name the door takes; "helpers" stands for all helper accounts together. */
@Serializable
data class PlanUse(
    val plan: String? = null,
    val name: String? = null,
    val used: Boolean? = null,
    val up: Boolean? = null,
    @SerialName("can_up") val canUp: Boolean? = null,
    @SerialName("keep_plan") val keepPlan: String? = null,
)

/** Who runs, builds and checks. */
@Serializable
data class Roles(
    val words: String? = null,
    val touched: Boolean? = null,
    val rows: List<Role> = emptyList(),
)

@Serializable
data class Role(
    val role: String? = null,
    val name: String? = null,
    val about: String? = null,
    val now: String? = null,
    val next: String? = null,
    val ais: List<Ai> = emptyList(),
    val more: List<Ai> = emptyList(),
)

@Serializable
data class Ai(
    val ai: String? = null,
    val name: String? = null,
    val text: String? = null,
    val effort: String? = null,
    val default: String? = null,
    val efforts: List<String> = emptyList(),
)

package de.luma.calendar.model

import java.time.LocalDate

data class PartnerDay(val type: ShiftType?, val together: Boolean)

data class PartnerView(val plan: ShiftPlan, val days: Map<LocalDate, PartnerDay>) {
    operator fun get(date: LocalDate): PartnerDay? = days[date]
}

object ShiftPartner {
    fun plan(plans: List<ShiftPlan>): ShiftPlan? = plans.firstOrNull { it.partner && it.enabled }

    fun enabled(plans: List<ShiftPlan>, id: Long, on: Boolean): List<ShiftPlan> {
        val partner = on && plans.any { it.id == id && it.partner }
        return plans.map { if (it.id == id) it.copy(enabled = on) else if (partner && it.partner) it.copy(enabled = false) else it }
    }

    fun imported(current: List<ShiftPlan>, added: List<ShiftPlan>): List<ShiftPlan> {
        var taken = current.any { it.partner && it.enabled }
        return added.map { plan -> val second = plan.partner && taken; if (plan.partner) taken = true; if (second) plan.copy(enabled = false) else plan }
    }

    fun saved(current: List<ShiftPlan>, value: ShiftPlan): List<ShiftPlan> {
        val others = if (value.partner && value.enabled) current.map { if (it.id != value.id && it.partner) it.copy(enabled = false) else it } else current
        return if (others.any { it.id == value.id }) others.map { if (it.id == value.id) value else it } else others + value
    }

    fun marked(type: ShiftType?): ShiftType? = type?.takeIf { it.shown && !(it.off && !it.credit) }

    fun view(plans: List<ShiftPlan>, from: LocalDate, until: LocalDate): PartnerView? {
        val partner = plan(plans) ?: return null
        if (until <= from) return null
        val theirs = runCatching { partner.days(from, until) }.getOrNull() ?: return null
        val own = ShiftEngine.own(plans)
        val together = if (own.isEmpty()) emptySet() else runCatching { ShiftWork.freeTogether(own + partner, from, until) }.getOrDefault(emptyList())
            .flatMapTo(HashSet()) { (a, b) -> generateSequence(a) { it.plusDays(1) }.takeWhile { it <= b }.toList() }
        val days = HashMap<LocalDate, PartnerDay>()
        theirs.forEach { day ->
            val type = marked(day.type)
            val free = day.date in together
            if (type != null || free) days[day.date] = PartnerDay(type, free)
        }
        return PartnerView(partner, days)
    }
}

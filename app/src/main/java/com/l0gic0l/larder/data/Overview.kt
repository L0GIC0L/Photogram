package com.l0gic0l.larder.data

import com.l0gic0l.larder.domain.CookIdea
import com.l0gic0l.larder.domain.CookIdeas
import com.l0gic0l.larder.domain.Ingredient
import com.l0gic0l.larder.domain.Kind
import java.time.LocalDate

/** What Home and the home-screen widget show: food to use soon, what to cook with it, and return windows about to close. */
data class Overview(
    /** Food due in the next [SOON_DAYS] days, soonest first. */
    val useSoon: List<ItemEntity>,
    /** How much food is already past its date. */
    val pastDate: Int,
    val ideas: List<CookIdea>,
    /** Return windows closing in the next [RETURN_DAYS] days, soonest first. */
    val returns: List<ItemEntity>,
) {
    /** "2 items past their date", or null when nothing is. */
    val pastDateNote: String? get() = when (pastDate) {
        0 -> null
        1 -> "1 item past its date"
        else -> "$pastDate items past their date"
    }

    companion object {
        /** As in the Pantry's "Use soon". */
        const val SOON_DAYS = 3L
        const val RETURN_DAYS = 7L

        fun of(active: List<ItemEntity>, today: LocalDate): Overview {
            val food = active.filter { it.kind == Kind.FOOD }
            fun within(d: LocalDate?, days: Long) = d != null && !d.isBefore(today) && !d.isAfter(today.plusDays(days))
            return Overview(
                useSoon = food.filter { within(it.expiryDate, SOON_DAYS) }.sortedBy { it.expiryDate },
                pastDate = food.count { it.expiryDate?.isBefore(today) == true },
                ideas = CookIdeas.suggest(food.map { Ingredient(it.id, it.name, it.category, it.expiryDate) }, today),
                returns = active.filter { within(it.returnBy, RETURN_DAYS) }.sortedBy { it.returnBy },
            )
        }
    }
}

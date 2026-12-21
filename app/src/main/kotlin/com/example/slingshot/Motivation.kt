package com.example.slingshot

import android.content.Context
import android.content.SharedPreferences

/** Today's numbers, shared by the Todo card and Boo's room. Counts and tile states only, no titles. */
data class MissionStats(
    val done: Int,
    val total: Int,
    val open: Int,
    val overdue: Int,
    val goal: Int,
    val streak: Int,
    val tiles: List<Int>
) {
    val goalMet: Boolean get() = done >= goal

    /** One short line that nudges you toward the next step. */
    val line: String
        get() = when {
            open == 0 && done == 0 -> "Empty list. Add one thing before you forget it."
            overdue > 0 -> "$overdue overdue. Boo has noticed."
            goalMet -> "Goal crushed. Boss fight unlocked."
            done == 0 && streak > 0 -> "Streak of $streak on the line. Finish one now."
            else -> "${goal - done} to go. Start with the smallest."
        }
}

object Motivation {
    private const val KEY_GOAL = "day_goal"

    fun goal(p: SharedPreferences): Int = p.getInt(KEY_GOAL, 3).coerceIn(1, 12)

    fun setGoal(p: SharedPreferences, n: Int) {
        p.edit().putInt(KEY_GOAL, n.coerceIn(1, 12)).apply()
    }

    fun stats(ctx: Context, p: SharedPreferences): MissionStats {
        val all = TaskStore.all()
        val open = all.filter { !it.done }
        val overdue = open.filter { t -> t.due?.let { Dates.dayDiff(it) < 0 } == true }
        val todayOpen = open.filter { t -> t.due?.let { Dates.dayDiff(it) == 0 } == true }
        val doneToday = all.filter { t -> t.done && t.doneAt?.let { Dates.dayDiff(it) == 0 } == true }

        val tiles = ArrayList<Int>()
        doneToday.forEach { _ -> tiles.add(TaskTiles.DONE) }
        todayOpen.forEach { _ -> tiles.add(TaskTiles.OPEN) }
        overdue.forEach { _ -> tiles.add(TaskTiles.OVERDUE) }

        return MissionStats(
            done = doneToday.size,
            total = overdue.size + todayOpen.size + doneToday.size,
            open = open.size,
            overdue = overdue.size,
            goal = goal(p),
            streak = Game.streak(ctx),
            tiles = tiles
        )
    }
}

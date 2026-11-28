package app.gymcel.domain

import kotlinx.serialization.Serializable

/**
 * Unilateral exercises log every side as its own set — 1L, 1R, 2L, 2R … — so the left and right
 * can carry different weights and reps. Two-sided exercises have no side on their sets.
 */
@Serializable
enum class Side { L, R }

fun Side.other() = if (this == Side.L) Side.R else Side.L

/** A set that can belong to one side of a unilateral exercise. */
interface Sided<T> {
    val side: Side?

    /** This set on [side]; [fresh] gives the result a new id (for the copy made when splitting). */
    fun sided(side: Side?, fresh: Boolean = false): T
}

/** Turns every set without a side into a left and a right set with the same values. */
fun <T : Sided<T>> List<T>.split(): List<T> =
    if (none { it.side == null }) this
    else flatMap { if (it.side != null) listOf(it) else listOf(it.sided(Side.L), it.sided(Side.R, fresh = true)) }

/**
 * Joins the n-th left and n-th right set back into one set (switching unilateral off). The left one
 * is kept unless [preferRight] says otherwise; sets without a partner stay.
 */
fun <T : Sided<T>> List<T>.join(preferRight: (l: T, r: T) -> Boolean = { _, _ -> false }): List<T> {
    if (none { it.side != null }) return this
    val ls = indices.filter { this[it].side == Side.L }
    val rs = indices.filter { this[it].side == Side.R }
    val drop = BooleanArray(size)
    for (n in 0 until minOf(ls.size, rs.size)) {
        if (preferRight(this[ls[n]], this[rs[n]])) drop[ls[n]] = true else drop[rs[n]] = true
    }
    return indices.filter { !drop[it] }.map { this[it].sided(null) }
}

/** Switches a set list to unilateral or back. */
fun <T : Sided<T>> List<T>.withUni(uni: Boolean, preferRight: (l: T, r: T) -> Boolean = { _, _ -> false }) =
    if (uni) split() else join(preferRight)

/** Repairs sides after loading: unilateral sets all get a side (older data meant "same on both sides"), others none. */
fun <T : Sided<T>> List<T>.normSides(uni: Boolean): List<T> =
    if (uni) split() else if (any { it.side != null }) map { it.sided(null) } else this

/**
 * Puts each left/right pair in the order the user does them — [first] side, then the other — keeping
 * pairs in their order. Lists that aren't fully sided (two-sided exercises) are left as they are.
 */
fun <T : Sided<T>> List<T>.sideOrdered(first: Side): List<T> {
    if (isEmpty() || any { it.side == null }) return this
    val a = filter { it.side == first }
    val b = filter { it.side != first }
    val out = ArrayList<T>(size)
    for (n in 0 until maxOf(a.size, b.size)) { a.getOrNull(n)?.let(out::add); b.getOrNull(n)?.let(out::add) }
    return if (out == this) this else out
}

/** The number shown for each set: 1, 2, 3 … or, counted per side, 1, 1, 2, 2 … */
fun setNumbers(sides: List<Side?>): List<Int> {
    var l = 0
    var r = 0
    var n = 0
    return sides.map { when (it) { Side.L -> ++l; Side.R -> ++r; null -> ++n } }
}

fun setLabel(sides: List<Side?>, i: Int): String {
    val side = sides.getOrNull(i)
    return "${setNumbers(sides).getOrElse(i) { i + 1 }}${side?.name.orEmpty()}"
}

/** How many sets a list holds when a left + right pair counts as one set. */
fun <T> countSets(sets: List<T>, side: (T) -> Side?, pred: (T) -> Boolean = { true }): Int {
    var n = 0
    var l = 0
    var r = 0
    for (x in sets) if (pred(x)) when (side(x)) { Side.L -> l++; Side.R -> r++; null -> n++ }
    return n + maxOf(l, r)
}

/** Index of the set on the other side with the same number as set [i], or -1. */
fun partnerOf(sides: List<Side?>, i: Int): Int {
    val side = sides.getOrNull(i) ?: return -1
    val n = setNumbers(sides)[i]
    var c = 0
    for (j in sides.indices) if (sides[j] == side.other() && ++c == n) return j
    return -1
}

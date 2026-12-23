/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

/**
 * Where each category level stands in an order of its own, such as the declaration of an enum, or the size of a number. Two sets of
 * levels of one [family] can join and keep that order, also when each of them holds only some of the levels.
 */
internal class LevelRanks(private val family: Any, private val ranks: Map<String, Double>) {
    private fun sorted(levels: Collection<String>): List<String> = levels.sortedBy { ranks[it] ?: Double.MAX_VALUE }

    companion object {
        /** The levels of all [parts]: the [first] ones, then the others in the order they share, or else as they appear. */
        fun join(parts: List<Values>, first: List<String>? = null, isNatural: Boolean = false): List<String> {
            val found = LinkedHashSet<String>()
            for (part in parts) part.order?.let { found += it } ?: part.categories!!.forEach { c -> if (c != null) found += c }
            return arrange(found, parts, first, isNatural)
        }

        /** [levels] in the order that [parts] share, after the [first] ones. */
        fun arrange(levels: Collection<String>, parts: List<Values>, first: List<String>?, isNatural: Boolean): List<String> {
            val given = first.orEmpty()
            val rest = if (given.isEmpty()) levels else given.toSet().let { known -> levels.filter { it !in known } }
            return given + when {
                isNatural -> rest.sortedWith(NaturalOrder)
                else -> of(parts)?.sorted(rest) ?: rest
            }
        }

        // The ranks of all levels, or null when a part has none or belongs to another family.
        private fun of(parts: List<Values>): LevelRanks? {
            val all = parts.map { it.ranks ?: return null }
            val family = all.firstOrNull()?.family ?: return null
            if (all.any { it.family != family }) return null
            return all.singleOrNull() ?: LevelRanks(family, HashMap<String, Double>().also { for (r in all) it += r.ranks })
        }
    }
}

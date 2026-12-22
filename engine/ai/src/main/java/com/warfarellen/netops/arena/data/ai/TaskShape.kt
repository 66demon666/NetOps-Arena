package com.warfarellen.netops.arena.data.ai

/** Order tasks are solvable only when [order] is a permutation of the option indices. */
internal fun isValidSequence(options: List<String>, order: List<Int>): Boolean =
    options.size >= 3 && order.size == options.size && order.toSet() == options.indices.toSet()

/**
 * Pairs are graded by position, so every side must be unique: with two equal right-hand texts
 * a visibly correct match could be graded as wrong.
 */
internal fun areValidPairs(pairs: List<Pair<String, String>>): Boolean =
    pairs.size >= 2 && pairs.distinctBy { it.first }.size == pairs.size && pairs.distinctBy { it.second }.size == pairs.size

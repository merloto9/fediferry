/*
 * FediFerry — share a meme screenshot straight to Mastodon.
 * Copyright (C) 2026 Jasper Ramthun
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package app.fediferry.insights

import app.fediferry.api.ActiveHashtagDto
import app.fediferry.api.PostStatsDto
import app.fediferry.data.model.Hashtags
import kotlin.math.exp
import kotlin.math.ln

/** Why a hashtag is offered. */
sealed interface HashtagReason {
    /** [posts] earlier posts had it together with [tag], which is picked already. */
    data class GoesWith(val tag: String, val posts: Int) : HashtagReason
    /** Its [posts] earlier posts got clearly more than others. */
    data class DoesWell(val posts: Int) : HashtagReason
    /** Used [uses] times on the instance in about the past week. */
    data class Active(val uses: Int) : HashtagReason
    /** The user's own, used [times] times so far. */
    data class Mine(val times: Int) : HashtagReason
}

data class HashtagIdea(val tag: String, val why: HashtagReason)

/**
 * Finds hashtags for a post. What the account's own posts say shows what went
 * together, not what caused it: a tag may do well because its pictures did.
 * So this only suggests, and stays silent where the posts say too little.
 *
 * `posts` are always one channel's, `list` is the user's own hashtags, whose
 * spelling wins.
 */
object HashtagAdvice {

    /** Fewer posts than this say nothing about any hashtag. */
    const val MIN_POSTS = 10

    /**
     * The best of the others, at most [n], without those in [picked]: first
     * what is offered for more than one reason, then each kind in turn. Of the
     * [active] ones only the user's own ([mine]): a trend is no reason by itself.
     * Room left over goes to the user's most used, which are known from the
     * first day, also offline and on a channel with few posts.
     */
    fun forYou(
        together: List<HashtagIdea>,
        well: List<HashtagIdea>,
        active: List<HashtagIdea>,
        mine: List<HashtagIdea>,
        picked: List<String>,
        n: Int = 8,
    ): List<HashtagIdea> {
        val own = mine.map { Hashtags.key(it.tag) }.toSet()
        val kinds = listOf(together, well, active.filter { Hashtags.key(it.tag) in own })
            .map { kind -> kind.filterNot { Hashtags.contains(picked, it.tag) } }
        val reasons = kinds.flatten().groupingBy { Hashtags.key(it.tag) }.eachCount()
        val inTurn = (0 until (kinds.maxOfOrNull { it.size } ?: 0)).flatMap { i -> kinds.mapNotNull { it.getOrNull(i) } }
        val best = inTurn.distinctBy { Hashtags.key(it.tag) }.sortedByDescending { reasons.getValue(Hashtags.key(it.tag)) }
        val used = mine.filter { (it.why as? HashtagReason.Mine)?.times != 0 && !Hashtags.contains(picked, it.tag) }
        return (best + used).distinctBy { Hashtags.key(it.tag) }.take(n)
    }

    /**
     * Every hashtag that is the user's: the [list], and those used without
     * being on it — in [posts], of any channel, or counted in [uses] (by
     * [Hashtags.key], which has lost the spelling). Most used first.
     */
    fun mine(list: List<String>, uses: Map<String, Int>, posts: List<PostStatsDto>): List<HashtagIdea> {
        val inPosts = posts.flatMap { it.hashtags.distinctBy(Hashtags::key) }.groupBy(Hashtags::key)
        val spelled = list.associateBy(Hashtags::key)
        val used = uses.filterValues { it > 0 }
        val tags = (spelled.keys + inPosts.keys + used.keys).associateWith { key ->
            spelled[key] ?: inPosts[key]?.let(::mostCommon) ?: "#$key"
        }
        // The same post may be in both counts, so they are not added up.
        val times = tags.keys.associateWith { maxOf(uses[it] ?: 0, inPosts[it]?.size ?: 0) }
        return Hashtags.sortedByUse(tags.values.toList(), times).map { HashtagIdea(it, HashtagReason.Mine(times.getValue(Hashtags.key(it)))) }
    }

    fun active(tags: List<ActiveHashtagDto>, list: List<String>): List<HashtagIdea> =
        tags.map { found -> HashtagIdea(list.firstOrNull { it.equals(found.tag, ignoreCase = true) } ?: found.tag, HashtagReason.Active(found.uses)) }

    /** Those of [ideas] that [query] is in: ones that start with it first, otherwise in the same order. */
    fun search(ideas: List<HashtagIdea>, query: String): List<HashtagIdea> {
        val key = Hashtags.normalize(query)?.let(Hashtags::key) ?: return emptyList()
        return ideas.filter { key in Hashtags.key(it.tag) }.sortedByDescending { Hashtags.key(it.tag).startsWith(key) }
    }

    /**
     * Hashtags whose posts got clearly more than usual, best first. Medians,
     * so one post that took off does not carry its tags; and few posts count
     * for less, pulled towards the usual.
     */
    fun doingWell(posts: List<PostStatsDto>, list: List<String>, now: Long): List<HashtagIdea> {
        // A post of today has not got what it will get yet.
        val settled = posts.filter { it.createdAt <= now - SETTLE_MS }
        if (settled.size < MIN_POSTS) return emptyList()
        val usual = median(settled.map(::got))
        return settled.flatMap { p -> p.hashtags.map(Hashtags::key).distinct().map { it to got(p) } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size >= MIN_TOGETHER }
            .map { (key, values) ->
                val trust = values.size.toDouble() / (values.size + DOUBT)
                Triple(key, values.size, exp(trust * (median(values) - usual)))
            }
            .filter { it.third >= CLEARLY }
            .sortedWith(compareByDescending<Triple<String, Int, Double>> { it.third }.thenBy { it.first })
            .map { (key, count, _) -> HashtagIdea(spelling(key, list, posts), HashtagReason.DoesWell(count)) }
    }

    /** Hashtags that posts with a [picked] one usually had too, and more often than posts in general. */
    fun goingTogether(posts: List<PostStatsDto>, list: List<String>, picked: List<String>): List<HashtagIdea> {
        if (posts.size < MIN_POSTS) return emptyList()
        val tagsOf = posts.map { p -> p.hashtags.map(Hashtags::key).toSet() }
        val best = mutableMapOf<String, Pair<Double, HashtagReason>>()
        for (tag in picked) {
            val with = tagsOf.filter { Hashtags.key(tag) in it }
            with.flatten().groupingBy { it }.eachCount().forEach { (key, count) ->
                val share = count.toDouble() / with.size
                val anyway = tagsOf.count { key in it }.toDouble() / tagsOf.size
                if (Hashtags.contains(picked, "#$key") || count < MIN_TOGETHER || share < USUALLY || share < anyway * CLEARLY) return@forEach
                if (share > (best[key]?.first ?: 0.0)) best[key] = share to HashtagReason.GoesWith(tag, count)
            }
        }
        return best.entries.sortedWith(compareByDescending<Map.Entry<String, Pair<Double, HashtagReason>>> { it.value.first }.thenBy { it.key })
            .map { HashtagIdea(spelling(it.key, list, posts), it.value.second) }
    }

    /** As the user's list has it, or else as it was posted most often. */
    private fun spelling(key: String, list: List<String>, posts: List<PostStatsDto>): String =
        list.firstOrNull { Hashtags.key(it) == key }
            ?: mostCommon(posts.flatMap { it.hashtags }.filter { Hashtags.key(it) == key })

    private fun mostCommon(spellings: List<String>): String = spellings.groupingBy { it }.eachCount().maxBy { it.value }.key

    /** Twice as much counts the same at 5 as at 500. */
    private fun got(post: PostStatsDto): Double = ln(1.0 + post.engagement)

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
    }

    private const val MIN_TOGETHER = 3
    private const val DOUBT = 3.0
    private const val CLEARLY = 1.15
    private const val USUALLY = 0.4
    private const val SETTLE_MS = 24 * 60 * 60 * 1000L
}

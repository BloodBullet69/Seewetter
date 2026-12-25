package app.seewetter.scene

import app.seewetter.scene.Wildlife.Moment
import app.seewetter.scene.Wildlife.Occurrence
import app.seewetter.scene.Wildlife.Visitor

/**
 * Who is about at a live lake. [Wildlife] decides who may be there; for the widget that is enough, since nobody sees one
 * picture follow the other. Here nobody appears out of nothing or vanishes: everyone comes in from the side, stays, and
 * goes again, and what has begun takes its course, even if weather or clock change their mind meanwhile.
 */
internal class Visits(private val view: View) {
    private enum class Stay { AWAY, COMING, HERE, LEAVING }

    /** [pace] in columns per tick; [entry] and [exit] are the ways from beyond the edge of the picture. */
    private class Trip(val pace: Float, val entry: Float, val exit: Float) {
        var stay = Stay.AWAY
        var way = 0f

        fun step() {
            if (stay == Stay.COMING) { way -= pace; if (way <= 0f) { way = 0f; stay = Stay.HERE } }
            if (stay == Stay.LEAVING) { way += pace; if (way >= exit) { way = 0f; stay = Stay.AWAY } }
        }

        fun wish(there: Boolean, atOnce: Boolean) {
            if (atOnce) { stay = if (there) Stay.HERE else Stay.AWAY; way = 0f }
            else if (there && stay == Stay.AWAY) { stay = Stay.COMING; way = entry }
            else if (!there && stay == Stay.HERE) stay = Stay.LEAVING
        }
    }

    private val left = view.left
    private val right = view.right

    private val trips: Array<Trip?> = Array(Visitor.entries.size) { i ->
        when (Visitor.entries[i]) {
            Visitor.BIRDS -> Trip(1.6f, 222f - left, right - 72f)
            Visitor.BATS -> Trip(2.2f, right - 112f, right - 112f)
            Visitor.BUTTERFLIES -> maxOf(90f - left, right - 212f).let { Trip(0.9f, it, it) }
            Visitor.HERON -> (100f - left).let { Trip(0.2f, it, it) }
            // The way of both deer and stag; whoever is out of sight earlier just waits there.
            Visitor.DEER -> maxOf(50f - left, right - 194f).let { Trip(0.35f, it, it) }
            Visitor.CAT -> Trip(0.25f, 36f, 36f)
            else -> null
        }
    }

    /** Where they come from: -1 for the left, 1 for the right side. */
    private fun side(visitor: Visitor): Int = when (visitor) {
        Visitor.BIRDS -> if (trips[visitor.ordinal]!!.stay == Stay.LEAVING) 1 else -1
        Visitor.HERON -> -1
        Visitor.DEER -> if (deerInTheMeadow) 1 else -1
        else -> 1
    }

    fun here(visitor: Visitor) = trips[visitor.ordinal]?.let { it.stay != Stay.AWAY } ?: false
    fun leaves(visitor: Visitor) = trips[visitor.ordinal]?.stay == Stay.LEAVING

    /** Columns aside of the usual place; for the cat at the window rows below it. */
    fun aside(visitor: Visitor): Int = trips[visitor.ordinal]?.let { trip ->
        if (visitor == Visitor.CAT && catInside) minOf(Math.round(trip.way), 3) else side(visitor) * Math.round(trip.way)
    } ?: 0

    private var catInside = false
    val catInWindow get() = here(Visitor.CAT) && catInside
    val catOnJetty get() = here(Visitor.CAT) && !catInside

    var deerInTheMeadow = false
        private set

    // ---- Ducks and balloon cross the whole picture ------------------------------------------------------------------

    /** How far the ducks have come, counted as [Details.ducks] does, or null. */
    var ducks: Float? = null
        private set
    var ducklings = 0
        private set
    private var ducksWanted = false
    private var ducksBeen = false
    private var ducksFrom = 0f
    private var ducksTo = 0f

    /** Progress of the balloon from one edge to the other, or null. */
    var balloon: Float? = null
        private set
    private var climb = 0f

    /** Midsummer nights; one after the other they begin to glow. */
    var fireflies = 0f
        private set
    private var swarm = 0f

    // ---- Moments ----------------------------------------------------------------------------------------------------

    private class Course { var from = 0; var until = Int.MIN_VALUE; var seed = 0 }

    private val courses = Array(Moment.entries.size) { Course() }
    private var tick = 0
    private var wild: Wildlife? = null

    /** Ages at which something is still, or again, out of sight of a wide view. */
    private fun first(moment: Moment) = when (moment) {
        Moment.PLANE -> ((left - 4f) / Details.PLANE_SPEED).toInt()
        Moment.SATELLITE -> ((left - 20f) / Details.SATELLITE_X).toInt()
        Moment.GEESE -> (minOf(left + 14f, SCENE_WIDTH + 12f - right) / Details.GEESE_SPEED).toInt()
        else -> 0
    }

    private fun end(moment: Moment) = when (moment) {
        Moment.PLANE -> ((right + 82f) / Details.PLANE_SPEED).toInt()
        Moment.SATELLITE -> ((right - 18f) / Details.SATELLITE_X).toInt()
        Moment.GEESE -> (maxOf(right + 54f, SCENE_WIDTH + 48f - left) / Details.GEESE_SPEED).toInt()
        else -> moment.length
    }

    fun now(moment: Moment): Occurrence? = courses[moment.ordinal].let { if (tick <= it.until) Occurrence(tick - it.from, it.seed) else null }

    /** Asked once for every new picture of the distance. With [atOnce] everyone is where they would be by now. */
    fun ask(wild: Wildlife, state: SceneState, atOnce: Boolean) {
        this.wild = wild
        for (visitor in Visitor.entries) {
            val trip = trips[visitor.ordinal] ?: continue
            val there = visitor in wild.visitors
            if (atOnce || trip.stay == Stay.AWAY) {
                if (visitor == Visitor.CAT) catInside = wild.catInWindow
                if (visitor == Visitor.DEER) deerInTheMeadow = state.weather.fog >= 0.4f
            }
            // A cat that has to change between sill and jetty leaves first.
            trip.wish(there && (visitor != Visitor.CAT || !there || catInside == wild.catInWindow), atOnce)
        }
        val swims = Visitor.DUCKS in wild.visitors
        ducksWanted = swims
        if (!swims) ducksBeen = false
        if (atOnce) { ducks = null; ducksBeen = false }
        if (swims && ducks == null && !ducksBeen) {
            val rightwards = state.date.dayOfMonth % 2 == 0
            ducksFrom = if (rightwards) left - 12f else SCENE_WIDTH - 12f - right
            ducksTo = if (rightwards) right + 75f else SCENE_WIDTH - left + 75f
            ducksBeen = true
            ducklings = wild.ducklings
            ducks = if (atOnce) lerp(ducksFrom, ducksTo, wild.minutesHere(Visitor.DUCKS) / Visitor.DUCKS.minutes) else ducksFrom
        }
        val flight = wild.balloon
        climb = 1f / ((if (state.hour < state.noon) 1.9f else 2.2f) * Loop.TICKS_PER_HOUR)
        if (atOnce) balloon = flight else if (balloon == null && flight != null && flight < 0.2f) balloon = 0f
        swarm = wild.fireflies
        if (atOnce) { fireflies = swarm; for (course in courses) course.until = Int.MIN_VALUE }
    }

    /** One tick on. */
    fun step(tick: Int) {
        this.tick = tick
        for (trip in trips) trip?.step()
        ducks?.let { at -> (at + (ducksTo - ducksFrom) / DUCK_TICKS * if (ducksWanted) 1f else 6f).let { ducks = if (it > ducksTo) null else it } }
        balloon?.let { at -> (at + climb).let { balloon = if (it > 1f) null else it } }
        fireflies = if (fireflies < swarm) minOf(fireflies + GLOW, swarm) else maxOf(fireflies - GLOW, swarm)
        val wild = wild ?: return
        for (moment in Moment.entries) {
            val course = courses[moment.ordinal]
            if (tick <= course.until) continue
            val begun = wild.now(moment, tick) ?: continue
            // Only what begins right now, not what would have been under way for a while.
            if (begun.age > 0) continue
            course.from = tick - first(moment)
            course.until = course.from + end(moment)
            course.seed = begun.seed
        }
    }

    private companion object {
        const val DUCK_TICKS = 26 * 60_000 / Loop.TICK_MILLIS

        /** So much of the swarm more or less per tick: all of it within two minutes. */
        const val GLOW = 1f / 600
    }
}

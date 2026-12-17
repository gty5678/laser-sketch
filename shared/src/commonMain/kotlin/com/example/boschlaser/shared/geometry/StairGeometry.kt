package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.*

/** Shared linework for canvas, magnifier and CAD. Split sloping edges exactly at the cut height. */
data class StairLine(val start: Vec2, val end: Vec2, val dashed: Boolean, val flightIndex: Int? = null)
object StairGeometry {
    const val CUT_HEIGHT = 1200.0

    /** Nearest axis rotation in degrees (0/90/180/270); ties prefer horizontal, like wall straightening. */
    fun alignedRotation(rotation: Double): Double {
        require(rotation.isFinite())
        val angle = ((rotation % 360.0) + 360.0) % 360.0
        val quadrant = kotlin.math.floor(angle / 90.0).toInt()
        val offset = angle - quadrant * 90.0
        val axis = when {
            offset < 45.0 -> quadrant
            offset > 45.0 -> quadrant + 1
            quadrant % 2 == 0 -> quadrant
            else -> quadrant + 1
        }
        return (axis * 90 % 360).toDouble()
    }

    /** Closed world-space outline of the occupied area; a return stair keeps its well gap open. */
    fun footprint(stair: Stair): List<Vec2> {
        val half = stair.width / 2
        if (stair.shape == StairShape.STRAIGHT) return listOf(
            stair.world(0.0, -half), stair.world(stair.length, -half),
            stair.world(stair.length, half), stair.world(0.0, half))
        val far = stair.length + stair.landing
        val outer = stair.width * 1.5 + stair.gap
        val secondNear = half + stair.gap
        return listOf(
            stair.world(0.0, -half), stair.world(far, -half), stair.world(far, outer),
            stair.world(0.0, outer), stair.world(0.0, secondNear), stair.world(stair.length, secondNear),
            stair.world(stair.length, half), stair.world(0.0, half))
    }

    fun lines(stair: Stair, cutHeight: Double = CUT_HEIGHT): List<StairLine> {
        requireValidCut(cutHeight)
        return lines(stair, cutHeight, diagonalFlight = null)
    }

    private fun lines(stair: Stair, cutHeight: Double, diagonalFlight: Int?): List<StairLine> = buildList {
        val runs = if (stair.shape == StairShape.RETURN) 2 else 1
        val sign = if (stair.direction == StairDirection.UP) 1 else -1
        var flightIndex: Int? = null
        fun edge(x1: Double, y1: Double, z1: Double, x2: Double, y2: Double, z2: Double) {
            fun segment(a: Double, b: Double) {
                add(StairLine(stair.world(x1+(x2-x1)*a,y1+(y2-y1)*a),
                    stair.world(x1+(x2-x1)*b,y1+(y2-y1)*b), (z1+(z2-z1)*(a+b)/2)*sign > cutHeight, flightIndex))
            }
            val cut = if (z1 == z2) -1.0 else (cutHeight*sign-z1)/(z2-z1)
            if (flightIndex != diagonalFlight && cut > 0 && cut < 1) {
                segment(0.0, cut)
                segment(cut, 1.0)
            } else segment(0.0, 1.0)
        }
        for (run in 0 until runs) {
            flightIndex = run
            val y = run*(stair.width+stair.gap)
            fun x(t: Double) = if (run == 0) stair.length*t else stair.length*(1-t)
            val low = stair.rise*run/runs
            val high = stair.rise*(run+1)/runs
            for (side in listOf(-stair.width/2,stair.width/2)) edge(x(0.0),y+side,low,x(1.0),y+side,high)
            for (i in 0..stair.steps) {
                val t = i.toDouble()/stair.steps
                val z = low+(high-low)*t
                edge(x(t),y-stair.width/2,z,x(t),y+stair.width/2,z)
            }
        }
        flightIndex = null
        if (runs == 2) {
            val z = stair.rise/2
            val bottom = -stair.width/2
            val top = stair.width*1.5+stair.gap
            edge(stair.length,bottom,z,stair.length+stair.landing,bottom,z)
            edge(stair.length+stair.landing,bottom,z,stair.length+stair.landing,top,z)
            edge(stair.length+stair.landing,top,z,stair.length,top,z)
            edge(stair.length,stair.width/2,z,stair.length,stair.width/2+stair.gap,z)
        }
    }
    /** Conventional plan break: diagonal double line with a clear band through the treads. */
    fun displayLines(stair: Stair, cutHeight: Double = CUT_HEIGHT): List<StairLine> {
        val cut = planBreak(stair, cutHeight)
        val source = lines(stair, cutHeight, diagonalFlight = cut?.flight)
        if (cut == null) return source
        return buildList {
            source.forEach { line ->
                if (line.flightIndex == cut.flight) addAll(cut.clip(line, classify = true)) else add(line)
            }
            addAll(cut.markers())
        }
    }

    fun arrowShaft(stair: Stair, cutHeight: Double = CUT_HEIGHT): List<StairLine> {
        val cut = planBreak(stair, cutHeight)
        return arrow(stair).zipWithNext().flatMapIndexed { index, (start, end) ->
            val segment = StairLine(start, end, false)
            if (cut != null && index == cut.flight * 2) cut.clip(segment) else listOf(segment)
        }
    }

    private fun requireValidCut(cutHeight: Double) {
        require(cutHeight.isFinite() && cutHeight > 0.0 && cutHeight <= 100000.0)
    }

    private fun planBreak(stair: Stair, cutHeight: Double): PlanBreak? {
        requireValidCut(cutHeight)
        if (stair.direction != StairDirection.UP || stair.rise <= cutHeight) return null
        val returns = stair.shape == StairShape.RETURN
        val progress = cutHeight / stair.rise * if (returns) 2 else 1
        val flight = if (progress <= 1.0) 0 else 1
        val travel = stair.length * (progress - flight)
        // The platform provides clearance beyond the junction in either flight's local axes.
        val clearance = when {
            !returns -> minOf(travel, stair.length - travel)
            flight == 0 -> minOf(travel, stair.length - travel + stair.landing)
            else -> minOf(travel + stair.landing, stair.length - travel)
        }
        return PlanBreak(stair, flight, travel, clearance)
    }

    private class PlanBreak(private val stair: Stair, val flight: Int, private val travel: Double, clearance: Double) {
        private val runY = flight * (stair.width + stair.gap)
        private val slant = minOf(stair.width * .4, clearance * .8)
        private val halfGap = minOf(stair.width * .05, clearance * .1)
        private val centre = world(travel, 0.0)
        private val along = Geometry.normalize(world(stair.length, 0.0) - world(0.0, 0.0))
        private val across = world(0.0, 1.0) - world(0.0, 0.0)

        private fun world(x: Double, y: Double): Vec2 =
            stair.world(if (flight == 0) x else stair.length - x, runY + y)

        private fun distance(point: Vec2): Double {
            val local = point - centre
            return local.dot(along) - local.dot(across) * slant / stair.width
        }

        fun markers(): List<StairLine> = listOf(-halfGap, halfGap).map { offset ->
            StairLine(world(travel - slant / 2 + offset, -stair.width / 2),
                world(travel + slant / 2 + offset, stair.width / 2), false)
        }

        fun clip(line: StairLine, classify: Boolean = false): List<StairLine> {
            val a = distance(line.start)
            val b = distance(line.end)
            val parameters = mutableListOf(0.0, 1.0)
            if (kotlin.math.abs(b - a) > Geometry.EPSILON) {
                for (boundary in listOf(-halfGap, halfGap)) {
                    val fraction = (boundary - a) / (b - a)
                    if (fraction > 0.0 && fraction < 1.0) parameters.add(fraction)
                }
            }
            val delta = line.end - line.start
            return parameters.sorted().zipWithNext().mapNotNull { (start, end) ->
                val side = a + (b - a) * (start + end) / 2
                if (kotlin.math.abs(side) < halfGap) null else line.copy(
                    start = line.start + delta * start,
                    end = line.start + delta * end,
                    dashed = if (classify) side > 0.0 else line.dashed,
                )
            }
        }
    }

    /** Arrow always follows travel from the current floor, including DOWN. */
    fun arrow(stair: Stair): List<Vec2> = if (stair.shape == StairShape.STRAIGHT)
        listOf(stair.world(stair.length*.08,0.0),stair.world(stair.length*.92,0.0))
    else listOf(stair.world(stair.length*.08,0.0),stair.world(stair.length+stair.landing/2,0.0),
        stair.world(stair.length+stair.landing/2,stair.width+stair.gap),stair.world(stair.length*.08,stair.width+stair.gap))
}

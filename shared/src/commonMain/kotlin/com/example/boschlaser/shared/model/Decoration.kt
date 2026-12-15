package com.example.boschlaser.shared.model

import com.example.boschlaser.shared.geometry.Vec2
import kotlin.math.*

enum class DecorationCategory { PLANTS, SEATING, TABLES, BEDROOM }

enum class DecorationKind(val width: Double, val depth: Double) {
    GRASS(1600.0, 800.0), TREE(1800.0, 1800.0), SOFA(2200.0, 900.0),
    BED(1800.0, 2100.0), TABLE(1400.0, 800.0), CHAIR(500.0, 550.0),
    SHRUB(1200.0, 1200.0), PALM(2200.0, 2200.0), POTTED_PLANT(600.0, 600.0),
    SUCCULENT(500.0, 500.0), HEDGE(2400.0, 800.0),
    SECTIONAL(2800.0, 1800.0), LOVESEAT(1600.0, 900.0), LOUNGE(800.0, 1700.0), BENCH(1600.0, 500.0),
    ROUND_TABLE(1200.0, 1200.0), COFFEE_TABLE(1100.0, 650.0), DESK(1400.0, 700.0),
    DINING_SET(2400.0, 2100.0), WARDROBE(1800.0, 600.0);

    val category: DecorationCategory get() = when (this) {
        GRASS, TREE, SHRUB, PALM, POTTED_PLANT, SUCCULENT, HEDGE -> DecorationCategory.PLANTS
        SOFA, CHAIR, SECTIONAL, LOVESEAT, LOUNGE, BENCH -> DecorationCategory.SEATING
        TABLE, ROUND_TABLE, COFFEE_TABLE, DESK, DINING_SET -> DecorationCategory.TABLES
        BED, WARDROBE -> DecorationCategory.BEDROOM
    }
}

/** Independent plan symbol, with millimetre dimensions and transforms around its centre. */
data class Decoration(
    val id: String,
    val kind: DecorationKind = DecorationKind.GRASS,
    val center: Vec2 = Vec2(0.0, 0.0),
    val width: Double = kind.width,
    val depth: Double = kind.depth,
    val rotation: Double = 0.0,
    val mirrorX: Boolean = false,
    val mirrorY: Boolean = false,
) {
    init {
        require(width.isFinite() && width in 100.0..100000.0)
        require(depth.isFinite() && depth in 100.0..100000.0)
        require(rotation.isFinite())
    }
    fun world(x: Double, y: Double): Vec2 {
        val angle = rotation * PI / 180.0
        val dx = x * width * if (mirrorX) -1 else 1
        val dy = y * depth * if (mirrorY) -1 else 1
        return center + Vec2(dx*cos(angle)-dy*sin(angle), dx*sin(angle)+dy*cos(angle))
    }
    val corners: List<Vec2> get() = listOf(world(-.5,-.5),world(.5,-.5),world(.5,.5),world(-.5,.5))
    fun contains(point: Vec2): Boolean {
        val d = point-center
        val angle = rotation*PI/180.0
        val x = (d.x*cos(angle)+d.y*sin(angle))/width
        val y = (-d.x*sin(angle)+d.y*cos(angle))/depth
        return if (kind == DecorationKind.TREE) x*x+y*y <= .25 else abs(x) <= .5 && abs(y) <= .5
    }
}

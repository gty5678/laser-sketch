package com.example.boschlaser.shared.geometry

import com.example.boschlaser.shared.model.*
import kotlin.math.*

data class DecorationStroke(val segment: Segment2, val detail: Boolean = false)

/** Original plan linework: natural planting and upholstered furniture, with lighter detail strokes. */
object DecorationGeometry {
    fun rotationHandle(item: Decoration, viewportScale: Double): Vec2 =
        item.world(0.0, -.5) + (item.world(0.0, -1.0)-item.center) * (30.0/viewportScale/item.depth)

    fun lines(item: Decoration): List<Segment2> = strokes(item).map { it.segment }

    // Build curved outlines once. Each frame only transforms cached model-space segments.
    private val templates: Map<DecorationKind, List<DecorationStroke>> by lazy {
        DecorationKind.entries.associateWith { buildStrokes(Decoration("template",it,width = 100.0,depth = 100.0)) }
    }

    fun strokes(item: Decoration): List<DecorationStroke> = templates.getValue(item.kind).map { stroke ->
        fun transform(point: Vec2) = item.world(point.x/100.0,point.y/100.0)
        DecorationStroke(Segment2(transform(stroke.segment.start),transform(stroke.segment.end)),stroke.detail)
    }

    private fun buildStrokes(item: Decoration): List<DecorationStroke> = buildList {
        fun line(a: Vec2, b: Vec2, detail: Boolean = false) {
            if (Geometry.distance(a,b) > 1e-9) add(DecorationStroke(Segment2(item.world(a.x,a.y),item.world(b.x,b.y)),detail))
        }
        fun path(points: List<Vec2>, detail: Boolean = false, closed: Boolean = false) {
            points.zipWithNext().forEach { (a,b) -> line(a,b,detail) }
            if (closed) line(points.last(),points.first(),detail)
        }
        fun curve(a: Vec2, b: Vec2, c: Vec2, d: Vec2, detail: Boolean = true) {
            path((0..16).map { i ->
                val t = i/16.0; val s = 1-t
                a*(s*s*s)+b*(3*s*s*t)+c*(3*s*t*t)+d*(t*t*t)
            },detail)
        }
        fun rounded(x: Double, y: Double, w: Double, h: Double, r: Double, detail: Boolean = false, angle: Double = 0.0) {
            val radius = minOf(r,w/2,h/2)
            val cx = x+w/2; val cy = y+h/2
            val points = buildList {
                for ((ox,oy,start) in listOf(Triple(x+w-radius,y+radius,-PI/2),Triple(x+w-radius,y+h-radius,0.0),
                    Triple(x+radius,y+h-radius,PI/2),Triple(x+radius,y+radius,PI))) {
                    for (i in 0..8) {
                        val a = start+i*PI/16
                        val dx = ox+radius*cos(a)-cx; val dy = oy+radius*sin(a)-cy
                        add(Vec2(cx+dx*cos(angle)-dy*sin(angle),cy+dx*sin(angle)+dy*cos(angle)))
                    }
                }
            }
            path(points,detail,true)
        }
        fun ellipse(cx: Double, cy: Double, rx: Double, ry: Double, detail: Boolean = false) {
            path((0 until 48).map { val a = it*2*PI/48; Vec2(cx+rx*cos(a),cy+ry*sin(a)) },detail,true)
        }
        fun tuft(cx: Double, cy: Double, radius: Double, seed: Int) {
            val base = Vec2(cx,cy)
            for (i in 0..10) {
                val a = i*2*PI/11+seed*.31
                val reach = radius*(.72+.23*sin(i*2.17+seed))
                val tip = base+Vec2(cos(a)*reach,sin(a)*reach)
                val normal = Vec2(-sin(a),cos(a))*(radius*.09)
                val mid = base+(tip-base)*.52
                curve(base,mid+normal*2.0,tip+normal,tip,false)
                curve(tip,mid-normal,base+normal,base,true)
            }
            ellipse(cx,cy,radius*.08,radius*.08,true)
        }
        when (item.kind) {
            DecorationKind.SHRUB -> {
                for (i in 0..6) {
                    val angle = i*2*PI/7
                    val cx = cos(angle)*.23; val cy = sin(angle)*.23
                    path((0 until 48).map { j ->
                        val a = j*2*PI/48
                        val r = .19*(1+.13*sin(5*a+i))
                        Vec2(cx+cos(a)*r,cy+sin(a)*r)
                    },false,true)
                    for (j in 0..4) {
                        val a = j*2*PI/5+i
                        ellipse(cx+cos(a)*.085,cy+sin(a)*.085,.025,.017,true)
                    }
                }
                ellipse(0.0,0.0,.08,.06,true)
            }
            DecorationKind.PALM -> {
                for (i in 0..10) {
                    val a = i*2*PI/11+.2
                    val tip = Vec2(cos(a),sin(a))*(.43+.04*sin(i*1.7))
                    val normal = Vec2(-sin(a),cos(a))*.055
                    curve(Vec2(0.0,0.0),tip*.45+normal,tip*.8+normal,tip,false)
                    curve(tip,tip*.8-normal,tip*.45-normal,Vec2(0.0,0.0),false)
                    line(Vec2(0.0,0.0),tip,true)
                    for (j in 2..6) {
                        val center = tip*(j/8.0)
                        line(center-normal*.6,center+tip*.07,true)
                        line(center+normal*.6,center+tip*.07,true)
                    }
                }
                ellipse(0.0,0.0,.025,.025,true)
            }
            DecorationKind.POTTED_PLANT -> {
                ellipse(0.0,0.0,.48,.48); ellipse(0.0,0.0,.425,.425,true)
                for (i in 0..7) {
                    val a = i*2*PI/8+.24
                    val tip = Vec2(cos(a)*.38,sin(a)*.38)
                    val n = Vec2(-sin(a),cos(a))*.095
                    curve(Vec2(.01,0.0),tip*.4+n,tip*.85+n,tip,false)
                    curve(tip,tip*.85-n,tip*.4-n,Vec2(.01,0.0),false)
                    line(Vec2(.01,0.0),tip,true)
                }
                ellipse(.01,0.0,.04,.04,true)
            }
            DecorationKind.SUCCULENT -> {
                for (ring in 0..2) for (i in 0..7) {
                    val a = i*2*PI/8+ring*.29
                    val radius = .47-ring*.115
                    val start = Vec2(cos(a)*.045,sin(a)*.045)
                    val tip = Vec2(cos(a)*radius,sin(a)*radius)
                    val n = Vec2(-sin(a),cos(a))*(.10-ring*.018)
                    curve(start,tip*.5+n,tip*.82+n,tip,false)
                    curve(tip,tip*.82-n,tip*.5-n,start,false)
                    line(start,tip,true)
                }
                ellipse(0.0,0.0,.045,.045,true)
            }
            DecorationKind.HEDGE -> {
                for (i in 0..4) {
                    val cx = -.36+i*.18
                    path((0 until 48).map { j ->
                        val a = j*2*PI/48
                        Vec2(cx+cos(a)*(.12+.012*sin(7*a+i)),sin(a)*(.36+.035*cos(5*a+i)))
                    },false,true)
                    for (j in 0..7) {
                        val a = j*2*PI/8+i
                        ellipse(cx+cos(a)*.065,sin(a)*.23,.015,.025,true)
                    }
                }
            }
            DecorationKind.SECTIONAL -> {
                rounded(-.49,-.49,.98,.45,.045)
                rounded(.10,-.09,.39,.58,.04)
                rounded(-.45,-.45,.9,.105,.03)
                rounded(-.49,-.32,.10,.28,.02)
                rounded(.39,-.32,.10,.76,.025)
                for (i in 0..2) rounded(-.37+i*.25,-.31,.235,.235,.025)
                rounded(.14,-.03,.22,.23,.025); rounded(.14,.22,.22,.21,.025)
                rounded(-.34,-.41,.19,.14,.025,true,-.08)
                rounded(-.08,-.41,.19,.14,.025,true,.06)
                rounded(.18,-.41,.19,.14,.025,true,-.04)
                curve(Vec2(.16,.39),Vec2(.21,.41),Vec2(.29,.41),Vec2(.34,.39),true)
            }
            DecorationKind.LOVESEAT -> {
                rounded(-.49,-.48,.98,.96,.06)
                rounded(-.44,-.43,.88,.17,.04)
                rounded(-.49,-.25,.13,.7,.035); rounded(.36,-.25,.13,.7,.035)
                for (x in listOf(-.345,.015)) {
                    rounded(x,-.23,.33,.64,.045)
                    rounded(x+.03,-.39,.27,.19,.035,true,-.035)
                    curve(Vec2(x+.05,.34),Vec2(x+.10,.36),Vec2(x+.23,.36),Vec2(x+.28,.34),true)
                }
            }
            DecorationKind.LOUNGE -> {
                rounded(-.44,-.49,.88,.98,.13)
                rounded(-.38,-.44,.76,.3,.10)
                rounded(-.35,-.09,.7,.52,.09)
                rounded(-.29,-.39,.58,.17,.06,true)
                for (y in listOf(.08,.22,.35)) curve(Vec2(-.28,y),Vec2(-.09,y+.03),Vec2(.09,y+.03),Vec2(.28,y),true)
                line(Vec2(-.44,-.04),Vec2(-.44,.3),true); line(Vec2(.44,-.04),Vec2(.44,.3),true)
            }
            DecorationKind.BENCH -> {
                rounded(-.49,-.39,.98,.78,.045)
                for (i in 0..5) rounded(-.46,-.34+i*.115,.92,.085,.015,i%2 == 0)
                for (x in listOf(-.35,.35)) {
                    line(Vec2(x,-.39),Vec2(x,-.49),true)
                    line(Vec2(x,.39),Vec2(x,.49),true)
                }
            }
            DecorationKind.ROUND_TABLE -> {
                ellipse(0.0,0.0,.48,.48); ellipse(0.0,0.0,.45,.45,true)
                for (i in 0..3) {
                    val a = i*PI/2+.2
                    val cx = cos(a)*.29; val cy = sin(a)*.29
                    ellipse(cx,cy,.09,.09)
                    ellipse(cx,cy,.067,.067,true)
                }
                ellipse(.03,-.01,.055,.055,true)
                curve(Vec2(.03,-.01),Vec2(-.03,-.04),Vec2(-.05,-.09),Vec2(-.02,-.12),true)
            }
            DecorationKind.COFFEE_TABLE -> {
                rounded(-.49,-.46,.98,.92,.33)
                rounded(-.46,-.41,.92,.82,.30,true)
                rounded(-.23,-.18,.22,.38,.008,false,-.14)
                rounded(-.21,-.16,.22,.38,.008,true,-.14)
                ellipse(.22,.08,.07,.11)
                ellipse(.22,.08,.045,.075,true)
                curve(Vec2(.27,.04),Vec2(.37,-.02),Vec2(.37,.17),Vec2(.27,.13),true)
            }
            DecorationKind.DESK -> {
                rounded(-.49,-.48,.98,.96,.045)
                rounded(-.19,-.27,.48,.42,.025)
                rounded(-.17,-.24,.44,.34,.015,true)
                rounded(-.22,.19,.54,.19,.02)
                for (i in 0..2) line(Vec2(-.18,.23+i*.04),Vec2(.28,.23+i*.04),true)
                ellipse(.39,.26,.035,.065,true)
                rounded(-.43,-.27,.16,.37,.008,false,.08)
                ellipse(-.36,.31,.055,.085,true)
                line(Vec2(-.44,-.43),Vec2(.44,-.43),true)
            }
            DecorationKind.DINING_SET -> {
                rounded(-.32,-.27,.64,.54,.08)
                rounded(-.29,-.24,.58,.48,.065,true)
                for (x in listOf(-.18,.18)) for (y in listOf(-.39,.39)) {
                    rounded(x-.105,y-.10,.21,.20,.035)
                    rounded(x-.08,y-.075,.16,.14,.025,true)
                }
                for (x in listOf(-.18,.18)) for (y in listOf(-.14,.14)) {
                    ellipse(x,y,.06,.065)
                    ellipse(x,y,.04,.043,true)
                }
                ellipse(.02,0.0,.045,.05,true)
            }
            DecorationKind.WARDROBE -> {
                rounded(-.49,-.48,.98,.96,.015)
                line(Vec2(-.47,-.35),Vec2(.47,-.35),true)
                for (i in 1..2) line(Vec2(-.49+i*.98/3,-.48),Vec2(-.49+i*.98/3,.48))
                for (i in 0..2) {
                    val x = -.49+(i+.5)*.98/3
                    rounded(x-.025,.22,.05,.15,.008)
                    path(listOf(Vec2(x-.11,.02),Vec2(x,-.13),Vec2(x+.11,.02),Vec2(x-.11,.02)),true)
                    curve(Vec2(x,-.13),Vec2(x-.035,-.20),Vec2(x+.04,-.24),Vec2(x+.025,-.17),true)
                }
            }
            DecorationKind.GRASS -> {
                for ((index, p) in listOf(Vec2(-.3,.06),Vec2(-.14,-.19),Vec2(.06,.13),Vec2(.28,-.08),Vec2(.31,.24)).withIndex()) {
                    tuft(p.x,p.y,if (index == 2) .22 else .17,index+2)
                }
                for (i in 0..13) {
                    val x = -.43+(i*.127)% .85; val y = -.37+(i*.197)% .73
                    ellipse(x,y,.008,.012,true)
                }
            }
            DecorationKind.TREE -> {
                fun canopy(radius: Double, phase: Double, detail: Boolean) {
                    path((0 until 160).map { i ->
                        val a = i*2*PI/160
                        val r = radius*(1+.065*sin(7*a+phase)+.038*sin(13*a+.7)+.022*cos(23*a+phase))
                        Vec2(cos(a)*r,sin(a)*r)
                    },detail,true)
                }
                canopy(.433,.4,false)
                canopy(.365,1.7,true)
                ellipse(.015,.018,.025,.023,true)
                for (i in 0..8) {
                    val a = i*2*PI/9+.14
                    val root = Vec2(.015,.018)
                    val end = Vec2(cos(a)*.31,sin(a)*.31)
                    val bend = Vec2(cos(a+.22)*.17,sin(a+.22)*.17)
                    curve(root,bend*.45,bend,end,true)
                    for (side in listOf(-1,1)) {
                        val branch = Vec2(cos(a+side*.27)*.35,sin(a+side*.27)*.35)
                        curve(bend,bend+(end-bend)*.25,branch*.88,branch,true)
                    }
                    val centre = Vec2(cos(a+.24)*.27,sin(a+.24)*.27)
                    path((0..20).map { j ->
                        val t = a-1.1+j*2.1/20
                        centre+Vec2(cos(t)*.11,sin(t)*.11)
                    },true)
                }
            }
            DecorationKind.SOFA -> {
                rounded(-.5,-.49,1.0,.98,.055)
                rounded(-.45,-.44,.9,.14,.04)
                rounded(-.5,-.28,.115,.76,.035)
                rounded(.385,-.28,.115,.76,.035)
                for (i in 0..2) {
                    val x = -.37+i*.25
                    rounded(x,-.25,.24,.67,.038)
                    rounded(x+.025,-.22,.19,.19,.035,true,if (i%2 == 0) -.07 else .08)
                    curve(Vec2(x+.04,.35),Vec2(x+.08,.37),Vec2(x+.16,.37),Vec2(x+.2,.35),true)
                }
                rounded(-.36,-.4,.225,.18,.025,false,-.05)
                rounded(-.115,-.4,.225,.18,.025,false,.03)
                rounded(.13,-.4,.225,.18,.025,false,-.02)
                line(Vec2(-.345,-.3),Vec2(.345,-.3),true)
            }
            DecorationKind.BED -> {
                rounded(-.49,-.49,.98,.98,.035)
                rounded(-.49,-.49,.98,.085,.02)
                rounded(-.455,-.385,.91,.84,.045)
                for ((x,a) in listOf(-.40 to -.035,.035 to .025)) {
                    rounded(x,-.35,.365,.205,.04,false,a)
                    rounded(x+.025,-.33,.315,.16,.025,true,a)
                    curve(Vec2(x+.045,-.19),Vec2(x+.09,-.17),Vec2(x+.22,-.17),Vec2(x+.3,-.19),true)
                }
                curve(Vec2(-.45,-.105),Vec2(-.12,-.14),Vec2(.12,-.055),Vec2(.45,-.09),false)
                curve(Vec2(-.45,-.065),Vec2(-.12,-.10),Vec2(.12,-.015),Vec2(.45,-.05),true)
                rounded(-.45,.24,.9,.16,.012)
                for (i in 0..5) {
                    val x = -.41+i*.155
                    curve(Vec2(x,.25),Vec2(x+.025,.28),Vec2(x-.01,.35),Vec2(x+.02,.39),true)
                }
                curve(Vec2(.37,-.03),Vec2(.32,.04),Vec2(.4,.12),Vec2(.35,.22),true)
            }
            DecorationKind.TABLE -> {
                rounded(-.49,-.48,.98,.96,.20)
                rounded(-.46,-.43,.92,.86,.18,true)
                for (i in 0..5) {
                    val y = -.28+i*.11
                    curve(Vec2(-.26,y),Vec2(-.12,y-.018),Vec2(.15,y+.018),Vec2(.26,y),true)
                }
                ellipse(-.26,-.14,.067,.10,false)
                ellipse(-.26,-.14,.041,.064,true)
                rounded(.12,.08,.15,.22,.008,false,-.16)
                rounded(.145,.095,.15,.22,.008,true,-.16)
                ellipse(.29,-.21,.035,.052,true)
            }
            DecorationKind.CHAIR -> {
                // Curved upholstered shell with an open front and independent seat cushion.
                curve(Vec2(-.43,.25),Vec2(-.56,-.12),Vec2(-.47,-.48),Vec2(0.0,-.48),false)
                curve(Vec2(0.0,-.48),Vec2(.47,-.48),Vec2(.56,-.12),Vec2(.43,.25),false)
                curve(Vec2(-.35,.22),Vec2(-.44,-.12),Vec2(-.35,-.35),Vec2(0.0,-.35),false)
                curve(Vec2(0.0,-.35),Vec2(.35,-.35),Vec2(.44,-.12),Vec2(.35,.22),false)
                line(Vec2(-.43,.25),Vec2(-.35,.22)); line(Vec2(.43,.25),Vec2(.35,.22))
                rounded(-.34,-.22,.68,.64,.13)
                rounded(-.29,-.17,.58,.54,.11,true)
                for (x in listOf(-.27,.27)) {
                    line(Vec2(x,.42),Vec2(x*1.12,.49),true)
                }
            }
        }
    }
}

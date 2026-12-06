package com.carisoul.genetics

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * A small software renderer for Bedrock .geo.json models, for looking at painted textures on the model the way
 * Blockbench shows it (rest pose): bone hierarchy, pivots, rotations, inflate, box and per-face UVs. Uses Blockbench's
 * conversion (x mirrored, x/y rotations negated, Euler order ZYX).
 */
/** [onlyUnder]: draw only that bone and the bones under it (e.g. "head"). */
class ModelRender(json: String, onlyUnder: String? = null) {
    /** A textured quad: 3D point at texture position (s, t) in 0..1 = p0 + s*ds + t*dt; UV rect in texture units. */
    class Quad(val p0: DoubleArray, val ds: DoubleArray, val dt: DoubleArray, val u: Double, val v: Double, val w: Double, val h: Double)

    val textureWidth: Int
    val textureHeight: Int
    val quads = ArrayList<Quad>()

    init {
        val geo = JsonParser.parseString(json).asJsonObject.getAsJsonArray("minecraft:geometry")[0].asJsonObject
        val desc = geo.getAsJsonObject("description")
        textureWidth = desc.get("texture_width")?.asInt ?: 64
        textureHeight = desc.get("texture_height")?.asInt ?: 64
        val bones = geo.getAsJsonArray("bones")?.map { it.asJsonObject } ?: emptyList()
        val byName = bones.associateBy { it.get("name")?.asString ?: "" }
        fun vec(o: JsonObject, k: String, d: DoubleArray = DoubleArray(3)) = o.getAsJsonArray(k)?.let { a -> DoubleArray(3) { a[it].asDouble } } ?: d

        for (bone in bones) {
            // the chain of (pivot, rotation) from this bone up to the root, already in Blockbench space
            val chain = ArrayList<Pair<DoubleArray, DoubleArray>>()
            var b: JsonObject? = bone; var guard = 0
            while (b != null && guard++ < 64) {
                val pv = vec(b, "pivot"); val rt = vec(b, "rotation")
                chain += doubleArrayOf(-pv[0], pv[1], pv[2]) to doubleArrayOf(-rt[0], -rt[1], rt[2])
                b = b.get("parent")?.asString?.let { byName[it] }
            }
            if (onlyUnder != null) {
                var a: JsonObject? = bone; var found = false; var n = 0
                while (a != null && n++ < 64) { if (a.get("name")?.asString == onlyUnder) { found = true; break }; a = a.get("parent")?.asString?.let { byName[it] } }
                if (!found) continue
            }
            val boneMirror = bone.get("mirror")?.asBoolean ?: false
            for (ce in bone.getAsJsonArray("cubes") ?: continue) {
                val c = ce.asJsonObject
                val o = vec(c, "origin"); val sz = vec(c, "size"); val inf = c.get("inflate")?.asDouble ?: 0.0
                val from = doubleArrayOf(-(o[0] + sz[0]) - inf, o[1] - inf, o[2] - inf)
                val to = doubleArrayOf(-o[0] + inf, o[1] + sz[1] + inf, o[2] + sz[2] + inf)
                val cpv = vec(c, "pivot"); val crt = vec(c, "rotation")
                val cubeRot = doubleArrayOf(-crt[0], -crt[1], crt[2]); val cubePivot = doubleArrayOf(-cpv[0], cpv[1], cpv[2])
                fun world(p: DoubleArray): DoubleArray {
                    var q = rotateAbout(p, cubePivot, cubeRot)
                    for ((pv, rt) in chain) q = rotateAbout(q, pv, rt)
                    return q
                }
                val (x0, y0, z0) = Triple(from[0], from[1], from[2]); val (x1, y1, z1) = Triple(to[0], to[1], to[2])
                // 3D placement per face: p0 = texture top-left, ds = texture right, dt = texture down (seen from outside)
                val place = mapOf(
                    "north" to Triple(doubleArrayOf(x1, y1, z0), doubleArrayOf(x0 - x1, 0.0, 0.0), doubleArrayOf(0.0, y0 - y1, 0.0)),
                    "south" to Triple(doubleArrayOf(x0, y1, z1), doubleArrayOf(x1 - x0, 0.0, 0.0), doubleArrayOf(0.0, y0 - y1, 0.0)),
                    "east" to Triple(doubleArrayOf(x1, y1, z1), doubleArrayOf(0.0, 0.0, z0 - z1), doubleArrayOf(0.0, y0 - y1, 0.0)),
                    "west" to Triple(doubleArrayOf(x0, y1, z0), doubleArrayOf(0.0, 0.0, z1 - z0), doubleArrayOf(0.0, y0 - y1, 0.0)),
                    "up" to Triple(doubleArrayOf(x0, y1, z0), doubleArrayOf(x1 - x0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, z1 - z0)),
                    "down" to Triple(doubleArrayOf(x0, y0, z1), doubleArrayOf(x1 - x0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, z0 - z1)),
                )
                val uvEl = c.get("uv") ?: continue
                val mirror = c.get("mirror")?.asBoolean ?: boneMirror
                val rects = HashMap<String, DoubleArray>()
                if (uvEl.isJsonArray) {
                    val u = uvEl.asJsonArray[0].asDouble; val v = uvEl.asJsonArray[1].asDouble
                    val w = floor(abs(sz[0])); val h = floor(abs(sz[1])); val d = floor(abs(sz[2]))
                    rects["up"] = doubleArrayOf(u + d, v, w, d)
                    rects["down"] = doubleArrayOf(u + d + w, v + d, w, -d)
                    rects["north"] = doubleArrayOf(u + d, v + d, w, h)
                    rects["south"] = doubleArrayOf(u + 2 * d + w, v + d, w, h)
                    rects[if (mirror) "west" else "east"] = doubleArrayOf(u, v + d, d, h)
                    rects[if (mirror) "east" else "west"] = doubleArrayOf(u + d + w, v + d, d, h)
                    if (mirror) for ((k, r) in rects) rects[k] = doubleArrayOf(r[0] + r[2], r[1], -r[2], r[3])
                } else {
                    for ((face, fe) in uvEl.asJsonObject.entrySet()) {
                        val f = fe.asJsonObject
                        val uv = f.getAsJsonArray("uv") ?: continue
                        val us = f.getAsJsonArray("uv_size") ?: continue
                        rects[face] = doubleArrayOf(uv[0].asDouble, uv[1].asDouble, us[0].asDouble, us[1].asDouble)
                    }
                }
                for ((face, r) in rects) {
                    val (p0, ds, dt) = place[face] ?: continue
                    val a = world(p0); val b2 = world(add(p0, ds)); val c2 = world(add(p0, dt))
                    quads += Quad(a, sub(b2, a), sub(c2, a), r[0], r[1], r[2], r[3])
                }
            }
        }
    }

    /**
     * Renders with yaw/pitch (degrees), orthographic, into a size x size image (transparent background). [texture] is
     * the (painted) texture, [tw] x [th] pixels. [scale] and [centre] let several looks share one framing.
     */
    fun render(texture: IntArray, tw: Int, th: Int, yaw: Double, pitch: Double, size: Int, frame: Frame = frame(yaw, pitch, size), ambient: Double = 0.62): BufferedImage {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val zbuf = DoubleArray(size * size) { Double.NEGATIVE_INFINITY }
        val sx = tw.toDouble() / textureWidth; val sy = th.toDouble() / textureHeight
        val light = norm(doubleArrayOf(0.4, 0.8, 0.6))
        for (q in quads) {
            val a = view(q.p0, yaw, pitch); val bw = view(add(q.p0, q.ds), yaw, pitch); val cw = view(add(q.p0, q.dt), yaw, pitch)
            val B = sub(bw, a); val C = sub(cw, a)
            val n = cross(B, C); val nl = norm(n)
            val shade = ambient + (1 - ambient) * abs(nl[0] * light[0] + nl[1] * light[1] + nl[2] * light[2])
            // screen coordinates
            fun sxp(p: DoubleArray) = frame.cx + p[0] * frame.scale
            fun syp(p: DoubleArray) = frame.cy - p[1] * frame.scale
            val ax = sxp(a); val ay = syp(a)
            val bx = B[0] * frame.scale; val by = -B[1] * frame.scale
            val cx = C[0] * frame.scale; val cy = -C[1] * frame.scale
            val det = bx * cy - by * cx
            if (abs(det) < 1e-6) continue
            val xs = listOf(ax, ax + bx, ax + cx, ax + bx + cx); val ys = listOf(ay, ay + by, ay + cy, ay + by + cy)
            val minX = maxOf(0, floor(xs.min()).toInt()); val maxX = minOf(size - 1, floor(xs.max()).toInt())
            val minY = maxOf(0, floor(ys.min()).toInt()); val maxY = minOf(size - 1, floor(ys.max()).toInt())
            for (py in minY..maxY) for (px in minX..maxX) {
                val dx = px + 0.5 - ax; val dy = py + 0.5 - ay
                val s = (dx * cy - dy * cx) / det; val t = (bx * dy - by * dx) / det
                if (s < 0 || s >= 1 || t < 0 || t >= 1) continue
                val z = a[2] + s * B[2] + t * C[2]
                val k = py * size + px
                if (z <= zbuf[k]) continue
                val tx = floor((q.u + s * q.w) * sx).toInt(); val ty = floor((q.v + t * q.h) * sy).toInt()
                if (tx !in 0 until tw || ty !in 0 until th) continue
                val p = texture[ty * tw + tx]
                if ((p ushr 24) < 128) continue
                zbuf[k] = z
                val r = (((p shr 16) and 255) * shade).toInt(); val g = (((p shr 8) and 255) * shade).toInt(); val bl = ((p and 255) * shade).toInt()
                img.setRGB(px, py, (255 shl 24) or (r shl 16) or (g shl 8) or bl)
            }
        }
        return img
    }

    class Frame(val scale: Double, val cx: Double, val cy: Double)

    fun frame(yaw: Double, pitch: Double, size: Int): Frame {
        var x0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        for (q in quads) for (p in listOf(q.p0, add(q.p0, q.ds), add(q.p0, q.dt), add(add(q.p0, q.ds), q.dt))) {
            val v = view(p, yaw, pitch); x0 = minOf(x0, v[0]); x1 = maxOf(x1, v[0]); y0 = minOf(y0, v[1]); y1 = maxOf(y1, v[1])
        }
        if (x0 > x1) return Frame(1.0, size / 2.0, size / 2.0)
        val scale = (size - 8) / maxOf(x1 - x0, y1 - y0, 1.0)
        return Frame(scale, size / 2.0 - (x0 + x1) / 2 * scale, size / 2.0 + (y0 + y1) / 2 * scale)
    }

    companion object {
        private fun rad(d: Double) = Math.toRadians(d)
        private fun add(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[0] + b[0], a[1] + b[1], a[2] + b[2])
        private fun sub(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[0] - b[0], a[1] - b[1], a[2] - b[2])
        private fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
        private fun norm(a: DoubleArray): DoubleArray { val l = kotlin.math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]); return if (l == 0.0) a else doubleArrayOf(a[0] / l, a[1] / l, a[2] / l) }

        /** Rotate p about pivot by Euler angles (degrees), three.js order ZYX: R = Rz * Ry * Rx. */
        fun rotateAbout(p: DoubleArray, pivot: DoubleArray, rot: DoubleArray): DoubleArray {
            if (rot[0] == 0.0 && rot[1] == 0.0 && rot[2] == 0.0) return p
            var x = p[0] - pivot[0]; var y = p[1] - pivot[1]; var z = p[2] - pivot[2]
            val ax = rad(rot[0]); val ay = rad(rot[1]); val az = rad(rot[2])
            // Rx
            run { val ny = y * cos(ax) - z * sin(ax); val nz = y * sin(ax) + z * cos(ax); y = ny; z = nz }
            // Ry
            run { val nx = x * cos(ay) + z * sin(ay); val nz = -x * sin(ay) + z * cos(ay); x = nx; z = nz }
            // Rz
            run { val nx = x * cos(az) - y * sin(az); val ny = x * sin(az) + y * cos(az); x = nx; y = ny }
            return doubleArrayOf(x + pivot[0], y + pivot[1], z + pivot[2])
        }

        /** Camera: turn the model by yaw about Y, then pitch about X; the viewer looks down -z (larger z is nearer). */
        fun view(p: DoubleArray, yaw: Double, pitch: Double): DoubleArray {
            val a = rad(yaw); val b = rad(pitch)
            val x = p[0] * cos(a) + p[2] * sin(a); val z0 = -p[0] * sin(a) + p[2] * cos(a)
            val y = p[1] * cos(b) - z0 * sin(b); val z = p[1] * sin(b) + z0 * cos(b)
            return doubleArrayOf(x, y, z)
        }
    }
}

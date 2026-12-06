package com.carisoul.genetics.paint

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * The parts of a Bedrock .geo.json model the painter needs: every cube face's rectangle on the texture and where that
 * face sits on the 3D body, plus whether the cube belongs to an eye.
 */
class Geometry(val textureWidth: Int, val textureHeight: Int, val faces: List<Face>) {
    /**
     * The model's eye bones also carry body-coloured skin (Baltoy's face plates, Shedinja's shell): an eye pixel whose
     * exact colour is also on the plain body counts as body. Set by [PaintedEyes.apply] for reviewed species.
     */
    var bodyColouredEyes = false

    /** A rectangle on the texture (in model texture units) and the 3D corner points it maps to. */
    class Face(
        val u: Double, val v: Double, val w: Double, val h: Double,
        /** 3D point for texture position (s, t) in 0..1 = p0 + s * ds + t * dt. */
        val p0: DoubleArray, val ds: DoubleArray, val dt: DoubleArray,
        val bone: String,
        /**
         * False for the thin sides of a solid eye cube (Absol's 3x2x1 eyes): those faces hold the face skin around the
         * eye, so the coat colours them like the rest of the head. A flat eye plane or an even cube keeps all faces.
         */
        val eyeFace: Boolean = true,
    ) {
        val onEyeBone: Boolean = isEyeBone(bone)
        /** Set by [resolveEyes] when the bone's front faces turn out to hold no eye at all (Tadbulb, Araquanid). */
        @Volatile internal var allFacesEye = false
        val isEye: Boolean get() = onEyeBone && (eyeFace || allFacesEye)
        val isEyeHighlight: Boolean get() = isEye && ("shine" in bone || "highlight" in bone || "sparkle" in bone)
    }

    @Volatile private var eyesResolved = false

    /**
     * Once per model, with its texture: an eye bone whose front faces have no coloured (non-white) pixels keeps its
     * eye on another face, so all of that bone's faces count as eye.
     */
    fun resolveEyes(src: IntArray, width: Int, height: Int, isEyeColour: (Int) -> Boolean) {
        if (eyesResolved) return
        synchronized(this) {
            if (eyesResolved) return
            val sx = width.toDouble() / textureWidth; val sy = height.toDouble() / textureHeight
            fun hasEye(f: Face): Boolean {
                for (ty in (f.v * sy).toInt() until kotlin.math.ceil((f.v + f.h) * sy).toInt())
                    for (tx in (f.u * sx).toInt() until kotlin.math.ceil((f.u + f.w) * sx).toInt())
                        if (tx in 0 until width && ty in 0 until height && isEyeColour(src[ty * width + tx])) return true
                return false
            }
            fun colours(f: Face): List<Int> {
                val out = ArrayList<Int>()
                for (ty in (f.v * sy).toInt() until kotlin.math.ceil((f.v + f.h) * sy).toInt())
                    for (tx in (f.u * sx).toInt() until kotlin.math.ceil((f.u + f.w) * sx).toInt())
                        if (tx in 0 until width && ty in 0 until height && isEyeColour(src[ty * width + tx])) out += src[ty * width + tx]
                return out
            }
            fun near(a: Int, b: Int): Boolean {
                val dr = ((a shr 16) and 255) - ((b shr 16) and 255); val dg = ((a shr 8) and 255) - ((b shr 8) and 255); val db = (a and 255) - (b and 255)
                return dr * dr + dg * dg + db * db < 40 * 40
            }
            for ((_, fs) in faces.filter { it.onEyeBone }.groupBy { it.bone }) {
                val front = fs.filter { it.eyeFace }
                if (front.none(::hasEye)) { fs.forEach { it.allFacesEye = true }; continue }
                // A thin edge face is still eye when it's coloured like the eye's front (Beedrill's red compound
                // eyes); when it's coloured differently it's the face skin around the eye (Absol), and stays coat.
                val eyeColours = front.flatMap(::colours).distinct()
                for (f in fs) if (!f.eyeFace) {
                    val c = colours(f)
                    if (c.isNotEmpty() && c.count { p -> eyeColours.any { near(it, p) } } * 2 >= c.size) f.allFacesEye = true
                }
            }
            eyesResolved = true
        }
    }

    companion object {
        fun isEyeBone(name: String): Boolean {
            val n = name.lowercase()
            // Pupils and irises are often their own bones (Aerodactyl's pupil_left), without "eye" in the name.
            if ("eye" !in n && "pupil" !in n && "iris" !in n) return false
            // Not the eye itself: lids, brows, lashes, and expression overlays (eye_angry, eye_sad ...), which are
            // eyelid-shaped pieces of face skin shown over the eye; and the Ditto-transform face.
            if (listOf("lid", "brow", "lash", "socket", "angry", "sad", "unamused", "happy", "hurt", "recoil",
                "closed", "blink", "squint", "frown", "ditto").any { it in n }) return false
            // Whole words that make it something other than an eye: Honedge's sheath "eyes" (decorations), eye bases
            // and stalks (Poliwrath's belly, Anorith's stalks), and Appletun's ear_eye.
            val words = n.split('_', '.', ' ', '-')
            return listOf("sheath", "shealth", "base", "stem", "stalk", "ear").none { it in words }
        }

        fun parse(json: String): Geometry? = runCatching {
            val root = JsonParser.parseString(json).asJsonObject
            val geo = root.getAsJsonArray("minecraft:geometry")[0].asJsonObject
            val desc = geo.getAsJsonObject("description")
            val tw = desc.get("texture_width")?.asInt ?: 64
            val th = desc.get("texture_height")?.asInt ?: 64
            val faces = ArrayList<Face>()
            val bones = geo.getAsJsonArray("bones") ?: JsonArray()
            for (b in bones) {
                val bone = b.asJsonObject
                val name = bone.get("name")?.asString ?: ""
                val cubes = bone.getAsJsonArray("cubes") ?: continue
                for (c in cubes) addCube(c.asJsonObject, name, faces)
            }
            Geometry(tw, th, faces)
        }.getOrNull()

        private fun vec(o: JsonObject, key: String): DoubleArray? =
            o.getAsJsonArray(key)?.let { a -> DoubleArray(a.size()) { a[it].asDouble } }

        private fun addCube(cube: JsonObject, bone: String, out: MutableList<Face>) {
            val origin = vec(cube, "origin") ?: return
            val size = vec(cube, "size") ?: return
            val x0 = origin[0]; val y0 = origin[1]; val z0 = origin[2]
            val w = size[0]; val h = size[1]; val d = size[2]
            val aw = kotlin.math.abs(w); val ah = kotlin.math.abs(h); val ad = kotlin.math.abs(d)

            // Where each face sits in 3D (approximate orientation; enough for patterns to run across edges).
            val geo = mapOf(
                "north" to Triple(doubleArrayOf(x0 + w, y0 + h, z0), doubleArrayOf(-w, 0.0, 0.0), doubleArrayOf(0.0, -h, 0.0)),
                "south" to Triple(doubleArrayOf(x0, y0 + h, z0 + d), doubleArrayOf(w, 0.0, 0.0), doubleArrayOf(0.0, -h, 0.0)),
                "east" to Triple(doubleArrayOf(x0, y0 + h, z0), doubleArrayOf(0.0, 0.0, d), doubleArrayOf(0.0, -h, 0.0)),
                "west" to Triple(doubleArrayOf(x0 + w, y0 + h, z0 + d), doubleArrayOf(0.0, 0.0, -d), doubleArrayOf(0.0, -h, 0.0)),
                "up" to Triple(doubleArrayOf(x0 + w, y0 + h, z0), doubleArrayOf(-w, 0.0, 0.0), doubleArrayOf(0.0, 0.0, d)),
                "down" to Triple(doubleArrayOf(x0 + w, y0, z0), doubleArrayOf(-w, 0.0, 0.0), doubleArrayOf(0.0, 0.0, d)),
            )

            // The thin edges of a flat-ish eye cube (Absol's 3x2x1: its 1-wide top and sides) hold face skin, not eye.
            // Only those are left out: a face at most half the biggest face's size and a single unit narrow. Big
            // eye cubes (Yanmega's 4x4x8 compound eyes) are eye all over.
            val dims = mapOf("north" to (aw to ah), "south" to (aw to ah), "east" to (ad to ah), "west" to (ad to ah), "up" to (aw to ad), "down" to (aw to ad))
            val flat = aw == 0.0 || ah == 0.0 || ad == 0.0
            val biggest = dims.values.maxOf { it.first * it.second }
            fun eyeFace(face: String): Boolean {
                if (flat) return true
                val (a, b) = dims.getValue(face)
                return !(a * b * 2 <= biggest && minOf(a, b) <= 1.0)
            }

            val uv = cube.get("uv") ?: return
            if (uv.isJsonArray) {
                // Box UV: the standard Bedrock layout around (u, v).
                val u = uv.asJsonArray[0].asDouble; val v = uv.asJsonArray[1].asDouble
                val rects = mapOf(
                    "up" to doubleArrayOf(u + ad, v, aw, ad),
                    "down" to doubleArrayOf(u + ad + aw, v, aw, ad),
                    "east" to doubleArrayOf(u, v + ad, ad, ah),
                    "north" to doubleArrayOf(u + ad, v + ad, aw, ah),
                    "west" to doubleArrayOf(u + ad + aw, v + ad, ad, ah),
                    "south" to doubleArrayOf(u + 2 * ad + aw, v + ad, aw, ah),
                )
                for ((face, r) in rects) {
                    if (r[2] <= 0 || r[3] <= 0) continue
                    val (p0, ds, dt) = geo.getValue(face)
                    out += Face(r[0], r[1], r[2], r[3], p0, ds, dt, bone, eyeFace(face))
                }
            } else if (uv.isJsonObject) {
                // Per-face UV.
                for ((face, value) in uv.asJsonObject.entrySet()) {
                    val f = value.asJsonObject
                    val fuv = vec(f, "uv") ?: continue
                    val fsize = vec(f, "uv_size") ?: continue
                    var fu = fuv[0]; var fv = fuv[1]; var fw = fsize[0]; var fh = fsize[1]
                    if (fw < 0) { fu += fw; fw = -fw }
                    if (fh < 0) { fv += fh; fh = -fh }
                    if (fw <= 0 || fh <= 0) continue
                    val (p0, ds, dt) = geo[face] ?: continue
                    out += Face(fu, fv, fw, fh, p0, ds, dt, bone, eyeFace(face))
                }
            }
        }
    }
}

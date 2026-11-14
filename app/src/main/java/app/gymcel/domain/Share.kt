package app.gymcel.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * A routine as it travels between phones: plain JSON, deflated, base64url'd and prefixed with
 * [PREFIX]. Every exercise carries its own definition so the receiver can recreate custom (or newer
 * built-in) exercises it doesn't know yet.
 */
@Serializable
data class SharedRoutine(val v: Int = 1, val n: String, val e: List<SharedEx>)

@Serializable
data class SharedEx(
    /** Exercise id. */
    val x: String,
    /** Rest in seconds. */
    val r: Int = DEFAULT_REST,
    /** Sets: [weight, reps, rpe] for strength, [min, pace, level] for cardio. */
    val s: List<List<Double?>>,
    val d: SharedDef? = null,
    /** Unilateral. */
    val u: Boolean = false,
    /** Side of each set of a unilateral exercise ("LRLR"). Missing in codes from older versions, whose sets count for both sides. */
    val sd: String? = null,
)

@Serializable
data class SharedDef(val n: String, val m: String, val q: String, val k: CalKind? = null)

object ShareCodec {
    const val PREFIX = "GYMCEL1:"
    private val CODE_RE = Regex("GYMCEL1:([A-Za-z0-9_-]{8,40000})")
    private val ID_RE = Regex("^[A-Za-z0-9_]{1,64}$")
    private const val MAX_JSON = 256 * 1024
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = true }

    fun fromRoutine(r: Routine): SharedRoutine = SharedRoutine(
        n = r.name,
        e = r.exercises.map { e ->
            val l = byId(e.exId)
            SharedEx(
                x = e.exId, r = e.rest,
                s = e.sets.map { st -> if (l.isCardio) listOf(st.v.min, st.v.pace, st.v.level) else listOf(st.v.weight, st.v.reps, st.v.rpe) },
                d = SharedDef(l.name, l.muscle, l.eq, l.cal),
                u = e.uni && !l.isCardio,
                sd = if (e.uni && !l.isCardio) e.sets.joinToString("") { it.side?.name ?: "-" } else null,
            )
        },
    )

    fun encode(r: SharedRoutine): String {
        val raw = json.encodeToString(SharedRoutine.serializer(), r).toByteArray(Charsets.UTF_8)
        val def = Deflater(Deflater.BEST_COMPRESSION, true)
        def.setInput(raw)
        def.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!def.finished()) out.write(buf, 0, def.deflate(buf))
        def.end()
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }

    /** Finds and decodes a routine code anywhere in [text] (a whole chat message is fine). Null if absent or invalid. */
    fun decode(text: String): SharedRoutine? {
        val code = CODE_RE.find(text)?.groupValues?.get(1) ?: return null
        return runCatching {
            val bytes = Base64.getUrlDecoder().decode(code)
            val inf = Inflater(true)
            inf.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
                out.write(buf, 0, n)
                if (out.size() > MAX_JSON) error("too large") // zip bomb guard
            }
            inf.end()
            clean(json.decodeFromString(SharedRoutine.serializer(), out.toString(Charsets.UTF_8.name())))
        }.getOrNull()
    }

    fun hasCode(text: String) = CODE_RE.containsMatchIn(text)

    fun sideAt(e: SharedEx, i: Int): Side? = when (e.sd?.getOrNull(i)) { 'L' -> Side.L; 'R' -> Side.R; else -> null }

    /** Trims everything to sane sizes and throws away anything that can't be right. */
    private fun clean(r: SharedRoutine): SharedRoutine? {
        val name = r.n.trim().take(80)
        if (name.isEmpty()) return null
        val exs = r.e.take(Logic.MAX_EXERCISES).mapNotNull { e ->
            if (!ID_RE.matches(e.x)) return@mapNotNull null
            val sets = e.s.take(Logic.MAX_SETS).map { vs -> List(3) { i -> vs.getOrNull(i)?.takeIf { it.isFinite() }?.coerceIn(-100_000.0, 100_000.0) } }
            if (sets.isEmpty()) return@mapNotNull null
            val d = e.d?.let { d ->
                val n = d.n.trim().take(40)
                if (n.isEmpty()) null else SharedDef(n, d.m.trim().take(20).ifEmpty { "Other" }, d.q.trim().take(24).ifEmpty { "Other" }, d.k)
            }
            val sides = e.sd?.take(sets.size)?.takeIf { sd -> e.u && sd.all { it in "LR-" } }
            SharedEx(e.x, e.r.coerceIn(0, 600), sets, d, e.u, sides)
        }
        if (exs.isEmpty()) return null
        return SharedRoutine(1, name, exs)
    }

    /** Human-readable message that also carries the code. */
    fun message(r: Routine, unit: WeightUnit): String {
        val u = unitLabel(unit)
        val lines = r.exercises.joinToString("\n") { e ->
            val l = byId(e.exId)
            val first = e.sets.firstOrNull()?.v
            val detail = when {
                first == null -> ""
                l.isCardio -> " — ${e.sets.size}× ${fmtW(first.min ?: 0.0)} min"
                else -> {
                    val same = e.sets.all { it.v.reps == first.reps }
                    val w = first.weight ?: 0.0
                    " — ${countSets(e.sets, { it.side })} × " + (if (same) fmtW(first.reps ?: 0.0) else "reps") + (if (e.uni) " per side (L/R)" else "") + (if (w > 0) " · ${fmtW(w)} $u" else "")
                }
            }
            "• ${l.name}$detail"
        }
        return "${r.name} · ${r.exercises.size} exercise${if (r.exercises.size == 1) "" else "s"}\n$lines\n\n" +
            "Add it in Gymcel: share this message to Gymcel, or copy it and tap Import on the Routines screen.\n" +
            encode(fromRoutine(r))
    }
}

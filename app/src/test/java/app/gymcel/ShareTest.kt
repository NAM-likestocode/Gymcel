package app.gymcel

import app.gymcel.domain.AppState
import app.gymcel.domain.CalKind
import app.gymcel.domain.Logic
import app.gymcel.domain.Screen
import app.gymcel.domain.ShareCodec
import app.gymcel.domain.SheetMode
import app.gymcel.domain.WeightUnit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import kotlin.random.Random

class ShareTest {
    private fun fresh() = Logic.sanitize(AppState(library = demoLibrary()))

    private fun importInto(s: AppState, text: String) = Logic.confirmImport(Logic.openImport(s, text))

    @Test fun everySeedRoutineRoundTrips() {
        val a = fresh()
        for (r in a.library.workouts) {
            val text = ShareCodec.message(r, WeightUnit.KG)
            val b = importInto(Logic.sanitize(AppState()), text)
            val got = b.library.workouts.single()
            assertEquals(r.name, got.name)
            assertEquals(r.exercises.map { it.exId to it.rest }, got.exercises.map { it.exId to it.rest })
            assertEquals(r.exercises.map { e -> e.sets.map { it.v } }, got.exercises.map { e -> e.sets.map { it.v } })
            assertEquals(Screen.ROUTINES, b.session.screen)
        }
    }

    @Test fun codeIsFoundInsideAChatMessage() {
        val r = fresh().library.workouts[0]
        val wrapped = "[10:42] Alex: try this one!\n\n" + ShareCodec.message(r, WeightUnit.KG) + "\n\nsee you at 6"
        assertEquals(r.name, ShareCodec.decode(wrapped)!!.n)
        assertTrue(ShareCodec.encode(ShareCodec.fromRoutine(r)).length < 1500) // fits a QR code comfortably
    }

    @Test fun customExercisesTravelWithTheRoutine() {
        // Phone A makes an exercise and a routine with it.
        var a = fresh()
        a = Logic.openSheet(Logic.newDraft(a), SheetMode.DRAFT)
        a = Logic.openExForm(a, SheetMode.DRAFT, "Zercher Squat")
        a = Logic.exForm(a) { it.copy(muscle = "Legs", eq = "Barbell") }
        a = Logic.saveExForm(a) // creates and adds it to the draft
        a = Logic.openSheet(a, SheetMode.DRAFT)
        a = Logic.openExForm(a, SheetMode.DRAFT, "Hill Sprints")
        a = Logic.exForm(a) { it.copy(cardio = true, cal = CalKind.RUN) }
        a = Logic.saveExForm(a)
        a = Logic.saveDraft(Logic.draftName(a, "Leg Day"))
        val routine = a.library.workouts.first { it.name == "Leg Day" }
        assertEquals(2, routine.exercises.size)
        val text = ShareCodec.message(routine, WeightUnit.KG)

        // Phone B has never seen these exercises.
        var b = importInto(fresh(), text)
        val got = b.library.workouts.first { it.name == "Leg Day" }
        val custom = b.library.custom
        assertEquals(listOf("Zercher Squat", "Hill Sprints"), custom.map { it.name })
        assertEquals(CalKind.RUN, custom[1].cal)
        assertEquals(custom.map { it.id }, got.exercises.map { it.exId })
        assertEquals(20.0, got.exercises[1].sets[0].v.min!!, 0.0)

        // Importing again reuses the exercises and doesn't clash with the routine name.
        b = importInto(b, text)
        assertEquals(2, b.library.custom.size)
        assertTrue(b.library.workouts.any { it.name == "Leg Day (2)" })
    }

    @Test fun deletedExercisesComeBackInsteadOfDuplicating() {
        var s = Logic.openExForm(fresh(), null, "Sled Push")
        s = Logic.saveExForm(s)
        val id = s.library.custom.single().id
        s = Logic.confirmOk(Logic.askDeleteExercise(Logic.editExercise(s, id)), 0)
        assertTrue(s.library.custom.single().archived)
        assertTrue(Logic.exerciseList(s, "sled", "All").isEmpty())
        s = Logic.saveExForm(Logic.openExForm(s, null, "sled push"))
        assertEquals(id, s.library.custom.single().id)
        assertTrue(!s.library.custom.single().archived)
    }

    @Test fun duplicateNamesAreRefused() {
        var s = Logic.openExForm(fresh(), null, "bench press")
        assertNotNull(Logic.exFormProblem(s))
        assertTrue(Logic.saveExForm(s) === s)
        s = Logic.exForm(s) { it.copy(name = "Bench Press (paused)") }
        assertNull(Logic.exFormProblem(s))
    }

    @Test fun garbageIsRejectedQuietly() {
        val r = fresh().library.workouts[0]
        val code = ShareCodec.encode(ShareCodec.fromRoutine(r))
        val bad = listOf(
            "", "hello", "GYMCEL1:", "GYMCEL1:!!!!!!!!!!", "GYMCEL1:AAAAAAAAAAAA", code.dropLast(20), code.substring(0, 30),
            code.replaceRange(20, 24, "zzzz"), "GYMCEL1:" + "A".repeat(39_000),
        )
        for (t in bad) assertNull(t.take(40), ShareCodec.decode(t))
        val s = Logic.openImport(fresh(), code.dropLast(20))
        assertNotNull(s.ui.importing!!.error)
        assertTrue(Logic.confirmImport(s) === s)
    }

    @Test fun zipBombIsRefused() {
        val raw = ByteArray(20_000_000) { ' '.code.toByte() }
        val d = Deflater(9, true).apply { setInput(raw); finish() }
        val out = ByteArrayOutputStream(); val buf = ByteArray(65536)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        val code = "GYMCEL1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
        assertNull(ShareCodec.decode(code))
    }

    @Test fun hostileValuesAreClamped() {
        val json = """{"v":1,"n":"   ${"x".repeat(500)}","e":[{"x":"bench","r":99999,"s":[[1e308,-5,null],[null,null,null]]},{"x":"../../etc","s":[[1,2,3]]},{"x":"ok_id","s":[]}]}"""
        val r = ShareCodec.decode(encodeRaw(json))!!
        assertEquals(80, r.n.length)
        assertEquals(1, r.e.size) // bad id and empty exercise dropped
        assertEquals(600, r.e[0].r)
        assertEquals(100_000.0, r.e[0].s[0][0]!!, 0.0)
        val s = importInto(fresh(), encodeRaw(json))
        assertEquals(0.0, s.library.workouts[0].exercises[0].sets[0].v.reps!!, 0.0) // negative reps clamped
    }

    @Test fun mutatedCodesNeverCrash() {
        val r = fresh().library.workouts[1]
        val code = ShareCodec.encode(ShareCodec.fromRoutine(r))
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val rnd = Random(3)
        repeat(5000) {
            val chars = code.toCharArray()
            repeat(rnd.nextInt(1, 6)) { val i = rnd.nextInt(8, chars.size); chars[i] = alphabet.random(rnd) }
            val decoded = ShareCodec.decode(String(chars))
            if (decoded != null) {
                assertTrue(decoded.n.isNotBlank() && decoded.e.isNotEmpty())
                importInto(fresh(), String(chars)) // must not throw
            }
        }
    }

    private fun encodeRaw(json: String): String {
        val d = Deflater(9, true).apply { setInput(json.toByteArray()); finish() }
        val out = ByteArrayOutputStream(); val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        return "GYMCEL1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }
}

package app.gymcel

import app.gymcel.domain.LibraryData
import app.gymcel.domain.Routine
import app.gymcel.domain.mkC
import app.gymcel.domain.mkS

/** The prototype's demo routines: a varied, well-known set of data for tests. */
fun demoLibrary() = LibraryData(
    workouts = listOf(
        Routine("w1", "Push Day", listOf(mkS("bench", 3, 60.0, 8.0, 8.0, 150), mkS("incline", 3, 22.0, 10.0, 8.0), mkS("ohp", 3, 40.0, 8.0, 8.0), mkS("pushdown", 3, 25.0, 12.0, null, 60))),
        Routine("w2", "Pull Day", listOf(mkS("deadlift", 3, 100.0, 5.0, 8.0, 180), mkS("pullup", 3, 0.0, 8.0, null), mkS("row", 3, 55.0, 8.0, 8.0), mkS("curl", 3, 25.0, 10.0, null, 60))),
        Routine("w3", "Legs", listOf(mkS("squat", 4, 80.0, 6.0, 8.0, 180), mkS("rdl", 3, 70.0, 8.0, 7.5), mkS("legpress", 3, 140.0, 12.0, null, 90), mkS("calf", 3, 60.0, 15.0, null, 60))),
        Routine("w4", "Engine", listOf(mkC("rower", 10.0, 125.0, 5.0), mkC("treadmill", 20.0, 330.0, 1.0), mkC("seated", 15.0, 22.0, 8.0))),
    ),
    starred = listOf("w1"),
)

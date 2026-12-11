package ru.babycheck

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DiaryMigrationTest {
    @Test fun versionOneEventsSurviveAddingCareItems() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-${UUID.randomUUID()}.db"
        val original = Event("old-sleep", SLEEP, 60_000L, end = 120_000L, updated = 130_000L)
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { legacy ->
                legacy.execSQL(
                    """CREATE TABLE events (
                        id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, start INTEGER NOT NULL,
                        end INTEGER, detail TEXT NOT NULL, value REAL, note TEXT NOT NULL, updated INTEGER NOT NULL)""",
                )
                legacy.execSQL(
                    "INSERT INTO events VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    arrayOf(original.id, original.kind, original.start, original.end, original.detail,
                        original.value, original.note, original.updated),
                )
                legacy.version = 1
            }
            val db = Room.databaseBuilder(context, DiaryDb::class.java, name)
                .addMigrations(addCareItems, addMedicines, addPlannerRemindersAndWellbeing, addFoodObservations, addMedicalHistory).build()
            try {
                assertEquals(listOf(original), db.events().all())
                val appointment = CareItem("appointment", CARE_APPOINTMENT, "Массаж", "2026-12-10", "15:00", remindBeforeMinutes = 30)
                db.care().put(appointment)
                assertEquals(listOf(appointment), db.care().all())
                val medicine = MedicineItem("medicine", "Препарат")
                db.medicines().put(medicine)
                assertEquals(listOf(medicine), db.medicines().all())
                assertEquals(listOf(original), db.events().all())
                val given = Event("given", MEDICINE_GIVEN, 150_000L, detail = "Препарат", dose = "1 мерная ложка")
                db.events().put(given)
                assertEquals(listOf(given, original), db.events().all())
                val food = Event("food", SOLIDS, 200_000L, detail = "Каша",
                    foodObservation = FoodObservation(listOf("Арахис", "Груша"), reaction = true))
                db.events().put(food)
                assertEquals(listOf(food, given, original), db.events().all())
                val visit = MedicalRecord("visit", MEDICAL_VISIT, "Педиатр", "2026-12-10")
                val photo = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
                db.saveMedical(visit, listOf(photo))
                assertEquals(listOf(visit), db.medical().all())
                assertArrayEquals(photo, db.medical().photos(visit.id).single().jpeg)
                db.medical().delete(visit.id)
                assertEquals(emptyList<MedicalPhoto>(), db.medical().photos(visit.id))
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}

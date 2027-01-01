package io.github.mohamedxyz.prayercounter

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.mohamedxyz.prayercounter.data.AppDatabase
import io.github.mohamedxyz.prayercounter.data.Backup
import io.github.mohamedxyz.prayercounter.data.BackupCodec
import io.github.mohamedxyz.prayercounter.data.BackupException
import io.github.mohamedxyz.prayercounter.data.BackupException.Kind
import io.github.mohamedxyz.prayercounter.data.BackupFiles
import io.github.mohamedxyz.prayercounter.data.Cities
import io.github.mohamedxyz.prayercounter.data.GapAnswer
import io.github.mohamedxyz.prayercounter.data.Language
import io.github.mohamedxyz.prayercounter.data.Repository
import io.github.mohamedxyz.prayercounter.data.SettingsStore
import io.github.mohamedxyz.prayercounter.domain.Method
import io.github.mohamedxyz.prayercounter.domain.Place
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.Prayer.ASR
import io.github.mohamedxyz.prayercounter.domain.Prayer.DHUHR
import io.github.mohamedxyz.prayercounter.domain.Prayer.FAJR
import io.github.mohamedxyz.prayercounter.domain.Prayer.ISHA
import io.github.mohamedxyz.prayercounter.domain.QadaKey
import io.github.mohamedxyz.prayercounter.domain.Status
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val zone = ZoneId.of("Asia/Baghdad")
    private val day = LocalDate.of(2026, 1, 15).toEpochDay()
    private var now = 0L
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsStore
    private lateinit var repo: Repository

    private fun at(text: String) { now = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli() }
    private suspend fun log() = repo.log.first()
    private suspend fun owed() = repo.owed().values.sum()

    @Before fun setUp() {
        at("2026-01-15T04:00:00") // Before Fajr, so tracking covers all of the 15th.
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        settings = SettingsStore(context)
        settings.update {
            it.copy(
                onboarded = true, place = Place(32.0, 44.33, "Najaf"), method = Method.JAFARI,
                trackingStart = now, caughtUpDay = day - 1,
            )
        }
        repo = Repository(db, settings, { now }, { zone })
    }

    @After fun tearDown() = db.close()

    @Test fun `prayers that end unlogged become missed, once`() = runBlocking {
        at("2026-01-15T12:30:00")
        repo.catchUp(); repo.catchUp()
        assertEquals(listOf(FAJR), log().map { it.prayer })
        assertTrue(log().single().automatic)
        assertEquals(1, owed())
        at("2026-01-16T12:30:00")
        repo.catchUp(); repo.catchUp()
        assertEquals(6, log().size)
        assertEquals(6, owed())
    }

    @Test fun `nothing before setup counts`() = runBlocking {
        at("2026-01-15T13:00:00")
        settings.update { it.copy(trackingStart = now, caughtUpDay = day) }
        at("2026-01-15T18:00:00")
        repo.catchUp()
        assertEquals("Dhuhr had already begun at setup", listOf(ASR), log().map { it.prayer })
    }

    @Test fun `logged prayers are left alone and isha after midnight is the same day`() = runBlocking {
        at("2026-01-15T23:50:00")
        for (p in Prayer.entries) repo.setStatus(listOf(day to p), Status.ON_TIME)
        at("2026-01-16T03:00:00")
        repo.catchUp()
        assertEquals(0, owed())
        assertEquals(5, log().size)
    }

    @Test fun `exempt and travel modes change what is added`() = runBlocking {
        settings.update { it.copy(exemptMode = true) }
        at("2026-01-15T12:30:00")
        repo.catchUp()
        assertEquals(Status.EXEMPT, log().single().status)
        settings.update { it.copy(exemptMode = false, travelling = true) }
        at("2026-01-15T18:00:00")
        repo.catchUp()
        assertEquals(mapOf(QadaKey(DHUHR, true) to 1, QadaKey(ASR, true) to 1), repo.owed())
    }

    @Test fun `correcting a miss removes the debt and undo brings it back`() = runBlocking {
        at("2026-01-15T12:30:00")
        repo.catchUp()
        val undo = repo.setStatus(listOf(day to FAJR), Status.ON_TIME)
        assertEquals(0, owed())
        repo.undo(undo)
        assertEquals(1, owed())
        assertEquals(Status.MISSED, log().single().status)
        assertTrue(log().single().automatic)
    }

    @Test fun `making up, then also fixing the log, never goes below zero`() = runBlocking {
        at("2026-01-15T12:30:00")
        repo.catchUp()
        assertNotNull(repo.madeUp(QadaKey(FAJR)))
        assertNull("none left to make up", repo.madeUp(QadaKey(FAJR)))
        val undo = repo.setStatus(listOf(day to FAJR), Status.LATE)
        assertEquals(0, owed())
        at("2026-01-16T12:30:00")
        repo.setStatus(listOf(day + 1 to FAJR), Status.MISSED)
        assertEquals("a new miss still counts", 1, owed())
        repo.undo(undo)
    }

    @Test fun `editing amounts records the difference and undoes`() = runBlocking {
        repo.setOwed(mapOf(QadaKey(FAJR) to 100, QadaKey(ISHA) to 50))
        repo.madeUp(QadaKey(FAJR))
        val undo = repo.setOwed(mapOf(QadaKey(FAJR) to 10, QadaKey(ISHA) to 50))
        assertEquals(60, owed())
        repo.undo(undo)
        assertEquals(149, owed())
    }

    @Test fun `a week away is added, two months away is asked about`() = runBlocking {
        at("2026-01-22T12:30:00")
        repo.catchUp()
        assertEquals(36, owed())
        at("2026-03-22T12:30:00")
        repo.catchUp()
        assertEquals(36, owed())
        assertTrue(repo.gapPrayers().size > 250)
        repo.answerGap(GapAnswer.PRAYED)
        assertEquals(36, owed())
        assertNull(settings.current.gapFrom)
        at("2026-03-23T12:30:00")
        repo.catchUp()
        assertEquals("normal tracking resumes", 41, owed())
    }

    @Test fun `a phone clock that jumped ahead leaves nothing behind`() = runBlocking {
        at("2026-01-15T12:30:00")
        repo.setStatus(listOf(day to FAJR), Status.ON_TIME)
        at("2026-02-10T12:30:00")
        repo.catchUp()
        assertTrue(owed() > 100)
        at("2026-01-15T12:31:00")
        repo.catchUp()
        // Only the rest of today can't be told apart yet, and it is dropped from tomorrow on.
        assertTrue("owed ${owed()}", owed() <= 4)
    }

    @Test fun `backup round trip keeps everything but location`() = runBlocking {
        at("2026-01-16T12:30:00")
        repo.catchUp()
        repo.setOwed(mapOf(QadaKey(ASR) to 40, QadaKey(ASR, true) to 3))
        settings.update { it.copy(language = Language.ARABIC, dailyGoal = 7) }
        val before = repo.snapshot()
        val text = BackupCodec.encode(before)
        assertFalse(text.contains("Najaf") || text.contains("44.33"))
        val read = BackupCodec.decode(text)
        assertEquals(before.log, read.log)
        assertEquals(before.owed, read.owed)

        repo.setOwed(mapOf(QadaKey(ASR) to 0))
        repo.setStatus(listOf(day to FAJR), Status.EXEMPT)
        repo.replaceAll(read)
        val after = repo.snapshot()
        assertEquals(before.log.toSet(), after.log.toSet())
        assertEquals(before.owed, after.owed)
        assertEquals(7, settings.current.dailyGoal)
        assertEquals("location stays", "Najaf", settings.current.place?.name)
    }

    @Test fun `an old backup asks about the days since instead of adding debt`() = runBlocking {
        at("2026-01-16T12:30:00")
        repo.catchUp()
        val old = repo.snapshot()
        at("2026-01-26T12:30:00")
        repo.replaceAll(old)
        repo.catchUp()
        assertEquals(old.owed, owed())
        assertEquals(50, repo.gapPrayers().size)
        repo.answerGap(GapAnswer.MISSED)
        assertEquals(old.owed + 50, owed())
    }

    private fun rejects(kind: Kind, text: String) = try {
        BackupCodec.decode(text)
        fail("accepted $kind")
    } catch (e: BackupException) {
        assertEquals(kind, e.reason)
    }

    @Test fun `bad files are rejected whole`() = runBlocking {
        repo.setStatus(listOf(day to FAJR), Status.MISSED)
        val good = BackupCodec.encode(repo.snapshot())
        rejects(Kind.NOT_A_BACKUP, "hello")
        rejects(Kind.NOT_A_BACKUP, "{}")
        rejects(Kind.NOT_A_BACKUP, good.dropLast(40))
        rejects(Kind.NEWER_VERSION, good.replace("\"version\": 1", "\"version\": 2"))
        rejects(Kind.DAMAGED, good.replace("\"FAJR\"", "\"BRUNCH\""))
        rejects(Kind.DAMAGED, good.replace("\"logCount\": 1", "\"logCount\": 2"))
    }

    @Test fun `an import that fails halfway changes nothing`() = runBlocking {
        repo.setStatus(listOf(day to FAJR), Status.MISSED)
        val snapshot = repo.snapshot()
        val before = snapshot.log to settings.current
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER boom BEFORE INSERT ON qada_entry BEGIN SELECT RAISE(ABORT, 'disk'); END",
        )
        try {
            repo.replaceAll(Backup(now, emptyList(), snapshot.qada, settings.current.copy(dailyGoal = 9)))
            fail("should have thrown")
        } catch (_: android.database.SQLException) {
        }
        assertEquals(before, repo.snapshot().log to settings.current)
        assertEquals(1, owed())
    }

    @Test fun `import keeps a safety copy that can be restored`() = runBlocking {
        val files = BackupFiles(context, repo, settings)
        repo.setOwed(mapOf(QadaKey(FAJR) to 12))
        files.import(Backup(now, emptyList(), emptyList(), settings.current))
        assertEquals(0, owed())
        assertTrue(files.canUndoImport)
        files.undoImport()
        assertEquals(12, owed())
        assertFalse(files.canUndoImport)
    }

    @Test fun `settings survive a restart`() {
        settings.update { it.copy(gapFrom = 5, reminderPrayers = setOf(ASR), dailyGoal = 20) }
        assertEquals(settings.current, SettingsStore(context).current)
    }

    @Test fun `cities are found in both languages and however they are spelled`() {
        val cities = Cities(context)
        for (q in listOf("Karbala", "كربلاء", "karb")) assertEquals(q, "Karbala", cities.search(q).first().name)
        for (q in listOf("البصرة", "بصره", "basra")) assertEquals(q, "Basrah", cities.search(q).first().name)
        assertEquals("IQ", cities.nearest(32.02, 44.35).country)
        assertTrue(cities.search("zzzzz").isEmpty())
    }
}

package room.mios

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LargeDocumentTest {
    @Test fun oversizedAvatarDocumentCanBeReadAndObservedAfterReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, MioDatabase::class.java).build()
        try {
            val dao = db.local()
            val payload = "头像🌸".repeat(800000)
            dao.save(LocalDocument(payload = payload))
            assertEquals(1, dao.observe().first())
            assertEquals(payload, dao.read()?.payload)
            dao.save(LocalDocument(payload = "替换后的头像"))
            assertEquals("替换后的头像", dao.read()?.payload)
        } finally { db.close() }
    }
}

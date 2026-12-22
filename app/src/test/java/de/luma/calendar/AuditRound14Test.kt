package de.luma.calendar

import android.content.Intent
import android.os.Bundle
import android.os.Parcel
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35], application = CalendarApplication::class)
class AuditRound14Test {
    @Test fun aFailedUpdateCheckDoesNotPostponeTheNextAutomaticCheck() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        Updater.check(app) { throw java.io.IOException("offline") }
        assertEquals(0L, Updater.lastChecked(app))
        assertTrue(Updater.state is UpdateState.Failed)
        Updater.check(app) { null }
        assertTrue(Updater.lastChecked(app) > 0)
        assertEquals(UpdateState.UpToDate, Updater.state)
    }

    @Test fun extrasFromAnotherAppThatCannotBeReadAreDropped() {
        val parcel = Parcel.obtain()
        try {
            Bundle().apply { putString("page", "settings"); putParcelable("x", Broken()) }.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val intent = Intent().apply { replaceExtras(Bundle.CREATOR.createFromParcel(parcel)) }
            if (android.os.Build.VERSION.SDK_INT < 33) assertTrue(runCatching { Intent(intent).getStringExtra("page") }.isFailure)
            val page = intent.readable().getStringExtra("page")
            if (android.os.Build.VERSION.SDK_INT < 33) assertNull(page)
        } finally { parcel.recycle() }
    }

    class Broken : android.os.Parcelable {
        override fun describeContents() = 0
        override fun writeToParcel(dest: Parcel, flags: Int) { dest.writeInt(1) }
        companion object {
            @JvmField val CREATOR = object : android.os.Parcelable.Creator<Broken> {
                override fun createFromParcel(source: Parcel): Broken = throw android.os.BadParcelableException("foreign")
                override fun newArray(size: Int) = arrayOfNulls<Broken>(size)
            }
        }
    }
}

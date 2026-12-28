package de.luma.calendar

import android.util.AtomicFile
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Implements(AtomicFile::class)
class ReplacingAtomicFile {
    companion object {
        @JvmStatic @Implementation(minSdk = 30)
        fun rename(source: File, target: File) { Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING) }
    }
}

package com.drdisagree.teledrive.core.files

import android.content.Context
import android.os.Environment
import com.drdisagree.teledrive.core.account.AndroidAccountRegistry
import java.io.File

class AndroidStoragePaths(
    private val context: Context
) : AppStoragePaths {

    private val slotId: String
        get() = AndroidAccountRegistry.activeSlot(context)

    override val filesDir: File
        get() = AndroidAccountRegistry.filesDirFor(context, slotId)

    override val cacheDir: File
        get() = AndroidAccountRegistry.cacheDirFor(context, slotId)

    override val externalCacheDir: File?
        get() = context.externalCacheDir

    override val externalStorageRoot: File?
        get() = Environment.getExternalStorageDirectory()
}

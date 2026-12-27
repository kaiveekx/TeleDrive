package com.drdisagree.teledrive.data.local.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.drdisagree.teledrive.core.account.AndroidAccountRegistry
import java.util.concurrent.ConcurrentHashMap
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

private val dataStoreCache = ConcurrentHashMap<String, DataStore<Preferences>>()

val preferencesModule = module {
    single<DataStore<Preferences>> {
        val context = androidContext()
        val storeName = AndroidAccountRegistry.dataStoreNameFor(AndroidAccountRegistry.activeSlot(context))
        dataStoreCache.getOrPut(storeName) {
            PreferenceDataStoreFactory.create {
                context.preferencesDataStoreFile(storeName)
            }
        }
    }
}

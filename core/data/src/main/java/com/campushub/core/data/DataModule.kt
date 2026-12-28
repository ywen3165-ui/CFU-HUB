package com.campushub.core.data

import com.campushub.core.data.db.CampusDatabase
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val dataModule = module {
    single<CredentialStore> { EncryptedCredentialStore(androidContext()) }
    single { CampusDatabase.build(androidContext()) }
    single { get<CampusDatabase>().serviceCacheDao() }
    single { SettingsStore(androidContext()) }
}

package com.bsbapp.di

import com.bsbapp.data.bible.BibleSqliteStore
import com.bsbapp.data.bible.BibleStore
import com.bsbapp.data.prefs.ReaderPreferencesRepository
import com.bsbapp.data.prefs.ReaderPreferencesStore
import com.bsbapp.data.repository.BibleRepository
import com.bsbapp.data.repository.UserDataRepository
import com.bsbapp.data.user.UserDatabase
import com.bsbapp.ui.library.LibraryViewModel
import com.bsbapp.ui.picker.PickerViewModel
import com.bsbapp.ui.reader.ReaderViewModel
import com.bsbapp.ui.search.SearchViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.bind
import org.koin.dsl.module

val appModule = module {
    single { BibleSqliteStore.create(androidContext()) } bind BibleStore::class
    single { UserDatabase.create(androidContext()) }
    single { get<UserDatabase>().userDao() }

    single { ReaderPreferencesRepository(androidContext()) } bind ReaderPreferencesStore::class
    single { BibleRepository(get()) }
    single { UserDataRepository(get()) }

    viewModel { ReaderViewModel(get(), get(), get()) }
    viewModel { PickerViewModel(get(), get(), get()) }
    viewModel { SearchViewModel(get()) }
    viewModel { LibraryViewModel(get(), get()) }
}

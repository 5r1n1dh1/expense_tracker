package com.srinidhi.kharch.di

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.srinidhi.kharch.R
import com.srinidhi.kharch.core.model.Category
import com.srinidhi.kharch.core.model.Expense
import com.srinidhi.kharch.core.time.Clock
import com.srinidhi.kharch.core.time.SystemClock
import com.srinidhi.kharch.data.auth.GoogleSignInClient
import com.srinidhi.kharch.data.local.AppDatabase
import com.srinidhi.kharch.data.local.CategoryDao
import com.srinidhi.kharch.data.local.ExpenseDao
import com.srinidhi.kharch.data.local.OutboxDao
import com.srinidhi.kharch.data.local.WorkspaceDao
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.remote.FirestoreRemoteDataSource
import com.srinidhi.kharch.data.remote.RemoteLedger
import com.srinidhi.kharch.data.repository.LocalExpenseRepository
import com.srinidhi.kharch.data.repository.RoomCategoryCatalog
import com.srinidhi.kharch.data.workspace.MembershipStore
import com.srinidhi.kharch.domain.LedgerQuery
import com.srinidhi.kharch.domain.expense.CategoryCatalog
import com.srinidhi.kharch.domain.expense.ExpenseRepository
import com.srinidhi.kharch.domain.sync.QuotaGovernor
import com.srinidhi.kharch.sync.SyncTrigger
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.ZoneId
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Module
@InstallIn(SingletonComponent::class)
object LedgerModule {

    @Provides
    @Singleton
    fun provideClock(): Clock = SystemClock()

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context, clock: Clock): AppDatabase =
        AppDatabase.builder(context, clock).build()

    @Provides
    fun provideExpenseDao(database: AppDatabase): ExpenseDao = database.expenseDao()

    @Provides
    fun provideCategoryDao(database: AppDatabase): CategoryDao = database.categoryDao()

    @Provides
    @Singleton
    fun provideExpenseRepository(
        dao: ExpenseDao,
        clock: Clock,
        syncTrigger: SyncTrigger,
    ): ExpenseRepository = LocalExpenseRepository(dao, clock) {
        syncTrigger.onLocalDataChanged()
    }

    @Provides
    @Singleton
    fun provideCategoryCatalog(dao: CategoryDao): CategoryCatalog = RoomCategoryCatalog(dao)

    @Provides
    @Singleton
    fun provideZoneId(): ZoneId = ZoneId.systemDefault()

    @Provides
    @Singleton
    fun provideLedgerQuery(
        expenses: ExpenseRepository,
        categories: CategoryCatalog,
    ): LedgerQuery = object : LedgerQuery {
        override fun observeExpenses(): Flow<List<Expense>> = expenses.observeAll()

        override fun observeCategories(): Flow<List<Category>> = categories.observeAll()
    }

    @Provides
    @Singleton
    fun provideSettingsStore(@ApplicationContext context: Context): SettingsStore =
        SettingsStore.create(context)

    @Provides
    fun provideWorkspaceDao(database: AppDatabase): WorkspaceDao = database.workspaceDao()

    @Provides
    fun provideOutboxDao(database: AppDatabase): OutboxDao = database.outboxDao()

    @Provides
    @Singleton
    fun provideQuotaGovernor(clock: Clock): QuotaGovernor = QuotaGovernor(clock)

    @Provides
    @Singleton
    fun provideFirebaseFirestore(@ApplicationContext context: Context): FirebaseFirestore {
        val dbId = context.getString(R.string.firestore_database_id)
        return FirebaseFirestore.getInstance(dbId)
    }

    @Provides
    @Singleton
    fun provideRemoteLedger(dataSource: FirestoreRemoteDataSource): RemoteLedger = dataSource

    @Provides
    @Singleton
    fun provideMembershipStore(dataSource: FirestoreRemoteDataSource): MembershipStore = dataSource

    @Provides
    @Singleton
    fun provideGoogleSignInClient(@ApplicationContext context: Context): GoogleSignInClient =
        GoogleSignInClient(context)
}

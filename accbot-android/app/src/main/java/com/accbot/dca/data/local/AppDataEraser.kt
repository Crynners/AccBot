package com.accbot.dca.data.local

import android.content.Context
import com.accbot.dca.presentation.utils.deleteSharedExports
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Removes the user's data for "Delete all data": keys, both environments' databases, plans
 * shared by other people with their keys, and leftover export files. The databases are
 * wiped whole, so a newly added table can not be forgotten here.
 */
@Singleton
class AppDataEraser internal constructor(
    private val clearCredentials: () -> Unit,
    private val sharedPlanStore: SharedPlanStore,
    private val databases: () -> List<DcaDatabase>,
    private val deleteExports: () -> Unit
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        credentialsStore: CredentialsStore,
        sharedPlanStore: SharedPlanStore
    ) : this(
        clearCredentials = {
            check(credentialsStore.clearAllCredentialsBothEnvironments()) { "Could not delete API keys" }
        },
        sharedPlanStore = sharedPlanStore,
        databases = { listOf(false, true).map { DcaDatabase.getInstance(context, isSandbox = it) } },
        deleteExports = { deleteSharedExports(context) }
    )

    /** Keys go first, so an interrupted run never leaves access to an exchange behind. */
    suspend fun eraseAll() = withContext(Dispatchers.IO) {
        clearCredentials()
        sharedPlanStore.deleteAll()
        databases().forEach { it.clearAllTables() }
        deleteExports()
    }
}

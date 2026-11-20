package com.aistudymentor.data.repository

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.remote.dto.progress.*
import com.aistudymentor.ui.progress.ProgressViewModel
import com.aistudymentor.ui.progress.InsightPanelState
import com.aistudymentor.usecase.progress.*
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.*
import org.junit.Assert.*
import java.lang.reflect.Proxy
import java.time.Clock

class ProgressInsightPersistentViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var cache: ProgressInsightRepositoryImpl
    private val stats = MutableStateFlow(ProgressSummaryDto(2, emptyList(), 0,0,0,0,emptyList()))
    private var calls = 0
    @Volatile private var failWrites = false
    private var response: suspend () -> AppResult<InsightDto> = { AppResult.Success(InsightDto("Nhận xét mẫu test")) }
    @Before fun setup(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        db.profileDao().insert(ProfileEntity(userUid = "owner", email = "vm@example.test", updatedAt = 1))
        cache = ProgressInsightRepositoryImpl(db,
            com.aistudymentor.data.local.file.ProgressJsonStore(progressFiles(db).directory) {
                if (failWrites) throw java.io.IOException("disk failure")
            })
    }
    @After fun close() { db.close(); progressFiles(db).directory.deleteRecursively() }
    private suspend fun vm(online: Boolean = true) = withContext(Dispatchers.Main) {
        val progress = object : IProgressRepository {
            override fun observeSummary(fromMillis: Long?, untilMillis: Long?) = stats
        }
        val ai = Proxy.newProxyInstance(IAiRepository::class.java.classLoader,
            arrayOf(IAiRepository::class.java)) { _, method, _ ->
            check(method.name == "insight")
            calls++
            runBlocking { response() }
        } as IAiRepository
        ProgressViewModel(SavedStateHandle(), GetProgressSummaryUseCase(progress),
            GetInsightsUseCase(progress, ai, Clock.systemUTC(), cache) { online },
            ObserveSavedInsightsUseCase(cache), SaveInsightsUseCase(cache))
    }
    private suspend fun await(vm: ProgressViewModel, predicate: (InsightPanelState) -> Boolean) =
        withTimeout(7000) { vm.insightState.first(predicate) }
    private suspend fun dispose(vm: ProgressViewModel, job: Job) {
        job.cancelAndJoin()
        withContext(Dispatchers.Main) { vm.viewModelScope.cancel() }
    }

    @Test fun freshViewModelLoadsSavedReportOfflineWithoutCallingAiAgain(): Unit = runBlocking {
        var vm = vm()
        var job = launch { vm.insightState.collect() }
        try {
            await(vm) { it.canGenerate }
            withContext(Dispatchers.Main) { vm.generateInsight() }
            val report = await(vm) { it.report?.savedLocally == true && !it.loading }.report!!
            dispose(vm, job)
            vm = vm(false)
            job = launch { vm.insightState.collect() }
            assertEquals(report, await(vm) { it.report != null }.report)
            assertEquals(1, calls)
            withContext(Dispatchers.Main) { vm.generateInsight() }
            val failed = await(vm) { it.error?.code == "NETWORK" }
            assertEquals(report, failed.report)
            assertEquals(1, calls)
        } finally { dispose(vm, job) }
    }

    @Test fun saveFailureKeepsResponseAndRetryDoesNotSpendAnotherAiCall(): Unit = runBlocking {
        failWrites = true
        val vm = vm()
        val job = launch { vm.insightState.collect() }
        try {
            await(vm) { it.canGenerate }
            withContext(Dispatchers.Main) { vm.generateInsight() }
            val unsaved = await(vm) { it.unsaved && !it.loading }
            assertNotNull(unsaved.report)
            assertEquals(1, calls)
            failWrites = false
            withContext(Dispatchers.Main) { vm.retryInsightCache() }
            await(vm) { it.report?.savedLocally == true && !it.unsaved }
            assertEquals(1, calls)
        } finally { dispose(vm, job) }
    }

    @Test fun changingStatisticsMarksPersistedReportStaleWithoutNetwork(): Unit = runBlocking {
        val vm = vm()
        val job = launch { vm.insightState.collect() }
        try {
            await(vm) { it.canGenerate }
            withContext(Dispatchers.Main) { vm.generateInsight() }
            await(vm) { it.report?.savedLocally == true }
            stats.value = stats.value.copy(totalQuestions = 3)
            await(vm) { it.stale }
            assertEquals(1, calls)
            withContext(Dispatchers.Main) { vm.selectPeriod(ProgressPeriod.MONTH) }
            await(vm) { it.canGenerate && it.report == null }
            assertEquals(1, calls)
        } finally { dispose(vm, job) }
    }
}

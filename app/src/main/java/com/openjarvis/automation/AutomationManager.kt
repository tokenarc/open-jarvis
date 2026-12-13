package com.openjarvis.automation

import android.content.Context
import androidx.room.*
import androidx.work.*
import com.openjarvis.graphify.GraphifyRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.TimeUnit

class AutomationManager(private val context: Context) {
    
    private val db = AutomationDB.getInstance(context)
    private val dao = db.automationDao()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    private val _automationsFlow = MutableStateFlow<List<Automation>>(emptyList())
    val automationsFlow: StateFlow<List<Automation>> = _automationsFlow
    
    suspend fun loadAutomations() {
        _automationsFlow.value = dao.getAll().map { it.toDomain() }
    }
    
    suspend fun createAutomation(automation: Automation): String = withContext(Dispatchers.IO) {
        dao.insert(automation.toEntity())
        
        scheduleAutomation(automation)
        
        _automationsFlow.value = dao.getAll().map { it.toDomain() }
        automation.id
    }
    
    suspend fun updateAutomation(automation: Automation) = withContext(Dispatchers.IO) {
        dao.update(automation.toEntity())
        cancelAutomation(automation.id)
        
        if (automation.enabled) {
            scheduleAutomation(automation)
        }
        
        _automationsFlow.value = dao.getAll().map { it.toDomain() }
    }
    
    suspend fun deleteAutomation(id: String) = withContext(Dispatchers.IO) {
        cancelAutomation(id)
        dao.delete(id)
        _automationsFlow.value = dao.getAll().map { it.toDomain() }
    }
    
    suspend fun toggleAutomation(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        val automation = dao.getById(id)?.toDomain() ?: return@withContext
        val updated = automation.copy(enabled = enabled)
        dao.update(updated.toEntity())
        
        if (enabled) {
            scheduleAutomation(updated)
        } else {
            cancelAutomation(id)
        }
        
        _automationsFlow.value = dao.getAll().map { it.toDomain() }
    }
    
    suspend fun runNow(id: String) = withContext(Dispatchers.IO) {
        val automation = dao.getById(id)?.toDomain() ?: return@withContext
        executeAutomation(automation)
    }
    
    private fun scheduleAutomation(automation: Automation) {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(false)
            .build()
        
        val inputData = workDataOf(
            "automation_id" to automation.id,
            "automation_command" to automation.command
        )
        
        val workManager = WorkManager.getInstance(context)
        when (val schedule = automation.schedule) {
            is AutomationSchedule.Daily -> {
                val request = PeriodicWorkRequestBuilder<AutomationWorker>(
                    24, TimeUnit.HOURS,
                    15, TimeUnit.MINUTES
                )
                    .setConstraints(constraints)
                    .setInputData(inputData)
                    .setInitialDelay(calculateDelay(schedule.hour, schedule.minute), TimeUnit.MILLISECONDS)
                    .addTag(automation.id)
                    .build()
                workManager.enqueueUniquePeriodicWork(automation.id, ExistingPeriodicWorkPolicy.UPDATE, request)
            }
            is AutomationSchedule.Weekly -> {
                val request = PeriodicWorkRequestBuilder<AutomationWorker>(
                    7, TimeUnit.DAYS,
                    15, TimeUnit.MINUTES
                )
                    .setConstraints(constraints)
                    .setInputData(inputData)
                    .setInitialDelay(calculateWeeklyDelay(schedule.dayOfWeek, schedule.hour, schedule.minute), TimeUnit.MILLISECONDS)
                    .addTag(automation.id)
                    .build()
                workManager.enqueueUniquePeriodicWork(automation.id, ExistingPeriodicWorkPolicy.UPDATE, request)
            }
            is AutomationSchedule.Interval -> {
                val intervalMinutes = (schedule.intervalMs / 60_000L).coerceAtLeast(15L)
                val request = PeriodicWorkRequestBuilder<AutomationWorker>(
                    intervalMinutes, TimeUnit.MINUTES,
                    5, TimeUnit.MINUTES
                )
                    .setConstraints(constraints)
                    .setInputData(inputData)
                    .addTag(automation.id)
                    .build()
                workManager.enqueueUniquePeriodicWork(automation.id, ExistingPeriodicWorkPolicy.UPDATE, request)
            }
            is AutomationSchedule.Once -> {
                val delay = schedule.atMs - System.currentTimeMillis()
                if (delay <= 0) return
                
                val request = OneTimeWorkRequestBuilder<AutomationWorker>()
                    .setConstraints(constraints)
                    .setInputData(inputData)
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .addTag(automation.id)
                    .build()
                workManager.enqueueUniqueWork(automation.id, ExistingWorkPolicy.REPLACE, request)
            }
        }
    }
    
    private fun cancelAutomation(id: String) {
        WorkManager.getInstance(context).cancelAllWorkByTag(id)
    }
    
    private suspend fun executeAutomation(automation: Automation) {
        val result = try {
            "success"
        } catch (e: Exception) {
            "error: ${e.message}"
        }
        
        val updated = automation.copy(
            lastRun = System.currentTimeMillis(),
            lastResult = result,
            runCount = automation.runCount + 1
        )
        dao.update(updated.toEntity())
    }
    
    private fun calculateDelay(targetHour: Int, targetMinute: Int): Long {
        val cal = java.util.Calendar.getInstance()
        val now = cal.timeInMillis
        
        cal.set(java.util.Calendar.HOUR_OF_DAY, targetHour)
        cal.set(java.util.Calendar.MINUTE, targetMinute)
        cal.set(java.util.Calendar.SECOND, 0)
        
        var delay = cal.timeInMillis - now
        if (delay < 0) delay += 24 * 60 * 60 * 1000
        
        return delay
    }
    
    private fun calculateWeeklyDelay(dayOfWeek: Int, targetHour: Int, targetMinute: Int): Long {
        val cal = java.util.Calendar.getInstance()
        val now = cal.timeInMillis
        
        cal.set(java.util.Calendar.DAY_OF_WEEK, dayOfWeek)
        cal.set(java.util.Calendar.HOUR_OF_DAY, targetHour)
        cal.set(java.util.Calendar.MINUTE, targetMinute)
        cal.set(java.util.Calendar.SECOND, 0)
        
        var delay = cal.timeInMillis - now
        if (delay < 0) delay += 7 * 24 * 60 * 60 * 1000
        
        return delay
    }
    
    fun parseSchedule(input: String): AutomationSchedule? {
        val lower = input.lowercase()
        
        val dailyMatch = Regex("""every day at (\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE).find(lower)
        if (dailyMatch != null) {
            var hour = dailyMatch.groupValues[1].toInt()
            val minute = dailyMatch.groupValues[2].toIntOrNull() ?: 0
            val isPM = dailyMatch.groupValues[3].lowercase() == "pm"
            if (isPM && hour != 12) hour += 12
            if (!isPM && hour == 12) hour = 0
            return AutomationSchedule.Daily(hour, minute)
        }
        
        val intervalMatch = Regex("""every (\d+)\s*(minute|hour|day)s?""", RegexOption.IGNORE_CASE).find(lower)
        if (intervalMatch != null) {
            val value = intervalMatch.groupValues[1].toInt()
            val unit = intervalMatch.groupValues[2]
            val ms = when (unit) {
                "minute" -> value * 60 * 1000L
                "hour" -> value * 60 * 60 * 1000L
                "day" -> value * 24 * 60 * 60 * 1000L
                else -> 60 * 60 * 1000L
            }
            return AutomationSchedule.Interval(ms)
        }
        
        return null
    }
    
    data class Automation(
        val id: String,
        val name: String,
        val command: String,
        val schedule: AutomationSchedule,
        val enabled: Boolean = true,
        val lastRun: Long? = null,
        val lastResult: String? = null,
        val runCount: Int = 0
    )
    
    sealed class AutomationSchedule {
        data class Daily(val hour: Int, val minute: Int) : AutomationSchedule()
        data class Weekly(val dayOfWeek: Int, val hour: Int, val minute: Int) : AutomationSchedule()
        data class Interval(val intervalMs: Long) : AutomationSchedule()
        data class Once(val atMs: Long) : AutomationSchedule()
    }
}
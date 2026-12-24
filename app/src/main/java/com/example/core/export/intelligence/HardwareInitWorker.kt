package com.example.core.export.intelligence

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Singleton state coordinator bridging WorkManager background execution with UI observers.
 * Completely independent of the Import Engine and safe if notification permission is denied.
 */
object HardwareInitCoordinator {
    const val UNIQUE_WORK_NAME = "s5_gpu_engine_init_work"
    const val NOTIFICATION_CHANNEL_ID = "s5_hw_init_channel"
    const val NOTIFICATION_ID_PROGRESS = 5101
    const val NOTIFICATION_ID_COMPLETE = 5102

    private val _state = MutableStateFlow<InitializationState>(InitializationState.NotStarted)
    val state: StateFlow<InitializationState> = _state.asStateFlow()

    fun bootstrapFromDisk(context: Context): InitializationState {
        val repo = HardwareProfileRepository(context)
        val saved = repo.loadProfile()
        val currentFp = HardwareProfileRepository.currentDeviceFingerprint()
        val checkpoint = repo.loadCheckpoint()

        val resolved = when {
            saved != null && HardwareProfileRepository.isProfileValid(saved, currentFp) -> {
                if (checkpoint != null) repo.clearCheckpoint()
                InitializationState.Completed(saved)
            }
            saved != null -> {
                // Saved profile exists but device/OS/driver changed -> ask user to re-run
                InitializationState.NeedsRefresh
            }
            checkpoint?.inProgress == true -> {
                // Process terminated mid-run -> offer safe user-triggered resume/retry
                InitializationState.Failed("Previous initialization was interrupted. Tap Retry to resume.")
            }
            else -> InitializationState.NotStarted
        }
        _state.value = resolved
        return resolved
    }

    fun publishState(next: InitializationState) {
        _state.value = next
    }

    fun enqueueInitialization(context: Context) {
        val appCtx = context.applicationContext
        val request = OneTimeWorkRequestBuilder<HardwareInitWorker>()
            .addTag(UNIQUE_WORK_NAME)
            .build()

        // ExistingWorkPolicy.KEEP strictly prevents duplicate concurrent initialization jobs
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    context.getString(R.string.hw_init_notif_channel),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Progress updates for one-time export engine hardware analysis."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        return nm?.areNotificationsEnabled() ?: true
    }

    fun buildProgressNotification(
        context: Context,
        stageLabel: String,
        progress: Float
    ): Notification {
        ensureNotificationChannel(context)
        val pct = (progress.coerceIn(0f, 1f) * 100f).roundToInt()
        return NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.hw_init_card_title))
            .setContentText("$stageLabel ($pct%)")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, pct, false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun postCompletionNotification(context: Context, pipelineLabel: String) {
        if (!canPostNotifications(context)) return
        ensureNotificationChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notif = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.hw_init_notif_complete))
            .setContentText("Selected pipeline: $pipelineLabel")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching {
            nm.cancel(NOTIFICATION_ID_PROGRESS)
            nm.notify(NOTIFICATION_ID_COMPLETE, notif)
        }
    }
}

/**
 * AndroidX WorkManager foreground worker executing the one-time hardware processing analysis.
 * Persists stage checkpoints so interrupted runs recover cleanly without corrupting any profile.
 */
class HardwareInitWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        val repo = HardwareProfileRepository(applicationContext)
        val baseFingerprint = HardwareProfileRepository.currentDeviceFingerprint()
        val previousCheckpoint = repo.loadCheckpoint()

        // Avoid repeating work if a valid profile already exists
        val existingProfile = repo.loadProfile()
        if (existingProfile != null && HardwareProfileRepository.isProfileValid(existingProfile, baseFingerprint)) {
            repo.clearCheckpoint()
            HardwareInitCoordinator.publishState(InitializationState.Completed(existingProfile))
            return@withContext Result.success()
        }

        // Safely promote to foreground when permitted; continue normally if notifications are denied
        runCatching {
            if (HardwareInitCoordinator.canPostNotifications(applicationContext)) {
                setForeground(
                    createForegroundInfo(
                        stageLabel = InitializationStage.GPU_IDENTIFICATION.label,
                        progress = InitializationStage.GPU_IDENTIFICATION.defaultProgress
                    )
                )
            }
        }

        var gpu = previousCheckpoint?.gpu
        var codecs = previousCheckpoint?.codecs
        var metrics = previousCheckpoint?.metrics

        try {
            // Stage 1: GPU identification & synthetic offscreen performance
            emitStage(
                repo = repo,
                stage = InitializationStage.GPU_IDENTIFICATION,
                progress = 0.14f,
                message = "Reading GPU renderer & OpenGL ES capabilities...",
                fingerprint = baseFingerprint,
                gpu = gpu,
                codecs = codecs,
                metrics = metrics
            )
            val measuredGpu = HardwarePerformanceAnalyzer.identifyGpuAndMeasurePerformance(applicationContext)
            gpu = measuredGpu
            val enrichedFingerprint = baseFingerprint.copy(
                glRenderer = measuredGpu.renderer,
                glVersion = measuredGpu.glVersion
            )

            // Stage 2: Codec engine identification (NO codec/resolution/FPS/bitrate benchmarking)
            emitStage(
                repo = repo,
                stage = InitializationStage.CODEC_IDENTIFICATION,
                progress = 0.34f,
                message = "Identifying hardware encoder & decoder engines...",
                fingerprint = enrichedFingerprint,
                gpu = gpu,
                codecs = codecs,
                metrics = metrics
            )
            codecs = HardwarePerformanceAnalyzer.identifyExportCodecs()

            // Stage 3: GPU rendering analysis reporting
            emitStage(
                repo = repo,
                stage = InitializationStage.GPU_PERFORMANCE,
                progress = 0.52f,
                message = "Evaluating GPU rendering efficiency...",
                fingerprint = enrichedFingerprint,
                gpu = gpu,
                codecs = codecs,
                metrics = metrics
            )

            // Stage 4: Controlled synthetic surface transfer timing
            emitStage(
                repo = repo,
                stage = InitializationStage.SURFACE_TRANSFER,
                progress = 0.68f,
                message = "Measuring surface frame transfer overhead...",
                fingerprint = enrichedFingerprint,
                gpu = gpu,
                codecs = codecs,
                metrics = metrics
            )
            val surfaceMs = HardwarePerformanceAnalyzer.measureSurfaceTransferMs()

            // Stage 5: Memory, buffer allocation/reuse, and scheduling jitter
            emitStage(
                repo = repo,
                stage = InitializationStage.MEMORY_BUFFERS,
                progress = 0.82f,
                message = "Analyzing memory & buffer reuse efficiency...",
                fingerprint = enrichedFingerprint,
                gpu = gpu,
                codecs = codecs,
                metrics = metrics
            )
            metrics = HardwarePerformanceAnalyzer.measureMemoryAndBufferMetrics(applicationContext, surfaceMs)

            // Stage 6: Bottleneck analysis & adaptive internal pipeline selection
            emitStage(
                repo = repo,
                stage = InitializationStage.PIPELINE_SELECTION,
                progress = 0.92f,
                message = "Selecting optimal internal export pipeline...",
                fingerprint = enrichedFingerprint,
                gpu = gpu,
                codecs = codecs,
                metrics = metrics
            )
            val bottlenecks = HardwarePerformanceAnalyzer.analyzeBottlenecks(measuredGpu, codecs, metrics)
            val selectedPipeline = HardwarePerformanceAnalyzer.selectOptimalPipeline(measuredGpu, codecs, metrics)
            val preferReuse = metrics.bufferAllocFreshMs >= metrics.bufferReuseMs * 1.2f

            val profile = DeviceHardwareProfile(
                profileVersion = DeviceHardwareProfile.CURRENT_PROFILE_VERSION,
                initializedAtMillis = System.currentTimeMillis(),
                fingerprint = enrichedFingerprint,
                gpu = measuredGpu,
                codecs = codecs,
                metrics = metrics,
                bottlenecks = bottlenecks,
                selectedPipeline = selectedPipeline,
                preferBufferReusePool = preferReuse,
                preferHardwareAvcEncoder = codecs.isAvcEncoderHardware
            )

            // Stage 7: Atomic profile persistence
            emitStage(
                repo = repo,
                stage = InitializationStage.SAVING_PROFILE,
                progress = 0.98f,
                message = "Saving device hardware profile...",
                fingerprint = enrichedFingerprint,
                gpu = gpu,
                codecs = codecs,
                metrics = metrics
            )
            val savedOk = repo.saveProfile(profile)
            if (!savedOk) {
                throw IllegalStateException("Failed to persist device hardware profile.")
            }
            repo.clearCheckpoint()
            HardwareInitCoordinator.publishState(InitializationState.Completed(profile))
            HardwareInitCoordinator.postCompletionNotification(applicationContext, selectedPipeline.label)
            Result.success()
        } catch (ce: CancellationException) {
            repo.saveCheckpoint(
                InitializationCheckpoint(
                    stage = previousCheckpoint?.stage ?: InitializationStage.IDLE,
                    progress = previousCheckpoint?.progress ?: 0f,
                    message = "Initialization interrupted.",
                    inProgress = true,
                    updatedAtMillis = System.currentTimeMillis(),
                    fingerprint = baseFingerprint,
                    gpu = gpu,
                    codecs = codecs,
                    metrics = metrics
                )
            )
            HardwareInitCoordinator.publishState(
                InitializationState.Failed("Initialization was cancelled. Tap Retry when ready.")
            )
            throw ce
        } catch (e: Exception) {
            repo.saveCheckpoint(
                InitializationCheckpoint(
                    stage = InitializationStage.IDLE,
                    progress = 0f,
                    message = e.message ?: "Initialization failed.",
                    inProgress = true,
                    updatedAtMillis = System.currentTimeMillis(),
                    fingerprint = baseFingerprint,
                    gpu = gpu,
                    codecs = codecs,
                    metrics = metrics
                )
            )
            HardwareInitCoordinator.publishState(
                InitializationState.Failed(e.message ?: "Hardware analysis failed. Tap Retry.")
            )
            Result.failure()
        }
    }

    private suspend fun emitStage(
        repo: HardwareProfileRepository,
        stage: InitializationStage,
        progress: Float,
        message: String,
        fingerprint: DeviceFingerprint,
        gpu: GpuCharacteristics?,
        codecs: CodecEngineInventory?,
        metrics: PipelineMetrics?
    ) {
        repo.saveCheckpoint(
            InitializationCheckpoint(
                stage = stage,
                progress = progress,
                message = message,
                inProgress = true,
                updatedAtMillis = System.currentTimeMillis(),
                fingerprint = fingerprint,
                gpu = gpu,
                codecs = codecs,
                metrics = metrics
            )
        )
        HardwareInitCoordinator.publishState(
            InitializationState.Running(
                stage = stage,
                progress = progress,
                message = message
            )
        )
        runCatching {
            if (HardwareInitCoordinator.canPostNotifications(applicationContext)) {
                val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(
                    HardwareInitCoordinator.NOTIFICATION_ID_PROGRESS,
                    HardwareInitCoordinator.buildProgressNotification(applicationContext, stage.label, progress)
                )
            }
        }
    }

    private fun createForegroundInfo(stageLabel: String, progress: Float): ForegroundInfo {
        val notification = HardwareInitCoordinator.buildProgressNotification(
            applicationContext,
            stageLabel,
            progress
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                HardwareInitCoordinator.NOTIFICATION_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(HardwareInitCoordinator.NOTIFICATION_ID_PROGRESS, notification)
        }
    }
}

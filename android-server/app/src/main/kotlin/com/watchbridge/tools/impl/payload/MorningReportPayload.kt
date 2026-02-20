package com.watchbridge.tools.impl.payload

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class WatchDeviceInfos(
    val vender: String? = null,
    val appName: String? = null
)

@Serializable
data class PaiStats(
    val today: Int? = null,
    val total: Int? = null
)

@Serializable
data class HeartRateDailySummary(
    val resting: Int? = null,
    val minimum: Int? = null,
    val maximum: Int? = null,
    val average: Int? = null
)

@Serializable
data class HeartRateStats(
    val resting: Int? = null,
    @SerialName("daily_summary") val dailySummary: HeartRateDailySummary? = null
)

@Serializable
data class StressDailySummary(
    val minimum: Int? = null,
    val maximum: Int? = null,
    val average: Int? = null,
    val relaxTime: Int? = null,
    val normalTime: Int? = null,
    val mediumTime: Int? = null,
    val highTime: Int? = null
)

@Serializable
data class StressStats(
    @SerialName("today_summary") val todaySummary: StressDailySummary? = null
)

@Serializable
data class BloodOxygenStats(
    @SerialName("last_day_average") val lastDayAverage: Int? = null
)

@Serializable
data class YesterdayStats(
    val steps: Int? = null,
    val pai: PaiStats? = null,
    @SerialName("heart_rate") val heartRate: HeartRateStats? = null,
    val stress: StressStats? = null,
    @SerialName("blood_oxygen") val bloodOxygen: BloodOxygenStats? = null
)

@Serializable
data class SleepStage(
    val model: Int? = null,
    val start: Int? = null,
    val stop: Int? = null
)

@Serializable
data class SleepData(
    val score: Int? = null,
    @SerialName("time_in_bed") val timeInBed: Int? = null,
    @SerialName("sleep_stages") val sleepStages: List<SleepStage>? = null
)

@Serializable
data class WorkoutSession(
    val type: Int? = null,
    val startTime: Long? = null,
    val duration: Int? = null,
    val distance: Double? = null,
    val calories: Int? = null
)

@Serializable
data class MorningReportPayload(
    val timestamp: Long? = null,
    val device: WatchDeviceInfos? = null,
    @SerialName("yesterday_stats") val yesterdayStats: YesterdayStats? = null,
    @SerialName("sleep_data") val sleepData: SleepData? = null,
    val workouts: List<WorkoutSession>? = null
)

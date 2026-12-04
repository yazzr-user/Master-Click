package com.example.sonic.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "automation_profiles")
data class ProfileEntity(
  @PrimaryKey val id: String,
  val name: String,
  val folder: String,
  val enabled: Boolean,
  val isTemplate: Boolean,
  val profileJson: String,
  val updatedAt: Long
)

@Entity(tableName = "activity_logs")
data class ActivityLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val timestamp: Long = System.currentTimeMillis(),
  val level: String, // INFO, MATCH, ACTION, WARN, ERROR
  val eventType: String,
  val packageName: String,
  val profileId: String,
  val profileName: String,
  val message: String,
  val latencyMs: Long = 0L
)

@Entity(tableName = "benchmark_results")
data class BenchmarkResultEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val timestamp: Long = System.currentTimeMillis(),
  val profileId: String,
  val profileName: String,
  val detectionMode: String,
  val durationSeconds: Int,
  val avgRamMb: Float,
  val peakRamMb: Long,
  val avgCpuPercent: Float?,
  val avgOcrMs: Float,
  val avgCaptureMs: Float,
  val avgTotalLatencyMs: Float,
  val actualFps: Float,
  val batteryStartPct: Int,
  val batteryEndPct: Int,
  val tempStartC: Float?,
  val tempEndC: Float?,
  val thermalThrottled: Boolean,
  val frameCount: Int,
  val droppedFrames: Int,
  val recommendationSummary: String
)

@Entity(tableName = "theme_presets")
data class ThemePresetEntity(
  @PrimaryKey val id: String,
  val name: String,
  val configJson: String,
  val isActive: Boolean,
  val updatedAt: Long
)

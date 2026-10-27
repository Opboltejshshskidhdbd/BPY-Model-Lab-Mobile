package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scripts")
data class ScriptEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val code: String,
    val category: String = "Custom",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    val lastVertexCount: Int = 0,
    val lastFaceCount: Int = 0
)

data class ExecutionResult(
    val success: Boolean,
    val glbBase64: String? = null,
    val meshJson: String? = null,
    val objText: String? = null,
    val vertexCount: Int = 0,
    val faceCount: Int = 0,
    val executionTimeMs: Long = 0,
    val logs: List<String> = emptyList(),
    val errorMessage: String? = null
)

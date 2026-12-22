package com.omarzarifa.homelens.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val remoteId: Int? = null,
    val sortOrder: Int = 0,
)

package com.omarzarifa.homelens

import android.app.Application
import com.omarzarifa.homelens.data.repository.HomeLensRepository

class HomeLensApp : Application() {
    lateinit var repository: HomeLensRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = HomeLensRepository(this)
    }
}

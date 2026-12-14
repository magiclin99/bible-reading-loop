package io.github.magiclin99.bibleloop

import android.app.Application

class BibleApp : Application() {
    lateinit var state: AppState
        private set

    override fun onCreate() {
        super.onCreate()
        state = AppState(this)
    }
}

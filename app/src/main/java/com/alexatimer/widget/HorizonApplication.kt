package com.alexatimer.widget

import android.app.Application
import com.alexatimer.widget.widget.AlexaTimerWidgetProvider
import com.alexatimer.widget.widget.TimerRefreshScheduler

class HorizonApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AlexaTimerWidgetProvider.updateAllWidgets(this)
        TimerRefreshScheduler.schedule(this)
    }
}

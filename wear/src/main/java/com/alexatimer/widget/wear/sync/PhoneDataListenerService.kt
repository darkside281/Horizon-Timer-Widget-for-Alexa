package com.alexatimer.widget.wear.sync

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

class PhoneDataListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == PhoneSyncClient.PATH_WATCH_STATE
            ) {
                val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                PhoneSyncClient.applyDataMap(applicationContext, dataMap)
            }
        }
    }
}

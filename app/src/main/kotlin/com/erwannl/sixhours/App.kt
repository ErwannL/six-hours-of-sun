package com.erwannl.sixhours

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.Bundle
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.WorldScale
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import sixhours.LEVELS

class SixHoursApp : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::sixHours)
    }
}

class LaunchActivity : SpatialLaunchActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // To look at one garden while testing: adb shell am start -n <this activity> --ei level 3
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            val level = intent.getIntExtra("level", 0)
            if (level > 0) levelToTest = (level - 1).coerceIn(LEVELS.indices)
        }
        super.onCreate(savedInstanceState)
    }

    companion object {
        /** The garden asked for on the command line, which then opens instead of the last one played. */
        var levelToTest: Int? = null
            private set
    }
}

/** One volume, the size of a big model on a table. It can be left open next to other apps. */
fun sixHours(scope: SpatialAppScope) =
    with(scope) {
        WindowContainer(
            id = "garden",
            form = Form.Volumetric,
            defaultSize = WindowContainerSize(1.5f, 0.9f, 0.9f, LengthUnit.Meters),
            enableMaterialBackground = false,
            worldScale = WorldScale.Fixed,
        ) {
            PicoTheme { GardenTable() }
        }
    }

package app.spritepal.rear.shell

/**
 * Real command output captured on the Android 16 emulator (stock Google arm64 image) with a
 * fake rear screen from `settings put global overlay_display_devices 904x572/450` (display 2).
 * Not HyperOS output: no capture from a Xiaomi device exists yet.
 */
@Suppress("MaxLineLength")
object Fixtures {
    /** `am stack list` with our panel on the fake rear display. */
    val STACK_ON_REAR = """RootTask id=72 bounds=[0,0][904,572] displayId=2 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw203dp w321dp h203dp 450dpi smll land finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 904, 572) mAppBounds=Rect(0, 0 - 904, 572) mMaxBounds=Rect(0, 0 - 904, 572) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.37 fontWeightAdjustment=0}
  taskId=72: app.spritepal/app.spritepal.rear.RearActivity bounds=[0,0][904,572] userId=0 visible=true topActivity=ComponentInfo{app.spritepal/app.spritepal.rear.RearActivity}

RootTask id=1 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=home mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.37 fontWeightAdjustment=0}
  taskId=2: com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity bounds=[0,0][1080,2400] userId=0 visible=true topActivity=ComponentInfo{com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}

RootTask id=3 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=undefined mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.37 fontWeightAdjustment=0}
  taskId=4: unknown bounds=[0,0][1080,2400] userId=0 visible=false
  taskId=5: unknown bounds=[0,2400][1080,3600] userId=0 visible=false

"""

    /** `am stack list` after `am display move-stack 72 0` (what a keyguard hoist looks like). */
    val STACK_ON_FRONT = """RootTask id=72 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.37 fontWeightAdjustment=0}
  taskId=72: app.spritepal/app.spritepal.rear.RearActivity bounds=[0,0][1080,2400] userId=0 visible=true topActivity=ComponentInfo{app.spritepal/app.spritepal.rear.RearActivity}

RootTask id=1 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=home mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.37 fontWeightAdjustment=0}
  taskId=2: com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity bounds=[0,0][1080,2400] userId=0 visible=false topActivity=ComponentInfo{com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}

RootTask id=3 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=undefined mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.37 fontWeightAdjustment=0}
  taskId=4: unknown bounds=[0,0][1080,2400] userId=0 visible=false
  taskId=5: unknown bounds=[0,2400][1080,3600] userId=0 visible=false

"""

    /** `dumpsys display`, "Logical Displays" section. */
    val DUMPSYS_DISPLAY_LOGICAL = """  Logical Displays: size=2
  Display 0:
    mDisplayId=0
    mPrimaryDisplayDevice=Built-in Screen(local:4619827259835644672)
    mIsEnabled=true
    mIsInTransition=false
    mLayerStack=0
    mPosition=-1
    mHasContent=true
    mDesiredDisplayModeSpecs={baseModeId=1 allowGroupSwitching=false primary=physical: (0.0 Infinity) render:  (0.0 60.0) appRequest=physical: (0.0 Infinity) render:  (0.0 Infinity) idleScreenRefreshRateConfig=null}
    mRequestedColorMode=0
    mDisplayOffset=(0, 0)
    mDisplayScalingDisabled=false
    mBaseDisplayInfo=DisplayInfo{"Built-in Screen", displayId 0, displayGroupId 0, FLAG_SECURE, FLAG_SUPPORTS_PROTECTED_BUFFERS, FLAG_TRUSTED, real 1080 x 2400, largest app 1080 x 2400, smallest app 1080 x 2400, appVsyncOff 1000000, presDeadline 16666666, mode 1, renderFrameRate 60.000004, hasArrSupport false, frameRateCategoryRate FrameRateCategoryRate {normal=60.0, high=90.0}, supportedRefreshRates [60.000004], defaultMode 1, userPreferredModeId -1, supportedModes [{id=1, width=1080, height=2400, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], appsSupportedModes [{id=1, width=1080, height=2400, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], hdrCapabilities HdrCapabilities{mSupportedHdrTypes=[], mMaxLuminance=500.0, mMaxAverageLuminance=500.0, mMinLuminance=0.0}, isForceSdr false, userDisabledHdrTypes [], minimalPostProcessingSupported false, rotation 0, state ON, committedState ON, type INTERNAL, uniqueId "local:4619827259835644672", app 1080 x 2400, density 420 (420.0 x 420.0) dpi, layerStack 0, colorMode 0, supportedColorModes [0], address {port=0, model=0x401cec6a7a2b7b}, deviceProductInfo DeviceProductInfo{name=EMU_display_0, manufacturerPnpId=GGL, productId=1, modelYear=null, manufactureDate=ManufactureDate{week=27, year=2006}, connectionToSinkType=1}, removeMode 0, refreshRateOverride 0.0, brightnessMinimum 0.035433073, brightnessMaximum 1.0, brightnessDefault 0.39763778, brightnessDim 0.05, installOrientation ROTATION_0, layoutLimitedRefreshRate null, hdrSdrRatio not_available, thermalRefreshRateThrottling {}, thermalBrightnessThrottlingDataId default, canHostTasks true}
    mOverrideDisplayInfo=DisplayInfo{"Built-in Screen", displayId 0, displayGroupId 0, FLAG_SECURE, FLAG_SUPPORTS_PROTECTED_BUFFERS, FLAG_TRUSTED, real 1080 x 2400, largest app 2400 x 2400, smallest app 1080 x 1080, appVsyncOff 1000000, presDeadline 16666666, mode 1, renderFrameRate 60.000004, hasArrSupport false, frameRateCategoryRate FrameRateCategoryRate {normal=60.0, high=90.0}, supportedRefreshRates [60.000004], defaultMode 1, userPreferredModeId -1, supportedModes [{id=1, width=1080, height=2400, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], appsSupportedModes [{id=1, width=1080, height=2400, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], hdrCapabilities HdrCapabilities{mSupportedHdrTypes=[], mMaxLuminance=500.0, mMaxAverageLuminance=500.0, mMinLuminance=0.0}, isForceSdr false, userDisabledHdrTypes [], minimalPostProcessingSupported false, rotation 0, state ON, committedState ON, type INTERNAL, uniqueId "local:4619827259835644672", app 1080 x 2400, density 420 (420.0 x 420.0) dpi, layerStack 0, colorMode 0, supportedColorModes [0], address {port=0, model=0x401cec6a7a2b7b}, deviceProductInfo DeviceProductInfo{name=EMU_display_0, manufacturerPnpId=GGL, productId=1, modelYear=null, manufactureDate=ManufactureDate{week=27, year=2006}, connectionToSinkType=1}, removeMode 0, refreshRateOverride 0.0, brightnessMinimum 0.035433073, brightnessMaximum 1.0, brightnessDefault 0.39763778, brightnessDim 0.05, installOrientation ROTATION_0, layoutLimitedRefreshRate null, hdrSdrRatio not_available, thermalRefreshRateThrottling {}, thermalBrightnessThrottlingDataId default, canHostTasks true}
    mRequestedMinimalPostProcessing=false
    mFrameRateOverrides=[]
    mPendingFrameRateOverrideUids={}
    mDisplayGroupId=0
    mDisplayGroupName=
    mThermalBrightnessThrottlingDataId=default
    mLeadDisplayId=-1
    mLayoutLimitedRefreshRate=null
    mThermalRefreshRateThrottling={}
    mPowerThrottlingDataId=default
  
  Display 2:
    mDisplayId=2
    mPrimaryDisplayDevice=Overlay #1(overlay:1)
    mIsEnabled=true
    mIsInTransition=false
    mLayerStack=2
    mPosition=-1
    mHasContent=false
    mDesiredDisplayModeSpecs={baseModeId=2 allowGroupSwitching=false primary=physical: (0.0 Infinity) render:  (0.0 60.0) appRequest=physical: (0.0 Infinity) render:  (0.0 Infinity) idleScreenRefreshRateConfig=null}
    mRequestedColorMode=0
    mDisplayOffset=(0, 0)
    mDisplayScalingDisabled=false
    mBaseDisplayInfo=DisplayInfo{"Overlay #1", displayId 2, displayGroupId 0, FLAG_PRESENTATION, FLAG_TRUSTED, real 904 x 572, largest app 904 x 572, smallest app 904 x 572, appVsyncOff 0, presDeadline 33333332, mode 2, renderFrameRate 60.000004, hasArrSupport false, frameRateCategoryRate null, supportedRefreshRates [], defaultMode 2, userPreferredModeId -1, supportedModes [{id=2, width=904, height=572, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], appsSupportedModes [{id=2, width=904, height=572, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], hdrCapabilities null, isForceSdr false, userDisabledHdrTypes [], minimalPostProcessingSupported false, rotation 0, state ON, committedState UNKNOWN, type OVERLAY, uniqueId "overlay:1", app 904 x 572, density 450 (450.0 x 450.0) dpi, layerStack 2, colorMode 0, supportedColorModes [0], deviceProductInfo null, removeMode 0, refreshRateOverride 0.0, brightnessMinimum 0.0, brightnessMaximum 0.0, brightnessDefault 0.0, brightnessDim 0.0, installOrientation ROTATION_0, layoutLimitedRefreshRate null, hdrSdrRatio not_available, thermalRefreshRateThrottling {}, thermalBrightnessThrottlingDataId default, canHostTasks false}
    mOverrideDisplayInfo=DisplayInfo{"Overlay #1", displayId 2, displayGroupId 0, FLAG_PRESENTATION, FLAG_TRUSTED, real 904 x 572, largest app 904 x 904, smallest app 572 x 572, appVsyncOff 0, presDeadline 33333332, mode 2, renderFrameRate 60.000004, hasArrSupport false, frameRateCategoryRate null, supportedRefreshRates [], defaultMode 2, userPreferredModeId -1, supportedModes [{id=2, width=904, height=572, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], appsSupportedModes [{id=2, width=904, height=572, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], hdrCapabilities null, isForceSdr false, userDisabledHdrTypes [], minimalPostProcessingSupported false, rotation 0, state ON, committedState UNKNOWN, type OVERLAY, uniqueId "overlay:1", app 904 x 572, density 450 (450.0 x 450.0) dpi, layerStack 2, colorMode 0, supportedColorModes [0], deviceProductInfo null, removeMode 0, refreshRateOverride 60.000004, brightnessMinimum 0.0, brightnessMaximum 0.0, brightnessDefault 0.0, brightnessDim 0.0, installOrientation ROTATION_0, layoutLimitedRefreshRate null, hdrSdrRatio not_available, thermalRefreshRateThrottling {}, thermalBrightnessThrottlingDataId default, canHostTasks false}
    mRequestedMinimalPostProcessing=false
    mFrameRateOverrides=[]
    mPendingFrameRateOverrideUids={}
    mDisplayGroupId=0
    mDisplayGroupName=null
    mThermalBrightnessThrottlingDataId=default
    mLeadDisplayId=-1
    mLayoutLimitedRefreshRate=null
    mThermalRefreshRateThrottling={}
    mPowerThrottlingDataId=default
  
  
  Display Groups: size=1
  Group 0:
    Display 0 com.android.server.display.LocalDisplayAdapter${'$'}LocalDisplayDevice@d793c23
    Display 2 com.android.server.display.OverlayDisplayAdapter${'$'}OverlayDisplayHandle${'$'}1@3037520
  
  DeviceStateToLayoutMap:
  -----------------------
"""

    /** `cmd display get-displays`. */
    val GET_DISPLAYS = """Displays:
Display id 0: DisplayInfo{"Built-in Screen", displayId 0, displayGroupId 0, FLAG_SECURE, FLAG_SUPPORTS_PROTECTED_BUFFERS, FLAG_TRUSTED, real 1080 x 2400, largest app 2400 x 2400, smallest app 1080 x 1080, appVsyncOff 1000000, presDeadline 16666666, mode 1, renderFrameRate 60.000004, hasArrSupport false, frameRateCategoryRate FrameRateCategoryRate {normal=60.0, high=90.0}, supportedRefreshRates [60.000004], defaultMode 1, userPreferredModeId -1, supportedModes [{id=1, width=1080, height=2400, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], appsSupportedModes [{id=1, width=1080, height=2400, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], hdrCapabilities HdrCapabilities{mSupportedHdrTypes=[], mMaxLuminance=500.0, mMaxAverageLuminance=500.0, mMinLuminance=0.0}, isForceSdr false, userDisabledHdrTypes [], minimalPostProcessingSupported false, rotation 0, state ON, committedState ON, type INTERNAL, uniqueId "local:4619827259835644672", app 1080 x 2400, density 420 (420.0 x 420.0) dpi, layerStack 0, colorMode 0, supportedColorModes [0], address {port=0, model=0x401cec6a7a2b7b}, deviceProductInfo DeviceProductInfo{name=EMU_display_0, manufacturerPnpId=GGL, productId=1, modelYear=null, manufactureDate=ManufactureDate{week=27, year=2006}, connectionToSinkType=1}, removeMode 0, refreshRateOverride 60.000004, brightnessMinimum 0.035433073, brightnessMaximum 1.0, brightnessDefault 0.39763778, brightnessDim 0.05, installOrientation ROTATION_0, layoutLimitedRefreshRate null, hdrSdrRatio not_available, thermalRefreshRateThrottling {}, thermalBrightnessThrottlingDataId default, canHostTasks true}, DisplayMetrics{density=2.625, width=1080, height=2400, scaledDensity=2.625, xdpi=420.0, ydpi=420.0}, isValid=true
Display id 2: DisplayInfo{"Overlay #1", displayId 2, displayGroupId 0, FLAG_PRESENTATION, FLAG_TRUSTED, real 904 x 572, largest app 904 x 904, smallest app 572 x 572, appVsyncOff 0, presDeadline 33333332, mode 2, renderFrameRate 60.000004, hasArrSupport false, frameRateCategoryRate null, supportedRefreshRates [], defaultMode 2, userPreferredModeId -1, supportedModes [{id=2, width=904, height=572, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], appsSupportedModes [{id=2, width=904, height=572, fps=60.000004, vsync=60.000004, synthetic=false, alternativeRefreshRates=[], supportedHdrTypes=[]}], hdrCapabilities null, isForceSdr false, userDisabledHdrTypes [], minimalPostProcessingSupported false, rotation 0, state ON, committedState UNKNOWN, type OVERLAY, uniqueId "overlay:1", app 904 x 572, density 450 (450.0 x 450.0) dpi, layerStack 2, colorMode 0, supportedColorModes [0], deviceProductInfo null, removeMode 0, refreshRateOverride 60.000004, brightnessMinimum 0.0, brightnessMaximum 0.0, brightnessDefault 0.0, brightnessDim 0.0, installOrientation ROTATION_0, layoutLimitedRefreshRate null, hdrSdrRatio not_available, thermalRefreshRateThrottling {}, thermalBrightnessThrottlingDataId default, canHostTasks false}, DisplayMetrics{density=2.8125, width=904, height=572, scaledDensity=2.8125, xdpi=450.0, ydpi=450.0}, isValid=true
"""

    /*
     * The camera action with a stand-in camera (debug.spritepal.camera set to
     * com.android.settings/.Settings), panel on the fake rear display 2.
     */

    /** `am stack list` with the stand-in in front of the panel on the rear: the display is the guest's. */
    val STACK_GUEST_IN_FRONT = """RootTask id=133 bounds=[0,0][904,572] displayId=2 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw203dp w321dp h203dp 450dpi smll land finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 904, 572) mAppBounds=Rect(0, 0 - 904, 572) mMaxBounds=Rect(0, 0 - 904, 572) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=133: com.android.settings/com.android.settings.Settings bounds=[0,0][904,572] userId=0 visible=true topActivity=ComponentInfo{com.android.settings/com.android.settings.Settings}

RootTask id=132 bounds=[0,0][904,572] displayId=2 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw203dp w321dp h203dp 450dpi smll land finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 904, 572) mAppBounds=Rect(0, 0 - 904, 572) mMaxBounds=Rect(0, 0 - 904, 572) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=132: app.spritepal/app.spritepal.rear.RearActivity bounds=[0,0][904,572] userId=0 visible=false topActivity=ComponentInfo{app.spritepal/app.spritepal.rear.RearActivity}

RootTask id=131 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=131: app.spritepal/app.spritepal.ui.MainActivity bounds=[0,0][1080,2400] userId=0 visible=true topActivity=ComponentInfo{app.spritepal/app.spritepal.ui.MainActivity}

RootTask id=1 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=home mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=2: com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity bounds=[0,0][1080,2400] userId=0 visible=false topActivity=ComponentInfo{com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}

RootTask id=3 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=undefined mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=4: unknown bounds=[0,0][1080,2400] userId=0 visible=false
  taskId=5: unknown bounds=[0,2400][1080,3600] userId=0 visible=false

"""

    /**
     * `am stack list` after the panel was brought back over a still-living stand-in, which is what
     * Xiaomi's camera leaves when it answers Back by moving its task back.
     */
    val STACK_GUEST_MOVED_BACK = """RootTask id=132 bounds=[0,0][904,572] displayId=2 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw203dp w321dp h203dp 450dpi smll land finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 904, 572) mAppBounds=Rect(0, 0 - 904, 572) mMaxBounds=Rect(0, 0 - 904, 572) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=132: app.spritepal/app.spritepal.rear.RearActivity bounds=[0,0][904,572] userId=0 visible=true topActivity=ComponentInfo{app.spritepal/app.spritepal.rear.RearActivity}

RootTask id=134 bounds=[0,0][904,572] displayId=2 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw203dp w321dp h203dp 450dpi smll land finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 904, 572) mAppBounds=Rect(0, 0 - 904, 572) mMaxBounds=Rect(0, 0 - 904, 572) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=134: com.android.settings/com.android.settings.Settings bounds=[0,0][904,572] userId=0 visible=false topActivity=ComponentInfo{com.android.settings/com.android.settings.Settings}

RootTask id=131 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=131: app.spritepal/app.spritepal.ui.MainActivity bounds=[0,0][1080,2400] userId=0 visible=true topActivity=ComponentInfo{app.spritepal/app.spritepal.ui.MainActivity}

RootTask id=1 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=home mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=2: com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity bounds=[0,0][1080,2400] userId=0 visible=false topActivity=ComponentInfo{com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}

RootTask id=3 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=undefined mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=4: unknown bounds=[0,0][1080,2400] userId=0 visible=false
  taskId=5: unknown bounds=[0,2400][1080,3600] userId=0 visible=false

"""

    /** `am stack list` with another app (the clock) started over the lent display. */
    val STACK_FOREIGN_OVER_GUEST = """RootTask id=136 bounds=[0,0][904,572] displayId=2 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw203dp w321dp h203dp 450dpi smll land finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 904, 572) mAppBounds=Rect(0, 0 - 904, 572) mMaxBounds=Rect(0, 0 - 904, 572) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=136: com.google.android.deskclock/com.android.deskclock.DeskClock bounds=[0,0][904,572] userId=0 visible=true topActivity=ComponentInfo{com.google.android.deskclock/com.android.deskclock.DeskClock}

RootTask id=135 bounds=[0,0][904,572] displayId=2 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw203dp w321dp h203dp 450dpi smll land finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 904, 572) mAppBounds=Rect(0, 0 - 904, 572) mMaxBounds=Rect(0, 0 - 904, 572) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=135: com.android.settings/com.android.settings.Settings bounds=[0,0][904,572] userId=0 visible=false topActivity=ComponentInfo{com.android.settings/com.android.settings.Settings}

RootTask id=132 bounds=[0,0][904,572] displayId=2 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw203dp w321dp h203dp 450dpi smll land finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 904, 572) mAppBounds=Rect(0, 0 - 904, 572) mMaxBounds=Rect(0, 0 - 904, 572) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=132: app.spritepal/app.spritepal.rear.RearActivity bounds=[0,0][904,572] userId=0 visible=false topActivity=ComponentInfo{app.spritepal/app.spritepal.rear.RearActivity}

RootTask id=131 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=standard mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=131: app.spritepal/app.spritepal.ui.MainActivity bounds=[0,0][1080,2400] userId=0 visible=true topActivity=ComponentInfo{app.spritepal/app.spritepal.ui.MainActivity}

RootTask id=1 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=home mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=2: com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity bounds=[0,0][1080,2400] userId=0 visible=false topActivity=ComponentInfo{com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}

RootTask id=3 bounds=[0,0][1080,2400] displayId=0 userId=0
 configuration={1.0 310mcc260mnc [en_US] ldltr sw411dp w411dp h914dp 420dpi nrml long port finger qwerty/v/v dpad/v winConfig={ mBounds=Rect(0, 0 - 1080, 2400) mAppBounds=Rect(0, 0 - 1080, 2400) mMaxBounds=Rect(0, 0 - 1080, 2400) mDisplayRotation=ROTATION_0 mWindowingMode=fullscreen mActivityType=undefined mAlwaysOnTop=undefined mRotation=ROTATION_0} as.3 s.338 fontWeightAdjustment=0}
  taskId=4: unknown bounds=[0,0][1080,2400] userId=0 visible=false
  taskId=5: unknown bounds=[0,2400][1080,3600] userId=0 visible=false

"""
}

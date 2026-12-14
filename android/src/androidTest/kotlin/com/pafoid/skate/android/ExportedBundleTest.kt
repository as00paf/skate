package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith

/**
 * The FeatureShowcase exported as an App Bundle for Google Play installs and plays as Google Play would serve
 * it: the build's `showcaseBundle` task assembles the bundle with `AabAssembler` from the player's release bundle,
 * signs it with a throwaway upload key, validates it with bundletool, and has bundletool make its universal APK
 * (`showcase-bundle.apk`), which the test APK carries.
 */
@RunWith(AndroidJUnit4::class)
class ExportedBundleTest : ExportedGameTest("showcase-bundle.apk", "com.skate.featureshowcase.bundle", 10204, "1.2.4")
